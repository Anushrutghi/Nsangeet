package app.wubz.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SortTest {
    private fun list(s: String) = s.map { Song("$it", "$it", "Someone", "en", listOf("$it"), 100) }
    private fun text(l: List<Song>?) = l?.joinToString("") { it.id }

    @Test
    fun songsMoveAndComeBack() {
        val all = "abcde".toList()
        assertEquals("bcdea", all.moved(0, 4).joinToString(""))
        assertEquals(all, all.moved(0, 4).moved(4, 0))
        assertEquals(all, all.moved(1, 9))
        assertEquals(all, "acde".toList().putBack(1, 'b'))
    }

    @Test
    fun oneMoveIsFound() {
        val all = "abcde".toList()
        for (a in all.indices) for (b in all.indices) {
            val goal = all.moved(a, b)
            val move = oneMove(all, goal)
            if (a == b) assertNull(move) else assertEquals(goal, all.moved(move!!.first, move.second))
        }
    }

    @Test
    fun scrollsNearTheEdgesOnly() {
        fun speed(top: Float) = edgeSpeed(top, top + 64, 0f, 700f, 90f, 1100f)
        assertEquals(0f, speed(300f), 0f)
        assertTrue(speed(10f) < speed(60f) && speed(60f) < 0)
        assertTrue(speed(630f) > speed(560f) && speed(560f) > 0)
    }

    @Test
    fun whatPlaysFollowsItsList() {
        val a = list("a")[0]
        val b = list("b")[0]
        assertEquals("bcda", text(followed(list("abcd"), list("abcd"), list("bcda"), a)))
        assertEquals("acd", text(followed(list("abcd"), list("abcd"), list("acd"), a)))
        // The song that is on is not cut off, and the list is still followed after that.
        val kept = followed(list("abcd"), list("abcd"), list("acd"), b)
        assertEquals("abcd", text(kept))
        assertEquals("dbac", text(followed(kept!!, list("acd"), list("dac"), b)))
        assertNull(followed(list("abxd"), list("abcd"), list("bacd"), a))
        assertNull(followed(list("badc"), list("abcd"), list("bacd"), a))
    }
}
