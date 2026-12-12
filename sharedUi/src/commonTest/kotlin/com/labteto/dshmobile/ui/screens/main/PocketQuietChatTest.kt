package com.labteto.dshmobile.ui.screens.main

import com.labteto.dshmobile.core.session.*
import kotlin.test.*

class PocketQuietChatTest {
    private val prompt = UserMessageNode(1, null, listOf(ChatBlock("text", "Презентация")), "user")
    private val start = TurnStartNode(2, 1)
    private val progress = AssistantMessageNode(3, null, 1, 0,
        listOf(ChatBlock("reasoning","Secret"), ChatBlock("text", "Now generating")))
    private val call = ToolCallNode(4, "file", "bash", "{}", 1, 0)
    private val plan = PlanModeNode(5, true)
    private val context = UserMessageNode(6, null, listOf(ChatBlock("text","context")), "skill")
    private val answer = AssistantMessageNode(7, null, 1, 1,
        listOf(ChatBlock("reasoning", "Hidden"), ChatBlock("text", "Готово.")))
    private val end = TurnEndNode(8, 1, "completed")

    @Test fun completedOnlyFinalWithReasoningDiscarded() {
        val nodes = listOf(prompt, start, progress, call, plan, context, answer, end)
        val rows = pocketQuietChatRows(nodes, false, "/project")
        assertEquals(listOf(7L, 1L), rows.map { it.seq })
        assertEquals(listOf(ChatBlock("text", "Готово.")), ((rows.first() as TranscriptRow.Message).node as AssistantMessageNode).blocks)
        assertTrue(nodes.contains(plan))
    }
    @Test fun runningDoesNotShowIntermediateProseOrUnsettledReply() {
        assertEquals(listOf(1L), pocketQuietChatRows(listOf(prompt, start, progress, plan, answer), true, "/project").map { it.seq })
    }
    @Test fun historicalReplyRemainsVisibleDuringNewTurn() {
        val secondPrompt = prompt.copy(seq = 9)
        val secondStart = TurnStartNode(10, 2)
        assertEquals(listOf(9L, 7L, 1L), pocketQuietChatRows(
            listOf(prompt, start, progress, call, answer, end, secondPrompt, secondStart), true, "/project"
        ).map { it.seq })
    }
}
