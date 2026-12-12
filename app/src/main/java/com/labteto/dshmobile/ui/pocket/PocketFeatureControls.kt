package com.labteto.dshmobile.ui.pocket

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.labteto.dshmobile.core.pocket.*
import com.labteto.dshmobile.ui.components.DsFullScreenDialog

@Composable
internal fun PocketFeaturesWindow(
    journal: FeatureJournal,
    proposal: FeaturePreview?,
    waiting: Boolean,
    rejected: Boolean,
    canAsk: Boolean,
    busy: Boolean,
    ask: (String) -> Unit,
    review: (FeaturePreview) -> Unit,
    run: (PocketFeature) -> Unit,
    undo: () -> Unit,
    dismiss: () -> Unit,
) {
    var request by rememberSaveable { mutableStateOf("") }
    FeaturePage("Функции Pocket", dismiss) {
        Text("Создавай свои калькуляторы, формы и инструменты для текста. Они остаются в приложении после перезапуска.")
        OutlinedTextField(
            request, { if (it.length <= 500) request = it },
            label = { Text("Какую функцию добавить или изменить?") },
            placeholder = { Text("Калькулятор ДРР: расход делим на выручку") },
            maxLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("feature-request"),
        )
        Button(onClick = { ask(request) }, enabled = canAsk && request.trim().length >= 2 && !busy) {
            Text("Попросить модель")
        }
        if (!canAsk && !waiting) Text("Для запроса нужен подключённый открытый чат без черновика и вложений.")
        if (waiting) Text("Модель готовит предложение…")
        if (rejected) Text("Модель не предложила допустимую функцию. Ничего не установлено.")
        proposal?.let { Button(onClick = { review(it) }, enabled = !busy) { Text("Проверить предложение") } }
        if (journal.features.none { it.id == PocketFeatures.example.id }) {
            TextButton(
                onClick = { PocketFeatures.preview(PocketFeatures.example, journal)?.let(review) },
                enabled = !busy && journal.features.size < 12,
            ) { Text("Попробовать пример без модели") }
        }
        if (journal.features.size == 12) Text("Достигнут лимит в 12 функций. Можно обновить или удалить одну из них.")
        journal.features.forEach { f ->
            OutlinedButton(onClick = { run(f) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(f.title) }
        }
        TextButton(onClick = undo, enabled = !busy && journal.history.isNotEmpty()) { Text("Откатить последнее изменение") }
    }
}

@Composable
private fun FeaturePage(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DsFullScreenDialog(onDismissRequest = back) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = back) { Text("Назад") }
                Text(title, style = MaterialTheme.typography.headlineSmall)
                content()
            }
        }
    }
}

private fun operation(f: PocketFeature) = when (f.mode) {
    "percent" -> "Первое число ÷ второе × 100 %"
    "divide" -> "Первое число ÷ второе"
    "sum" -> "Первое число + второе"
    "format" -> "Локальный шаблон текста"
    "chat_draft" -> "Черновик для чата. Отправка только вручную."
    else -> f.steps.joinToString(" → ") {
        when (it) {
            "trim_lines" -> "обрезать пробелы"
            "remove_empty" -> "убрать пустые строки"
            "unique_lines" -> "убрать дубли"
            "sort_lines" -> "отсортировать"
            "count_lines" -> "посчитать непустые строки"
            else -> it
        }
    }
}

@Composable
internal fun PocketFeatureForm(
    feature: PocketFeature,
    previous: PocketFeature?,
    install: (() -> Unit)?,
    remove: (() -> Unit)?,
    canDraft: Boolean,
    busy: Boolean,
    useDraft: (String) -> Unit,
    dismiss: () -> Unit,
) {
    // No saved state: input is not persisted in preferences or saved instance state.
    val input = remember(feature, install != null) { mutableStateListOf(*Array(feature.fields.size) { "" }) }
    var result by remember(feature, install != null) { mutableStateOf<String?>(null) }
    var tested by remember(feature, install != null) { mutableStateOf(false) }
    var confirmRemove by remember(feature) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    FeaturePage(feature.title, dismiss) {
        if (install != null) {
            Text(if (previous == null) "Предпросмотр новой функции" else "Заменит функцию «${previous.title}»")
            if (previous != null) {
                Text("Было: ${operation(previous)}")
                if (previous.template.isNotEmpty()) Text("Старый шаблон: ${previous.template}")
            }
        }
        Text(operation(feature))
        if (feature.template.isNotEmpty()) SelectionContainer { Text(feature.template) }
        feature.fields.forEachIndexed { index, label ->
            OutlinedTextField(
                input[index], {
                    if (it.length <= PocketFeatures.maxInput) {
                        input[index] = it
                        tested = false
                        result = null
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(label) },
                maxLines = 5,
            )
        }
        Button(onClick = {
            result = PocketFeatures.run(feature, input.toList())
            tested = true
        }, enabled = input.none { it.isBlank() } && !busy, modifier = Modifier.testTag("feature-test")) {
            Text(if (install == null) "Выполнить" else "Проверить на примере")
        }
        if (tested && result == null) Text("Проверь поля: для расчёта нужны числа, делить на ноль нельзя.")
        result?.let { output ->
            SelectionContainer { Text(output.ifEmpty { "Пустой результат" }) }
            if (install == null && output.isNotEmpty()) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(output)) }) { Text("Скопировать результат") }
                if (feature.mode == "chat_draft") {
                    TextButton(onClick = { useDraft(output) }, enabled = canDraft) { Text("Перенести в черновик чата") }
                    if (!canDraft) Text("Сначала освободи поле сообщения в чате.")
                }
            }
        }
        if (install != null) {
            Text("Для установки сначала проверь функцию на своих тестовых данных. Они не отправляются модели.")
            OutlinedButton(onClick = install, enabled = !busy && result != null, modifier = Modifier.testTag("feature-install")) {
                Text(if (previous == null) "Установить функцию" else "Обновить функцию")
            }
        }
        if (remove != null) {
            if (confirmRemove) {
                Text("Удаление можно отменить в списке функций.")
                TextButton(onClick = remove, enabled = !busy) { Text("Да, удалить") }
            } else TextButton(onClick = { confirmRemove = true }, enabled = !busy) { Text("Удалить функцию") }
        }
    }
}
