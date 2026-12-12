package com.labteto.dshmobile.ui.pocket

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.labteto.dshmobile.ui.components.DsDialog
import com.labteto.dshmobile.ui.components.DsFullScreenDialog
import com.labteto.dshmobile.core.pocket.PocketJournal
import com.labteto.dshmobile.core.pocket.PocketLayout
import com.labteto.dshmobile.core.pocket.PocketLayouts
import com.labteto.dshmobile.core.pocket.PocketPreview

private val names = mapOf(
    "files" to "Файлы", "activity" to "Ход работы", "details" to "О чате", "voice" to "Диктовка",
    "inherit" to "Как в настройках", "system" to "Как в Android", "light" to "Светлая", "dark" to "Тёмная",
    "ink" to "Синий", "violet" to "Фиолетовый", "teal" to "Бирюзовый", "green" to "Зелёный",
    "compact" to "Компактный", "default" to "Обычный", "large" to "Крупный", "larger" to "Очень крупный",
)
private fun name(s: String) = names[s] ?: s

@Composable
internal fun PocketDock(
    layout: PocketLayout,
    edit: () -> Unit,
    panel: () -> Unit,
    click: (String) -> Unit,
    showEdit: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (showEdit) TextButton(onClick = edit, modifier = Modifier.testTag("pocket-editor")) { Text("Интерфейс") }
        if (layout.panel.isNotEmpty()) {
            TextButton(onClick = panel, modifier = Modifier.testTag("pocket-panel")) {
                Text(layout.panelTitle, maxLines = 1)
            }
        }
        layout.dock.forEach { id ->
            TextButton(onClick = { click(id) }, modifier = Modifier.testTag("pocket-dock-$id")) {
                Text(name(id))
            }
        }
    }
}

@Composable
internal fun PocketPanel(layout: PocketLayout, dismiss: () -> Unit, click: (String) -> Unit) {
    DsFullScreenDialog(onDismissRequest = dismiss) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(onClick = dismiss) { Text("Назад в чат") }
                Text("Мой экран: ${layout.panelTitle}")
                layout.panel.forEach { id ->
                    Button(onClick = { dismiss(); click(id) }, modifier = Modifier.fillMaxWidth()) { Text(name(id)) }
                }
            }
        }
    }
}

private fun layoutSummary(layout: PocketLayout) = buildString {
    appendLine("Тема: ${name(layout.theme)}")
    appendLine("Акцент: ${name(layout.accent)}")
    appendLine("Текст: ${name(layout.textSize)}")
    appendLine("Кнопки: ${layout.dock.joinToString { name(it) }.ifBlank { "нет" }}")
    if (layout.panel.isNotEmpty()) append("Экран «${layout.panelTitle}»: ${layout.panel.joinToString { name(it) }}")
    else append("Отдельный экран: нет")
}

@Composable
internal fun PocketEditor(
    journal: PocketJournal,
    proposal: PocketPreview?,
    waiting: Boolean,
    rejected: Boolean,
    canSend: Boolean,
    busy: Boolean,
    onAsk: (String) -> Unit,
    onTrySample: () -> Unit,
    onReview: (PocketPreview) -> Unit,
    onRollback: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var request by rememberSaveable { mutableStateOf("") }
    DsDialog(
        onDismiss = onDismiss,
        title = "Настроить интерфейс",
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(layoutSummary(journal.layout))
                OutlinedTextField(
                    value = request,
                    onValueChange = { if (it.length <= 320) request = it },
                    label = { Text("Что поменять?") },
                    placeholder = { Text("Тёмная тема и диктовка рядом с чатом") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("pocket-request"),
                )
                TextButton(
                    enabled = canSend && !busy && (PocketLayouts.prompt(request) != null),
                    onClick = { PocketLayouts.prompt(request)?.let(onAsk) },
                ) { Text("Попросить агента") }
                if (waiting) Text("Ожидаю завершения ответа агента.")
                if (rejected) Text("Ответ не содержит допустимого изменения. Ничего не применено.")
                proposal?.let {
                    Button(onClick = { onReview(it) }, modifier = Modifier.testTag("pocket-review")) {
                        Text("Посмотреть предложение")
                    }
                }
                TextButton(onClick = onTrySample, enabled = !busy) { Text("Показать пример без агента") }
                TextButton(onClick = onRollback, enabled = journal.history.isNotEmpty() && !busy,
                    modifier = Modifier.testTag("pocket-rollback")) { Text("Откатить последнее") }
                TextButton(onClick = onReset, enabled = journal.layout != PocketLayout() && !busy) {
                    Text("Сбросить оформление")
                }
            }
        },
        actions = { TextButton(onClick = onDismiss) { Text("В чат") } },
    )
}

@Composable
internal fun PocketReview(
    before: PocketLayout,
    proposal: PocketPreview,
    busy: Boolean,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val after = proposal.next
    val changeList = buildList {
        if (before.theme != after.theme) add("Тема: ${name(before.theme)} → ${name(after.theme)}")
        if (before.accent != after.accent) add("Акцент: ${name(before.accent)} → ${name(after.accent)}")
        if (before.textSize != after.textSize) add("Текст: ${name(before.textSize)} → ${name(after.textSize)}")
        if (before.dock != after.dock) add("Кнопки чата: ${after.dock.joinToString { name(it) }.ifBlank { "нет" }}")
        if (before.panel != after.panel || before.panelTitle != after.panelTitle) {
            add(if (after.panel.isEmpty()) "Убрать отдельный экран" else
                "Экран «${after.panelTitle}»: ${after.panel.joinToString { name(it) }}")
        }
    }
    DsDialog(
        onDismiss = onDismiss,
        title = "Предпросмотр изменений",
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                PocketLayoutSample(after)
                changeList.forEach { Text(it) }
                Text("Изменится только оформление этого приложения. Права и подключение останутся прежними.")
            }
        },
        actions = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
            Button(onClick = onApply, enabled = !busy, modifier = Modifier.testTag("pocket-apply")) {
                Text("Применить")
            }
        },
    )
}

@Composable
private fun PocketLayoutSample(layout: PocketLayout) {
    val dark = when (layout.theme) {
        "dark" -> true
        "light" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    val bg = if (dark) Color(0xFF171A24) else Color(0xFFF4F6FB)
    val fg = if (dark) Color(0xFFF0F2FC) else Color(0xFF171C30)
    val accent = when (layout.accent) {
        "violet" -> if (dark) Color(0xFFBFABFF) else Color(0xFF603EC6)
        "teal" -> if (dark) Color(0xFF73E3D1) else Color(0xFF18796D)
        "green" -> if (dark) Color(0xFF76DAA4) else Color(0xFF197443)
        else -> if (dark) Color(0xFF9BB7FF) else Color(0xFF3454BD)
    }
    val size = when (layout.textSize) { "compact" -> 13; "large" -> 16; "larger" -> 18; else -> 15 }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("pocket-layout-sample"),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        contentColor = fg,
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Так будет выглядеть чат", color = accent, style = MaterialTheme.typography.labelLarge)
            Text("Сообщения и кнопки в новом оформлении", fontSize = size.sp)
            if (layout.dock.isNotEmpty()) Text(layout.dock.joinToString("  •  ") { name(it) }, color = accent)
        }
    }
}
