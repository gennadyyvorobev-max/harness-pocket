package com.labteto.dshmobile.ui.screens.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.labteto.dshmobile.core.session.ChatNode
import com.labteto.dshmobile.ui.components.FeatherIcons
import com.labteto.dshmobile.ui.components.clickable
import com.labteto.dshmobile.ui.theme.DsShapes
import com.labteto.dshmobile.ui.theme.DsTheme
import com.labteto.dshmobile.ui.theme.DsType

/** Separate from general Markdown references: opening a Pocket attachment checks the resolved workspace. */
val LocalPocketArtifactOpener = staticCompositionLocalOf<(root: String, path: String) -> Unit> { { _, _ -> } }

/** An actual session file entry point, not a folder or URL in model prose. */
@Composable
fun PocketFileCards(nodes: List<ChatNode>, turn: Int, cwd: String?) {
    val root = cwd ?: return
    val files = remember(nodes, turn, cwd) { pocketGeneratedFiles(nodes, turn, cwd) }
    if (files.isEmpty()) return
    val open = LocalPocketArtifactOpener.current
    val colors = DsTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (path in files) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DsShapes.block,
                color = colors.bgLayer1,
                border = BorderStroke(1.dp, colors.borderL2),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable(role = Role.Button) { open(root, path) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Icon(FeatherIcons.FileText, null, Modifier.size(19.dp), tint = colors.labelSecondary)
                    val name = path.substringAfterLast('/')
                    Column(Modifier.weight(1f)) {
                        Text(
                            technicalDisplay(name),
                            style = DsType.small13Strong,
                            color = colors.labelPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            name.substringAfterLast('.').uppercase(),
                            style = DsType.label12,
                            color = colors.labelSecondary,
                        )
                    }
                    Icon(FeatherIcons.ChevronRight, null, Modifier.size(16.dp), tint = colors.labelTertiary)
                }
            }
        }
    }
}
