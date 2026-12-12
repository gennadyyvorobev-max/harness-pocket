package com.labteto.dshmobile.ui.screens.main

import com.labteto.dshmobile.core.session.AssistantMessageNode
import com.labteto.dshmobile.core.session.ChatNode
import com.labteto.dshmobile.core.session.RewindCuts
import com.labteto.dshmobile.core.session.ToolCallNode
import com.labteto.dshmobile.core.session.TurnEndNode
import com.labteto.dshmobile.core.session.TurnErrorNode
import com.labteto.dshmobile.core.session.TurnStartNode
import com.labteto.dshmobile.core.session.UserMessageNode

/** Only final replies go to Chat. Tool and context rows remain intact for Trajectory. */
internal fun pocketQuietChatRows(nodes: List<ChatNode>, running: Boolean, cwd: String?): List<TranscriptRow> {
    val accepted = renderableChatNodes(nodes, running)
    val cutoff = nodes.filterIsInstance<TurnStartNode>().lastOrNull()
    val open = if (running) cutoff?.turn else null
    val calls = accepted.filterIsInstance<ToolCallNode>().groupBy { it.turn }
    val final = accepted.filterIsInstance<AssistantMessageNode>().asSequence()
        .filter { !it.streaming && !it.interrupted }
        .filter { it.turn != open || !running || (it.turn == null && cutoff != null && it.seq < cutoff.seq) }
        .filter { it.blocks.any { b -> (b.kind == "text" && !b.text.isNullOrBlank()) || b.kind == "image" || b.kind == "file" } }
        .filter { node -> node.blocks.none { it.kind == "tool-call" } &&
            (calls[node.turn].orEmpty().none { call -> call.step >= (node.step ?: Int.MAX_VALUE) || call.seq > node.seq }) }
        .groupBy { it.turn }
        .values.flatMap { group -> if (group.first().turn == null) group else group.takeLast(1) }
        .map { node -> node.copy(blocks = node.blocks.filter { it.kind in setOf("text", "image", "file") }) }
        .associateBy { it.seq }

    val visible = accepted.mapNotNull { node ->
        when (node) {
            is UserMessageNode -> node.takeUnless { it.isInjectedContext }
            is AssistantMessageNode -> final[node.seq]
            is TurnEndNode, is TurnErrorNode -> node
            else -> null
        }
    }.associateBy { it.seq }.toMutableMap()
    // A turn may create a file without emitting text. The TurnEnd row is the anchor in both cases.
    val cut = RewindCuts.hiddenSeqs(nodes)
    val activeNodes = if (cut.isEmpty()) nodes else nodes.filter { it.seq !in cut }
    for (node in activeNodes) {
        if (node is TurnEndNode && node.turn != open &&
            pocketGeneratedFiles(activeNodes, node.turn, cwd).isNotEmpty()
        ) visible[node.seq] = node
    }
    return visible.values.sortedByDescending { it.seq }.map { TranscriptRow.Message(it) }
}
