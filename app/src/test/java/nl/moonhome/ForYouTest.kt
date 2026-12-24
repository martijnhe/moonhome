package nl.moonhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForYouTest {
    private var n = 0
    private fun app(name: String, title: String, kind: Kind? = null, year: Int? = null) =
        Media(key = "$name${n++}", packageName = name, sourceLabel = name, title = title, kind = kind, year = year)
    private fun jelly(title: String, kind: Kind = Kind.Movie, year: Int? = null, original: String? = null) =
        Media(key = "jf${n++}", jellyfinId = "$n", title = title, kind = kind, year = year, originalTitle = original)
    private fun List<Media>.shape() = map { m -> m.title to m.places.map { it.sourceLabel } }

    @Test fun servicesTakeTurns() {
        val r = ForYou.combine(listOf(listOf(jelly("A"), jelly("B")), listOf(app("X", "C"), app("X", "D"), app("X", "E"))), emptyList(), 4)
        assertEquals(listOf("A", "C", "B", "D"), r.map { it.title })
    }

    @Test fun sameTitleBecomesOneCard() {
        val r = ForYou.combine(listOf(listOf(app("Y", "Amélie (2001)")), listOf(app("X", "AMELIE", Kind.Movie, 2001))), listOf(jelly("Amelie", year = 2001)), 9)
        assertEquals(listOf("Amelie" to listOf("Jellyfin", "X", "Y")), r.shape())
    }

    @Test fun libraryAddsPlacesButNoCards() {
        assertEquals(listOf("Q" to emptyList<String>()), ForYou.combine(listOf(listOf(app("X", "Q"))), listOf(jelly("Other")), 9).shape())
    }

    @Test fun originalTitleCounts() {
        val r = ForYou.combine(listOf(listOf(app("X", "La Casa de Papel", Kind.Series))), listOf(jelly("Money Heist", Kind.Series, original = "La casa de papel")), 9)
        assertEquals(listOf("Money Heist" to listOf("Jellyfin", "X")), r.shape())
    }

    @Test fun remakesAndOtherKindsStayApart() {
        val r = ForYou.combine(listOf(listOf(app("X", "Dune", Kind.Movie, 1984), app("X", "Fargo", Kind.Series))), listOf(jelly("Dune", year = 2021), jelly("Fargo", year = 1996)), 9)
        assertTrue(r.all { it.places.isEmpty() })
    }

    @Test fun musicIsNeverMerged() {
        val r = ForYou.combine(listOf(listOf(app("X", "Heat", Kind.Other)), listOf(app("Y", "Heat", Kind.Movie))), emptyList(), 9)
        assertEquals(2, r.size)
    }

    @Test fun twiceInOneAppIsOnePlace() {
        val r = ForYou.combine(listOf(listOf(app("X", "Lost", Kind.Series), app("X", "Lost: Season 2", Kind.Series))), emptyList(), 9)
        assertEquals(listOf("Lost" to emptyList<String>()), r.shape())
    }

    @Test fun titlesWithoutLettersDoNotMerge() {
        assertEquals(2, ForYou.combine(listOf(listOf(app("X", "!!!"), app("Y", "???"))), emptyList(), 9).size)
    }
}
