package com.labteto.dshmobile.core.session

import com.labteto.dshmobile.core.pocket.PocketPromptPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PocketPromptPolicyTest {
    @Test fun preserveExactDraftAndSelectLanguageAndToolScope() {
        val text = "Сделай отчёт по CPO.\n"
        val phone = PocketPromptPolicy.enrich(text, "ru-RU", true)
        assertTrue("ru-RU" in phone)
        assertTrue("/opt/pocket-documents/create.mjs" in phone)
        assertEquals(text, PocketPromptPolicy.displayed(phone))
        val remote = PocketPromptPolicy.enrich(text, "fr-FR", false)
        assertTrue("fr-FR" in remote)
        assertFalse("/opt/pocket-documents" in remote)
        assertEquals(text, PocketPromptPolicy.displayed(remote))
    }
    @Test fun commandsDoNotGoThroughTextDecoration() {
        val command = " /status"
        assertEquals(command, PocketPromptPolicy.enrich(command, "ru", true))
        assertEquals(command, PocketPromptPolicy.displayed(command))
    }
}
