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

    private fun song(id: String) = Song(id, id, "a", "en", listOf(id))

    @Test
    fun coversStayInTheirPlace() {
        val (a, b, c, d) = listOf("a", "b", "c", "d").map(::song)
        val row = CoverRow(a)
        row.show(a, null, b, 1)
        assertEquals(listOf(0, 1), row.places)
        row.show(b, a, c, 1)
        assertEquals("the next song was already there", 1, row.center)
        assertEquals(listOf("a", "b", "c"), row.places.map { row.at(it)!!.id })
        row.show(a, null, b, -1)
        assertEquals(0, row.center)
        // A song from elsewhere comes in from the side the user went to.
        row.show(d, c, null, 1)
        assertEquals(1, row.center)
        assertEquals("d", row.at(1)!!.id)
        // Two songs that repeat are each other's neighbours at both sides.
        val two = CoverRow(a)
        two.show(a, b, b, 1)
        two.show(b, a, a, -1)
        assertEquals(-1, two.center)
        two.show(a, b, b, 1)
        assertEquals(0, two.center)
        // Nothing piles up however many songs go by.
        repeat(200) { two.show(song("s$it"), song("x"), song("y"), 1) }
        assertTrue(two.places.size <= 5)
    }

    @Test
    fun swipesGoWhereTheFingerMeant() {
        assertEquals("a quick flick", 1, swipeWay(0.05f, 3f, true, true))
        assertEquals("slow but far", 1, swipeWay(0.4f, 0f, true, true))
        assertEquals("too little", 0, swipeWay(0.1f, 0.2f, true, true))
        assertEquals("changed their mind", 0, swipeWay(0.4f, -3f, true, true))
        assertEquals(-1, swipeWay(-0.3f, 0f, true, true))
        assertEquals("the end of the list", 0, swipeWay(0.5f, 3f, true, false))
        assertEquals("the start", 0, swipeWay(-0.5f, -3f, false, true))
    }
}
