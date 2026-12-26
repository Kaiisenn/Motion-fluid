package com.kaiisenn.motionfluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val w = 1080
    private val h = 2460
    private val bar = 100

    private fun kind(vararg rects: Box) = classify(w, h, bar, rects.toList()).kind

    @Test fun punchHolePositions() {
        assertEquals(HoleKind.NONE, kind())
        assertEquals(HoleKind.CENTER, kind(Box(500, 0, 580, 90)))
        assertEquals(HoleKind.CORNER_LEFT, kind(Box(40, 0, 130, 90)))
        assertEquals(HoleKind.CORNER_RIGHT, kind(Box(950, 0, 1040, 90)))
        assertEquals(HoleKind.WIDE, kind(Box(440, 0, 640, 90)))
        assertEquals(HoleKind.UNRELIABLE, kind(Box(100, 0, 980, 90)))
        assertEquals(HoleKind.UNRELIABLE, kind(Box(500, 0, 580, 300)))
    }

    @Test fun landscapeSideHole() {
        assertEquals(HoleKind.SIDE_LEFT, classify(h, w, bar, listOf(Box(0, 500, 90, 580))).kind)
        assertEquals(HoleKind.SIDE_RIGHT, classify(h, w, bar, listOf(Box(2370, 500, 2460, 580))).kind)
    }

    @Test fun landscapePillKeepsItsThickness() {
        val hole = classify(h, w, bar, listOf(Box(0, 500, 90, 580)))
        val layout = layoutFor(h, w, 3f, bar, hole, Calibration())
        assertTrue(layout.vertical)
        assertEquals(layout.compactW, layout.thickness)
        assertTrue(layout.compactH > layout.thickness)
    }

    @Test fun layoutStaysOnScreen() {
        for (box in listOf(Box(40, 0, 130, 90), Box(500, 0, 580, 90), Box(950, 0, 1040, 90))) {
            val layout = layoutFor(w, h, 3f, bar, classify(w, h, bar, listOf(box)), Calibration())
            assertTrue(layout.compactW <= w)
            if (layout.align != Align.CENTER) assertTrue(layout.x + layout.expandedW <= w)
        }
    }

    @Test fun queueKeepsCallOnTopAndAlertsPeek() {
        data class Item(val key: String, val priority: Int, val ongoing: Boolean)
        fun add(list: List<Item>, item: Item) =
            upsert(list, item, { it.key }, { Priority.rank(it.priority, it.ongoing) })

        var list = add(emptyList(), Item("music", Priority.MEDIA, true))
        list = add(list, Item("chat", Priority.MESSAGE, false))
        assertEquals("chat", list.first().key)
        list = add(list, Item("call", Priority.CALL, true))
        assertEquals("call", list.first().key)
        repeat(30) { list = add(list, Item("n$it", Priority.OTHER, false)) }
        assertEquals(MAX_QUEUE, list.size)
    }

    @Test fun clockFormat() {
        assertEquals("0:00", formatClock(-5))
        assertEquals("1:05", formatClock(65_000))
        assertEquals("1:01:01", formatClock(3_661_000))
    }

    @Test fun lrcParsing() {
        val lines = parseLrc("[ar:x]\n[00:12.50]dua\n[00:01.2][01:00.000]satu")
        assertEquals(listOf(1_200L, 12_500L, 60_000L), lines.map { it.timeMs })
        assertEquals("dua", lines[1].text)
        assertEquals(-1, lineAt(lines, 500))
        assertEquals(1, lineAt(lines, 30_000))
    }

    @Test fun swipes() {
        assertEquals(Swipe.LEFT, classifySwipe(-90f, 10f, 40f, 18f))
        assertEquals(Swipe.UP, classifySwipe(5f, -30f, 40f, 18f))
        assertEquals(Swipe.DOWN, classifySwipe(30f, 35f, 40f, 18f))
        assertEquals(Swipe.NONE, classifySwipe(10f, 5f, 40f, 18f))
    }

    @Test fun deadlines() {
        assertEquals(5_000L, deadline(1_000, null, ongoing = false, peekMs = 4_000))
        assertEquals(null, deadline(1_000, null, ongoing = true, peekMs = 4_000))
        assertEquals(31_000L, deadline(1_000, 30_000, ongoing = true, peekMs = 4_000))
    }

    @Test fun vividColorSkipsGrey() {
        assertEquals(null, vividColor(intArrayOf(0xFF808080.toInt(), 0xFF000000.toInt())))
        assertEquals(0xFFFF0000.toInt(), vividColor(intArrayOf(0xFF808080.toInt(), 0xFF800000.toInt())))
    }

    @Test fun recorderDetection() {
        assertEquals(Scene.SCREEN_RECORD, recordingScene("com.transsion.screenrecord", "Merekam", ""))
        assertEquals(Scene.SCREEN_RECORD, recordingScene("com.android.systemui", "Perekaman layar", ""))
        assertEquals(Scene.VOICE, recordingScene("com.transsion.soundrecorder", "Merekam", "00:03"))
        assertEquals(null, recordingScene("com.whatsapp", "Teman", "halo"))
    }

    @Test fun navigationText() {
        assertEquals(-1, navTurn("Belok kiri ke Jl. Mawar"))
        assertEquals(1, navTurn("Turn right onto Page St"))
        assertEquals(0, navTurn("Terus ke Jl. Kirana"))
        assertEquals("200 m", navDistance("200 m · Jl. Mawar"))
        assertEquals("1,2 km", navDistance("dalam 1,2 km"))
        assertEquals(null, navDistance("5 menit lagi"))
    }

    @Test fun callAndPaymentText() {
        assertTrue(isAnswerLabel("Jawab"))
        assertTrue(isEndLabel("Decline"))
        assertTrue(!isAnswerLabel("Tolak"))
        assertTrue(isPaymentDone("id.dana", "DANA", "Pembayaran Rp10.000 berhasil"))
        assertTrue(!isPaymentDone("com.whatsapp", "Teman", "pembayaran berhasil"))
    }
}
