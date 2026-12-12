package com.labteto.dshmobile.core.pocket

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class PocketFeature(
    val id: String,
    val title: String,
    val fields: List<String>,
    val mode: String,
    val steps: List<String> = emptyList(),
    val template: String = "",
)

@Serializable
data class FeatureJournal(
    val revision: Long = 0,
    val features: List<PocketFeature> = emptyList(),
    val history: List<List<PocketFeature>> = emptyList(),
)

data class FeaturePreview internal constructor(val revision: Long, val feature: PocketFeature)

/** Declarative on-device forms and calculators. No execution of model-generated code or tool calls. */
object PocketFeatures {
    const val maxInput = 2_000
    private val format = Json { encodeDefaults = true }
    private val fields = setOf("v", "ticket", "id", "title", "fields", "mode", "steps", "template")
    private val lex = Regex(""""(?:[^"\\]|\\.)*"|[:\[\]{}]""")
    private val idPattern = Regex("[a-z][a-z0-9-]{0,31}")
    private val placeholder = Regex("\\{\\{([0-9]+)\\}\\}")
    private val safeSteps = setOf("trim_lines", "remove_empty", "unique_lines", "sort_lines", "count_lines")
    private val number = Regex("[+-]?[0-9]{1,10}(?:[.,][0-9]{1,6})?")
    private const val fence = "```harness-feature"

    val example = PocketFeature(
        "clean-list", "Очистить список", listOf("Один пункт на строку"), "text",
        listOf("trim_lines", "remove_empty", "unique_lines", "sort_lines"),
    )

    private fun label(s: String) = s.length in 2..40 && s == s.trim() &&
        s.any(Char::isLetterOrDigit) && s.all { it.isLetterOrDigit() || it in " .,/():%–-?" }

    private fun valid(f: PocketFeature): Boolean {
        if (!idPattern.matches(f.id) || !label(f.title) || f.fields.size !in 1..5 ||
            f.fields.distinct().size != f.fields.size || !f.fields.all(::label)) return false
        return when (f.mode) {
            "text" -> f.fields.size == 1 && f.template.isEmpty() && f.steps.size in 1..5 &&
                f.steps.distinct() == f.steps && f.steps.all { it in safeSteps } &&
                ("count_lines" !in f.steps || f.steps.last() == "count_lines")
            "percent", "divide", "sum" -> f.fields.size == 2 && f.steps.isEmpty() && f.template.isEmpty()
            "format", "chat_draft" -> f.steps.isEmpty() && f.template.length in 5..1200 &&
                f.template.none { it.isISOControl() && it !in "\n\t" || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' } &&
                placeholder.findAll(f.template).map { it.groupValues[1].toIntOrNull() }.toList().let {
                    it.size <= 12 && it.toSet() == (1..f.fields.size).toSet()
                } && !placeholder.replace(f.template, "").let { "{{" in it || "}}" in it } &&
                // Prevent a draft from becoming an application slash command.
                (f.mode != "chat_draft" || f.template.trimStart().firstOrNull()?.isLetter() == true)
            else -> false
        }
    }

    private fun catalog(list: List<PocketFeature>): Boolean =
        list.size <= 12 && list.map { it.id }.distinct().size == list.size && list.all(::valid)

    private fun valid(j: FeatureJournal): Boolean =
        j.revision in 0 until Long.MAX_VALUE / 2 && j.history.size <= 5 && catalog(j.features) && j.history.all(::catalog)

    fun preview(f: PocketFeature, j: FeatureJournal): FeaturePreview? =
        FeaturePreview(j.revision, f).takeIf { replace(j, it) != null }

    fun replace(j: FeatureJournal, p: FeaturePreview): FeatureJournal? {
        if (!valid(j) || p.revision != j.revision || !valid(p.feature)) return null
        val old = j.features.indexOfFirst { it.id == p.feature.id }
        val next = if (old < 0) j.features + p.feature else j.features.mapIndexed { i, f -> if (i == old) p.feature else f }
        return mutate(j, next)
    }

    fun remove(j: FeatureJournal, id: String, revision: Long): FeatureJournal? =
        if (j.revision == revision) mutate(j, j.features.filterNot { it.id == id }) else null

    private fun mutate(j: FeatureJournal, next: List<PocketFeature>): FeatureJournal? =
        if (!valid(j) || !catalog(next) || next == j.features) null
        else FeatureJournal(j.revision + 1, next, (j.history + listOf(j.features)).takeLast(5)).takeIf(::valid)

    fun undo(j: FeatureJournal): FeatureJournal? =
        if (!valid(j) || j.history.isEmpty()) null
        else FeatureJournal(j.revision + 1, j.history.last(), j.history.dropLast(1)).takeIf(::valid)

    fun save(j: FeatureJournal): String {
        require(valid(j))
        return format.encodeToString(FeatureJournal.serializer(), j)
    }

    fun restore(raw: String?): FeatureJournal =
        raw?.takeIf { it.length <= 640_000 }?.let {
            runCatching { format.decodeFromString(FeatureJournal.serializer(), it) }.getOrNull()?.takeIf(::valid)
        } ?: FeatureJournal()

    fun proposal(text: String, ticket: String, j: FeatureJournal): FeaturePreview? {
        if (text.length > 32_768) return null
        val lines = text.replace("\r\n", "\n").lines()
        val start = lines.indices.singleOrNull { lines[it] == fence } ?: return null
        val end = ((start + 1) until lines.size).firstOrNull { lines[it] == "```" } ?: return null
        val raw = lines.subList(start + 1, end).joinToString("\n")
        if (raw.length !in 2..4096) return null
        return runCatching {
            val tokens = lex.findAll(raw).map { it.value }.toList()
            var depth = 0
            tokens.forEach {
                when (it) {
                    "{", "[" -> require(++depth <= 2)
                    "}", "]" -> require(--depth >= 0)
                }
            }
            val obj = format.parseToJsonElement(raw) as? JsonObject ?: return null
            if (obj.keys.any { it !in fields } || tokens.count { it == ":" } != obj.size ||
                obj["v"] != JsonPrimitive(1) || obj["ticket"] != JsonPrimitive(ticket)) return null
            fun string(value: JsonElement?) = value is JsonPrimitive && value.isString
            if (listOf("id", "title", "mode").any { !string(obj[it]) } ||
                ("template" in obj && !string(obj["template"])) ||
                (obj["fields"] as? JsonArray)?.all(::string) != true ||
                ("steps" in obj && (obj["steps"] as? JsonArray)?.all(::string) != true)) return null
            val feature = format.decodeFromJsonElement(PocketFeature.serializer(), JsonObject(obj - setOf("v", "ticket")))
            preview(feature, j)
        }.getOrNull()
    }

    fun prompt(request: String, ticket: String, known: List<PocketFeature>): String? {
        val ask = request.trim().takeIf { it.length in 2..500 } ?: return null
        if (!idPattern.matches(ticket)) return null
        return """
            Предложи одну функцию для Harness Pocket. Только декларация, не вызывай инструменты и не меняй файлы.
            Ответ: один блок $fence, JSON, закрывающие три обратные кавычки. Поля v:1, ticket:"$ticket", id (латиница в нижнем регистре, цифры и дефис, начинается с буквы), title (до 40 символов), fields (1–5 подписей полей до 40 символов), mode.
            Режимы:
            text — одно поле, steps: список из trim_lines, remove_empty, unique_lines, sort_lines, count_lines. count_lines только последним.
            percent — два числовых поля, первое / второе × 100; divide — первое / второе; sum — сумма двух чисел.
            format — локальная подстановка полей в template с метками {{1}}, {{2}} и т. д.; каждое поле используется.
            chat_draft — то же, но результат можно перенести в поле сообщения для ручной отправки. Шаблон должен начинаться с буквы.
            Не добавляй других полей, кроме steps или template для соответствующего режима. Если запрос нельзя реализовать этими режимами, честно скажи об этом без блока.
            Чтобы обновить существующую функцию, сохрани её id. Текущие функции: ${known.joinToString { "${it.id} — ${it.title}" }.ifBlank { "нет" }}.
            Запрос пользователя: ${format.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(ask))}
        """.trimIndent()
    }

    fun run(f: PocketFeature, input: List<String>): String? {
        if (!valid(f) || input.size != f.fields.size || input.any { it.isBlank() || it.length > maxInput }) return null
        return when (f.mode) {
            "text" -> {
                var lines = input[0].replace("\r\n", "\n").replace('\r', '\n').lines()
                for (step in f.steps) lines = when (step) {
                    "trim_lines" -> lines.map { it.trim() }
                    "remove_empty" -> lines.filterNot { it.isBlank() }
                    "unique_lines" -> lines.distinct()
                    "sort_lines" -> lines.sorted()
                    "count_lines" -> return lines.count { it.isNotBlank() }.toString()
                    else -> return null
                }
                lines.joinToString("\n")
            }
            "format", "chat_draft" -> placeholder.replace(f.template) { input[it.groupValues[1].toInt() - 1] }
            "percent", "divide", "sum" -> {
                val n = input.map { value ->
                    val s = value.trim().takeIf(number::matches) ?: return null
                    s.replace(',', '.').toDoubleOrNull() ?: return null
                }
                if (f.mode != "sum" && n[1] == 0.0) return null
                val value = when (f.mode) {
                    "sum" -> n[0] + n[1]
                    "divide" -> n[0] / n[1]
                    else -> n[0] / n[1] * 100
                }
                // Six decimal places where rounding is representable; avoid overflow for large ratios.
                val rounded = if (kotlin.math.abs(value) < 1e9) kotlin.math.round(value * 1e6) / 1e6 else value
                val rendered = rounded.toString().removeSuffix(".0")
                if (f.mode == "percent") "$rendered %" else rendered
            }
            else -> null
        }
    }
}
