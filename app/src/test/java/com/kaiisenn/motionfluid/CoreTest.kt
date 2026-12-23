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
}
