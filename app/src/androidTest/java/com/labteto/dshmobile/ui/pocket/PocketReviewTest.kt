package com.labteto.dshmobile.ui.pocket

import com.labteto.dshmobile.ui.theme.DshTheme
import com.labteto.dshmobile.ui.screens.main.ChatTopBar
import com.labteto.dshmobile.ui.screens.main.ChatTab
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.labteto.dshmobile.core.pocket.PocketJournal
import com.labteto.dshmobile.core.pocket.PocketLayouts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PocketReviewTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun modelPickerIsVisibleBeforeModelCatalogLoads() {
        var opens = 0
        composeRule.setContent {
            DshTheme {
                ChatTopBar(
                    title = "Pocket demo", running = false, models = null, agentPresetLabel = null,
                    subagentCount = 0, detailsOpen = false, tab = ChatTab.Chat, fileCount = 0,
                    needsYou = false, onOpenDrawer = {}, onOpenModels = { opens += 1 },
                    onOpenHistory = {}, onOpenPresets = {}, onOpenSubagents = {}, onOpenDetails = null,
                    onTabChange = {}, onOpenWorkspace = {}, workspaceEnabled = false, historyEnabled = false,
                )
            }
        }
        composeRule.onNodeWithText("Pocket demo").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test fun cancelDoesNotApplyAndConfirmMakesButtonsVisible() {
        var current by mutableStateOf(PocketJournal())
        var review by mutableStateOf(true)
        val pending = checkNotNull(PocketLayouts.preview("""{"v":1,"dock":["voice","files"]}""", current))
        composeRule.setContent {
            DshTheme {
                PocketDock(current.layout, { review = true }, {}, {})
                if (review) PocketReview(current.layout, pending, false, {
                    current = checkNotNull(PocketLayouts.apply(current, pending))
                    review = false
                }, { review = false })
            }
        }
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.onNodeWithTag("pocket-dock-files").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0L, current.revision) }
        composeRule.onNodeWithTag("pocket-editor").performClick()
        composeRule.onNodeWithTag("pocket-apply").performClick()
        composeRule.onNodeWithTag("pocket-dock-files").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1L, current.revision) }
    }
}
