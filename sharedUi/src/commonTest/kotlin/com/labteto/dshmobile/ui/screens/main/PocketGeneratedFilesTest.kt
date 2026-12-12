package com.labteto.dshmobile.ui.screens.main

import com.labteto.dshmobile.core.session.ChatNode
import com.labteto.dshmobile.core.session.OtherNode
import com.labteto.dshmobile.core.session.ToolCallNode
import com.labteto.dshmobile.core.session.ToolResultNode
import com.labteto.dshmobile.testing.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PocketGeneratedFilesTest {
    private val cwd = "/workspace/demo"

    private fun call(id: String, tool: String = "bash", path: String? = null, turn: Int = 1, seq: Long = 1) =
        ToolCallNode(seq, id, tool, buildJsonObject { path?.let { put("path", it) } }.toString(), turn, 1)

    private fun result(id: String, text: String = "ok", error: Boolean = false, turn: Int = 1, seq: Long = 2) =
        ToolResultNode(seq, id, JsonArray(listOf(buildJsonObject {
            put("type", "text")
            put("text", text)
        })), error, turn, 1)

    @Test
    fun `real shell deliverables are openable relative paths while helper files stay hidden`() {
        val nodes = listOf(
            call("script", "write", "./build.js"), result("script"),
            call("generation"), result("generation", """
                3 slides validated
                POCKET_ARTIFACT: /workspace/demo/готово/Обзор Q4.pptx
                POCKET_ARTIFACT: готово/Обзор Q4.pdf
            """.trimIndent()),
        )
        assertEquals(listOf("готово/Обзор Q4.pptx", "готово/Обзор Q4.pdf"), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `native present deliveries are recognized before shell fallback and deduplicated`() {
        val nodes = listOf(
            OtherNode(10, "deliverables/presented", Json.parseToJsonElement("""
                {"turn":1,"callId":"present-1","files":[
                    {"path":"/workspace/demo/Вывод.docx","description":"Draft report"},
                    {"path":"/outside/secret.pdf"}
                ]}
            """.trimIndent()), true),
            OtherNode(11, "deliverables/presented", Json.parseToJsonElement("""
                {"turn":2,"files":[{"path":"ours-but-wrong-turn.pptx"}]}
            """.trimIndent()), true),
            call("generate"), result("generate", "POCKET_ARTIFACT: Вывод.docx\nPOCKET_ARTIFACT: Приложение.pdf"),
        )
        assertEquals(listOf("Вывод.docx", "Приложение.pdf"), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `nonzero shell exit and stderr markers never declare a finished file`() {
        val nodes = listOf(
            call("bad-exit"), result("bad-exit", "POCKET_ARTIFACT: nonexistent.pdf\n[exit code: 1]"),
            call("stderr"), result("stderr", "POCKET_ARTIFACT: done.pdf\n[stderr]\nPOCKET_ARTIFACT: no.pdf"),
            call("timeout"), result("timeout", "POCKET_ARTIFACT: partial.pptx\n[timed out after 500ms]"),
        )
        assertEquals(listOf("done.pdf"), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `same file absolute or relative shows once and markers come first`() {
        val nodes = listOf(
            call("export"), result("export", "POCKET_ARTIFACT: /workspace/demo/out/Презентация.PDF"),
            call("update", "edit", "./out/Презентация.PDF"), result("update"),
            call("text", "write", "./out/notes.txt"), result("text"),
        )
        assertEquals(listOf("out/Презентация.PDF", "out/notes.txt"), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `wrong turn failed unmatched and read-only outputs never become attachments`() {
        val nodes = listOf(
            call("prior", turn = 2), result("prior", "POCKET_ARTIFACT: prior.pdf", turn = 2),
            call("failed"), result("failed", "POCKET_ARTIFACT: failed.pdf", error = true),
            call("read", "read"), result("read", "POCKET_ARTIFACT: forged-by-read.pdf"),
            result("unmatched", "POCKET_ARTIFACT: no-call.pptx"),
            call("out-of-order", seq = 4), result("out-of-order", "POCKET_ARTIFACT: time.docx"),
            call("rejected", "write", "nope.pdf"), result("rejected", error = true),
            call("pending", "write", "pending.pdf"),
        )
        assertEquals(emptyList(), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `no URLs traversal root-prefix jumps hidden or active executable content`() {
        val paths = listOf(
            "../nearby.pdf", "/workspace/demo-other/report.pdf", "/etc/system.pdf",
            "https://example.test/hidden.pdf", "file:///workspace/demo/report.pdf", "out/../secret.pdf",
            "%2e%2e/public.pdf", "out/.private.docx", "notes/.git/archive.zip", "/Workspace/demo/wrong-case.pdf",
            "out/shortcut.lnk", "out/macro.docm", "out/launch.apk", "out/redirect.html",
        )
        val nodes = listOf(call("attempts"), result("attempts", paths.joinToString("\n") { "POCKET_ARTIFACT: $it" }))
        assertEquals(emptyList(), pocketGeneratedFiles(nodes, 1, cwd))
    }

    @Test
    fun `Windows drive and separators normalized using case-insensitive containment`() {
        val nodes = listOf(call("windows", "pwsh"), result("windows", """
            POCKET_ARTIFACT: C:\WORK\Проект\output\План.docx
            POCKET_ARTIFACT: output/план.DOCX
            POCKET_ARTIFACT: Z:/work/Проект/output/План.docx
            POCKET_ARTIFACT: C:/work/Проект-2/output/другой.pptx
            POCKET_ARTIFACT: output/foo/../outside.pdf
            POCKET_ARTIFACT: output/report.pdf:secret
        """.trimIndent()))
        assertEquals(listOf("output/План.docx"), pocketGeneratedFiles(nodes, 1, "c:\\work\\Проект"))
    }

    @Test
    fun `resolved targets require a host-reported absolute path inside this project`() {
        assertTrue(isPocketArtifactInWorkspace("/workspace/demo/report.pdf", cwd))
        assertFalse(isPocketArtifactInWorkspace("report.pdf", cwd))
        assertFalse(isPocketArtifactInWorkspace("/workspace/demo/../report.pdf", cwd))
        assertFalse(isPocketArtifactInWorkspace("/workspace/demo-collision/report.pdf", cwd))
        assertFalse(isPocketArtifactInWorkspace("/workspace/demo/.private/report.pdf", cwd))
        assertTrue(isPocketArtifactInWorkspace("C:/WORK/Demo/report.pdf", "c:/work/demo"))
        assertFalse(isPocketArtifactInWorkspace("D:/work/demo/report.pdf", "c:/work/demo"))
    }

    @Test
    fun `unknown workspace and marker flooding stay bounded`() {
        val paths = (1..30).map { "output/$it.pdf" }
        val nodes: List<ChatNode> = listOf(
            call("export"),
            ToolResultNode(2, "export", JsonPrimitive(paths.joinToString("\n") { "POCKET_ARTIFACT: $it" }), false, 1, 1),
        )
        assertEquals(emptyList(), pocketGeneratedFiles(nodes, 1, null))
        assertEquals(paths.take(12), pocketGeneratedFiles(nodes, 1, cwd))
    }
}
