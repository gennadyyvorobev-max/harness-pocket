package com.labteto.dshmobile.ui.screens.main

import com.labteto.dshmobile.core.session.ChatNode
import com.labteto.dshmobile.core.session.OtherNode
import com.labteto.dshmobile.core.session.ToolCallNode
import com.labteto.dshmobile.core.session.ToolResultNode
import com.labteto.dshmobile.core.session.readToolResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val ARTIFACT_PREFIX = "POCKET_ARTIFACT: "
private const val MAX_FILES = 12
private const val MAX_RESULT_TEXT = 64_000

private val artifactExtensions = setOf(
    "pdf", "docx", "xlsx", "pptx", "odt", "ods", "odp", "rtf", "csv", "tsv", "txt", "md",
    "png", "jpg", "jpeg", "webp", "gif", "mp4", "webm", "mov", "mp3", "m4a", "wav", "ogg",
    "zip", "7z", "stl", "3mf", "glb",
)

private val terminalTools = setOf("bash", "pwsh", "run_code")
private val drivePrefix = Regex("^[A-Za-z]:")
private val encodedCharacters = Regex("%[0-9A-Fa-f]{2}")

/**
 * Return only existing-tool evidence from this turn, not paths suggested in model prose.
 * Native `present` declarations take priority, then shell-generated files marked by a
 * successful generator, then ordinary successful writer/editor calls.
 * This is a label, not a read grant: opening still uses the host's session-scoped file RPC.
 */
fun pocketGeneratedFiles(nodes: List<ChatNode>, turn: Int, cwd: String?): List<String> {
    val (root, onWindows) = pocketWorkspaceRoot(cwd) ?: return emptyList()
    val deliveries = nodes.asSequence().filterIsInstance<OtherNode>()
        .filter { it.type == "deliverables/presented" }
        .mapNotNull { it.data as? JsonObject }
        .filter { (it["turn"] as? JsonPrimitive)?.intOrNull == turn }
        .mapNotNull { it["files"] as? JsonArray }
        .flatMap { it.asSequence() }
        .mapNotNull { ((it as? JsonObject)?.get("path") as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    val commands = nodes.asSequence()
        .filterIsInstance<ToolCallNode>()
        .filter { it.turn == turn && it.name.lowercase() in terminalTools }
        .associateBy { it.callId }
    val marked = nodes.asSequence()
        .filterIsInstance<ToolResultNode>()
        .filter { !it.isError && it.turn == turn && commands[it.callId]?.seq?.let { seq -> seq < it.seq } == true }
        .mapNotNull { readToolResult(it.content)?.text?.takeIf(::terminalSucceeded) }
        .flatMap {
            // Foreground tools append status markers after the output, and mark stderr separately.
            it.take(MAX_RESULT_TEXT).lineSequence().takeWhile { line -> line != "[stderr]" }
                .filter { line -> line.startsWith(ARTIFACT_PREFIX) }
        }
        .map { it.removePrefix(ARTIFACT_PREFIX) }
    return (deliveries + marked + changedFiles(nodes, turn).asSequence())
        .mapNotNull { canonicalArtifactPath(it, root, onWindows) }
        .distinctBy { if (onWindows) it.lowercase() else it }
        .take(MAX_FILES)
        .toList()
}

private fun terminalSucceeded(text: String): Boolean {
    val tail = text.takeLast(8192)
    return tail.lineSequence().none { line ->
        // The Bash host reports a nonzero exit as a non-error tool result with a final marker.
        line.startsWith("[exit code:") || line.startsWith("[timed out") ||
            line.startsWith("[stopped:") || line.startsWith("[killed by signal:") ||
            line.startsWith("[still running after")
    }
}

/**
 * True only for a host-reported canonical absolute path that is still in the intended
 * project. The upstream file API itself does not impose this boundary, so Pocket's
 * generated attachment path checks identity before using any returned content.
 */
fun isPocketArtifactInWorkspace(canonicalAbsolutePath: String, cwd: String): Boolean {
    val (root, onWindows) = pocketWorkspaceRoot(cwd) ?: return false
    val path = canonicalAbsolutePath.replace('\\', '/')
    if (!path.startsWith("$root/", ignoreCase = onWindows)) return false
    return canonicalArtifactPath(canonicalAbsolutePath, root, onWindows) != null
}

private fun pocketWorkspaceRoot(cwd: String?): Pair<String, Boolean>? {
    val root = cwd?.trimEnd('/', '\\')?.replace('\\', '/')?.takeIf {
        it.isNotBlank() && (it.startsWith("/") || drivePrefix.containsMatchIn(it))
    } ?: return null
    return root to (drivePrefix.containsMatchIn(root) || root.startsWith("//"))
}

private fun canonicalArtifactPath(raw: String, root: String, onWindows: Boolean): String? {
    if (raw.isBlank() || raw.length > 1024 || raw.any {
            it <= '\u001f' || it in '\u007f'..'\u009f' ||
                it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' || it in "<>|\"*?"
        } || encodedCharacters.containsMatchIn(raw)
    ) return null
    if (!onWindows && '\\' in raw) return null
    var path = raw.replace('\\', '/')
    if (path.startsWith("/") || drivePrefix.containsMatchIn(path)) {
        val prefix = "$root/"
        if (!path.startsWith(prefix, ignoreCase = onWindows)) return null
        path = path.substring(prefix.length)
    }
    while (path.startsWith("./")) path = path.removePrefix("./")
    val segments = path.split('/')
    if (segments.any {
            it.isBlank() || it.startsWith('.') || it.startsWith('~') || ':' in it ||
                (onWindows && (it.endsWith(' ') || it.endsWith('.')))
        }
    ) return null
    val filename = segments.last()
    if (filename.substringAfterLast('.', "").lowercase() !in artifactExtensions) return null
    // Existing workspace RPC treats paths relative to this session's cwd.
    return path
}
