package com.labteto.dshmobile.core.pocket

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

@Serializable
data class PocketLayout(
    val theme: String = "inherit",
    val accent: String = "inherit",
    val textSize: String = "inherit",
    val dock: List<String> = emptyList(),
    val panelTitle: String = "",
    val panel: List<String> = emptyList(),
)

@Serializable
data class PocketJournal(
    val revision: Long = 0,
    val layout: PocketLayout = PocketLayout(),
    val history: List<PocketLayout> = emptyList(),
)

data class PocketPreview internal constructor(val revision: Long, val next: PocketLayout)

/** The only writable surface. No interpreter, URLs, credentials, permissions or tool identifiers. */
object PocketLayouts {
    private val json = Json { encodeDefaults = true }
    private val themes = setOf("inherit", "system", "light", "dark")
    private val accents = setOf("inherit", "ink", "violet", "teal", "green")
    private val sizes = setOf("inherit", "compact", "default", "large", "larger")
    private val buttons = setOf("files", "activity", "details", "voice")
    private val keys = setOf("v", "theme", "accent", "textSize", "dock", "panelTitle", "panel")
    private val token = Regex(""""(?:[^"\\]|\\.)*"|:""")
    private const val fence = "```harness-ui"
    private const val limit = 1_536
    private const val depth = 8
    private const val revCap = Long.MAX_VALUE / 2

    private fun titleOk(title: String) = title.length <= 36 &&
        title.all { it.isLetterOrDigit() || it in " -–.,!?" }

    private fun buttonsOk(items: List<String>) = items.size <= 4 && items.distinct() == items &&
        items.all { it in buttons }

    internal fun valid(l: PocketLayout): Boolean =
        l.theme in themes && l.accent in accents && l.textSize in sizes &&
            titleOk(l.panelTitle) && buttonsOk(l.dock) && buttonsOk(l.panel) &&
            (l.panel.isEmpty() || l.panelTitle.isNotBlank())

    private fun valid(s: PocketJournal) =
        s.revision in 0 until revCap && s.history.size <= depth && valid(s.layout) && s.history.all(::valid)

    /** Parse one full fenced block only, from settled assistant text (never arbitrary tool output). */
    fun extract(text: String): String? {
        if (text.length > 32_768) return null
        val normalized = text.replace("\r\n", "\n")
        val lines = normalized.lines()
        val openings = lines.indices.filter { lines[it] == fence }
        val start = openings.singleOrNull() ?: return null
        val end = ((start + 1) until lines.size).firstOrNull { lines[it] == "```" } ?: return null
        return lines.subList(start + 1, end).joinToString("\n").trim().takeIf { it.length in 2..limit }
    }

    /** Preview data is bound to the exact layout revision; it is not itself permission to write. */
    fun preview(raw: String, current: PocketJournal): PocketPreview? {
        if (raw.length !in 2..limit || !valid(current)) return null
        return runCatching {
            val obj = json.parseToJsonElement(raw) as? JsonObject ?: return null
            val v = obj["v"] as? JsonPrimitive ?: return null
            if (v.isString || v.intOrNull != 1 || obj.size < 2 || !keys.containsAll(obj.keys)) return null
            // Explicitly reject ambiguous keys, even when the JSON decoder would silently take the last value.
            val lex = token.findAll(raw).map { it.value }.toList()
            val wireKeys = lex.zipWithNext().filter { it.second == ":" }.map { (key, _) ->
                (json.parseToJsonElement(key) as JsonPrimitive).content
            }
            if (wireKeys.size != obj.size || wireKeys.toSet() != obj.keys) return null
            fun string(key: String, fallback: String): String = obj[key]?.let {
                val p = it as? JsonPrimitive ?: error(key)
                require(p.isString)
                p.content
            } ?: fallback
            fun array(key: String, fallback: List<String>): List<String> = obj[key]?.let {
                (it as? JsonArray ?: error(key)).map { e ->
                    val p = e as? JsonPrimitive ?: error(key)
                    require(p.isString)
                    p.content
                }
            } ?: fallback
            val old = current.layout
            val panel = array("panel", old.panel)
            val layout = PocketLayout(
                theme = string("theme", old.theme),
                accent = string("accent", old.accent),
                textSize = string("textSize", old.textSize),
                dock = array("dock", old.dock),
                panelTitle = string("panelTitle", old.panelTitle.ifBlank { if (panel.isEmpty()) "" else "Мой экран" }),
                panel = panel,
            )
            if (!valid(layout) || layout == old) return null
            PocketPreview(current.revision, layout)
        }.getOrNull()
    }

    fun apply(s: PocketJournal, p: PocketPreview): PocketJournal? {
        if (!valid(s) || s.revision != p.revision || !valid(p.next) || p.next == s.layout) return null
        return PocketJournal(s.revision + 1, p.next, (s.history + s.layout).takeLast(depth)).takeIf(::valid)
    }

    fun rollback(s: PocketJournal): PocketJournal? =
        if (!valid(s) || s.history.isEmpty()) null
        else PocketJournal(s.revision + 1, s.history.last(), s.history.dropLast(1)).takeIf(::valid)

    fun clear(s: PocketJournal): PocketJournal? =
        apply(s, PocketPreview(s.revision, PocketLayout()))

    fun save(s: PocketJournal): String {
        require(valid(s))
        return json.encodeToString(PocketJournal.serializer(), s)
    }

    fun restore(str: String?): PocketJournal {
        if (str == null || str.length > 16_384) return PocketJournal()
        return runCatching { json.decodeFromString(PocketJournal.serializer(), str) }
            .getOrNull()?.takeIf(::valid) ?: PocketJournal()
    }

    fun prompt(request: String): String? {
        val ask = request.trim().takeIf { it.length in 2..320 } ?: return null
        return """
            Предложи визуальную правку Harness Pocket. Не вызывай инструменты, не меняй файлы, настройки модели или сервера.
            Верни один JSON-блок с началом $fence, затем JSON и строку ```. Включи v:1 и только изменяемые поля.
            theme: inherit/system/light/dark; accent: inherit/ink/violet/teal/green; textSize: inherit/compact/default/large/larger.
            dock — до четырёх кнопок; panel — до четырёх кнопок отдельного экрана; кнопки: files/activity/details/voice. [] убирает кнопки.
            panelTitle — короткое название до 36 символов без эмодзи. Не включай другие поля.
            Пример: {"v":1,"theme":"dark","dock":["voice","files"]}.
            Что хочет пользователь: ${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(ask))}
        """.trimIndent()
    }
}
