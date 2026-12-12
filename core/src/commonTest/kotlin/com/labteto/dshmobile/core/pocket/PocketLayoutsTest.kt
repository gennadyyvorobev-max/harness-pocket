package com.labteto.dshmobile.core.pocket

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PocketLayoutsTest {
    private val initial = PocketJournal()
    private fun preview(s: String) = PocketLayouts.preview(s, initial)

    @Test fun previewIsPureAndCanReorderWidgets() {
        val proposal = assertNotNull(preview("""{"v":1,"theme":"dark","dock":["voice","files"],"panel":["activity"],"panelTitle":"Мои задачи"}"""))
        assertEquals(PocketLayout(), initial.layout)
        val next = assertNotNull(PocketLayouts.apply(initial, proposal))
        assertEquals("dark", next.layout.theme)
        assertEquals(listOf("voice", "files"), next.layout.dock)
        assertEquals("Мои задачи", next.layout.panelTitle)
        assertEquals(initial.layout, next.history.single())
        assertEquals(1L, next.revision)
    }

    @Test fun partialUpdatePreservesOtherFields() {
        val next = assertNotNull(PocketLayouts.apply(initial, assertNotNull(preview("""{"v":1,"accent":"teal"}"""))))
        val second = assertNotNull(PocketLayouts.preview("""{"v":1,"textSize":"larger"}""", next))
        assertEquals("teal", second.next.accent)
        assertEquals("larger", second.next.textSize)
    }

    @Test fun noPrivilegedKeysOrCode() {
        listOf("permission", "token", "endpoint", "provider", "tools", "apk", "plugins", "webview", "url", "shell").forEach {
            assertNull(preview("""{"v":1,"theme":"dark","$it":true}"""), it)
        }
        assertNull(preview("""{"v":1,"dock":["delete","http://example.test"]}"""))
        assertNull(preview("""{"v":1,"panel":["files"],"panelTitle":"<script>"}"""))
    }

    @Test fun noAmbiguousShapes() {
        listOf(
            """{"v":1,"theme":"dark","theme":"light"}""",
            """{"v":"1","theme":"dark"}""",
            """{"v":2,"theme":"dark"}""",
            """{"v":1,"theme":123}""",
            """{"v":1,"accent":null}""",
            """{"v":1,"textSize":{"v":1}}""",
            """{"v":1,"dock":["files","files"]}""",
            """{"v":1,"dock":["files",42]}""",
            """{"v":1,"dock":"files"}""",
            """{"v":1,"panelTitle":"Новости\u202e"}""",
            """{"v":1,"theme":"inherit"}""",
            """{"v":1}""",
            """["dark"]""",
        ).forEach { assertNull(preview(it), it) }
    }

    @Test fun singleSettledBlockParser() {
        val opening = "```harness-ui"
        val line = """{"v":1,"theme":"dark"}"""
        val block = "$opening\n$line\n```"
        assertEquals(line, PocketLayouts.extract("Предлагаю\r\n" + block.replace("\n", "\r\n")))
        assertNull(PocketLayouts.extract("$opening\n$line"))
        assertNull(PocketLayouts.extract("$block\n$block"))
        assertNull(PocketLayouts.extract("текст ```harness-ui\n$line\n```"))
        assertNull(PocketLayouts.extract("x".repeat(33_000) + "\n" + block))
    }

    @Test fun stalePreviewCannotApplyAfterChangeOrRollback() {
        val dark = assertNotNull(preview("""{"v":1,"theme":"dark"}"""))
        val blue = assertNotNull(preview("""{"v":1,"accent":"ink"}"""))
        val next = assertNotNull(PocketLayouts.apply(initial, dark))
        assertNull(PocketLayouts.apply(next, blue))
        val restored = assertNotNull(PocketLayouts.rollback(next))
        assertEquals(initial.layout, restored.layout)
        assertEquals(2L, restored.revision)
        assertNull(PocketLayouts.apply(restored, dark))
        assertNull(PocketLayouts.rollback(restored))
    }

    @Test fun boundedHistoryRoundTripAndReset() {
        var now = initial
        repeat(24) {
            val theme = if (it % 2 == 0) "dark" else "light"
            val p = assertNotNull(PocketLayouts.preview("""{"v":1,"theme":"$theme"}""", now))
            now = assertNotNull(PocketLayouts.apply(now, p))
        }
        assertEquals(8, now.history.size)
        assertEquals(now, PocketLayouts.restore(PocketLayouts.save(now)))
        val reset = assertNotNull(PocketLayouts.clear(now))
        assertEquals(PocketLayout(), reset.layout)
        assertEquals(now.layout, assertNotNull(PocketLayouts.rollback(reset)).layout)
    }

    @Test fun corruptStorageFallsBackWithoutPermissionWrites() {
        assertEquals(initial, PocketLayouts.restore("malformed"))
        assertEquals(initial, PocketLayouts.restore("""{"revision":-7}"""))
        assertEquals(initial, PocketLayouts.restore("""{"layout":{"theme":"hacked"}}"""))
        assertEquals(initial, PocketLayouts.restore("""{"layout":{"token":"one"}}"""))
        assertEquals(initial, PocketLayouts.restore("0".repeat(17_000)))
    }

    @Test fun promptIsBoundedAndRequestIsQuoted() {
        assertNull(PocketLayouts.prompt(" "))
        assertNull(PocketLayouts.prompt("x".repeat(321)))
        val prompt = assertNotNull(PocketLayouts.prompt("Хочу \"крупный\" текст"))
        assertContains(prompt, "\\\"крупный\\\"")
        assertContains(prompt, "не меняй файлы")
        assertTrue(prompt.length < 2_000)
    }
}
