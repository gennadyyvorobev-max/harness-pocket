package com.labteto.dshmobile.core.pocket

import kotlin.test.*

class PocketFeaturesTest {
    private val none = FeatureJournal()
    private val ticket = "p314"
    private val calculator = PocketFeature("drr", "Калькулятор ДРР", listOf("Расход", "Выручка"), "percent")
    private val proposal = """{"v":1,"ticket":"p314","id":"drr","title":"Калькулятор ДРР","fields":["Расход","Выручка"],"mode":"percent"}"""
    private fun block(json: String = proposal) = "```harness-feature\n$json\n```"

    @Test fun createPreviewRunUpdatePersistDeleteAndUndo() {
        val first = assertNotNull(PocketFeatures.proposal(block(), ticket, none))
        assertEquals(emptyList(), none.features)
        assertEquals("33.333333 %", PocketFeatures.run(first.feature, listOf("100  ".trim(), "300")))
        val added = assertNotNull(PocketFeatures.replace(none, first))
        assertEquals(listOf(calculator), added.features)
        assertNull(PocketFeatures.replace(added, first))
        val updated = assertNotNull(PocketFeatures.preview(calculator.copy(title = "ДРР в процентах"), added))
        val after = assertNotNull(PocketFeatures.replace(added, updated))
        assertEquals("ДРР в процентах", after.features.single().title)
        val restored = PocketFeatures.restore(PocketFeatures.save(after))
        assertEquals(after, restored)
        assertNull(PocketFeatures.remove(restored, "drr", 0))
        val deleted = assertNotNull(PocketFeatures.remove(restored, "drr", restored.revision))
        assertTrue(deleted.features.isEmpty())
        assertEquals(restored.features, assertNotNull(PocketFeatures.undo(deleted)).features)
    }

    @Test fun ratiosAndInvalidInput() {
        assertEquals("30.5 %", PocketFeatures.run(calculator, listOf("30,50", "100")))
        assertNull(PocketFeatures.run(calculator, listOf("210", "0")))
        assertNull(PocketFeatures.run(calculator, listOf("1;echo", "100")))
        assertNull(PocketFeatures.run(calculator, listOf("NaN", "1")))
        assertEquals("2.5", PocketFeatures.run(calculator.copy(mode = "divide"), listOf("5", "2")))
        assertEquals("7", PocketFeatures.run(calculator.copy(mode = "sum"), listOf("5", "2")))
    }

    @Test fun cleanersAreOrderedAndDeterministic() {
        assertEquals("a\nb", PocketFeatures.run(PocketFeatures.example, listOf(" b \r\n\r\n  a\r\nb ")))
        val count = PocketFeatures.example.copy(steps = listOf("trim_lines", "unique_lines", "count_lines"))
        assertEquals("2", PocketFeatures.run(count, listOf(" b \n a\nb \n\n")))
        assertNull(PocketFeatures.preview(count.copy(steps = listOf("count_lines", "sort_lines")), none))
        assertNull(PocketFeatures.preview(count.copy(steps = listOf("exec")), none))
    }

    @Test fun formUsesLiteralNonRecursiveSubstitution() {
        val form = PocketFeature("brief", "Бриф", listOf("Тема", "Цель"), "chat_draft", template = "Подготовь бриф: {{1}}; цель: {{2}}")
        assertEquals("Подготовь бриф: {{2}}; цель: \\$5", PocketFeatures.run(form, listOf("{{2}}", "\\$5")))
        assertNull(PocketFeatures.preview(form.copy(template = "/shell {{1}} {{2}}"), none))
        assertNull(PocketFeatures.preview(form.copy(template = "Шаблон {{1}}"), none))
        assertNull(PocketFeatures.preview(form.copy(template = "Шаблон {{1}} {{2}} {{999999999999999999999}}"), none))
        assertNull(PocketFeatures.run(form, listOf("x".repeat(2001), "Цель")))
    }

    @Test fun uncorrelatedOrAmbiguousResponsesCannotInstall() {
        assertNull(PocketFeatures.proposal(block(), "other", none))
        assertNull(PocketFeatures.proposal(block() + "\n" + block(), ticket, none))
        assertNull(PocketFeatures.proposal(block().dropLast(3), ticket, none))
        listOf(
            proposal.replace("\"percent\"", "\"apk\""),
            proposal.replace("\"percent\"", "\"percent\",\"exec\":true"),
            proposal.replace("\"percent\"", "\"sum\",\"mode\":\"percent\""),
            proposal.replace("\"percent\"", "\"percent\",\"steps\":[[\"exec\"]]"),
            proposal.replace("\"v\":1", "\"v\":\"1\""),
        ).forEach { assertNull(PocketFeatures.proposal(block(it), ticket, none), it) }
    }

    @Test fun historyAndCatalogAreBounded() {
        var j = none
        repeat(12) {
            val p = assertNotNull(PocketFeatures.preview(calculator.copy(id = "f-$it"), j))
            j = assertNotNull(PocketFeatures.replace(j, p))
        }
        assertEquals(5, j.history.size)
        assertNull(PocketFeatures.preview(calculator, j))
        assertEquals(none, PocketFeatures.restore("{\"revision\":-1}"))
    }
}
