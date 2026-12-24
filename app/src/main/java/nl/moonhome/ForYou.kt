package nl.moonhome

import java.text.Normalizer
import kotlin.math.abs

/** Makes one row out of everybody's suggestions, with one card per title. */
object ForYou {
    /**
     * [sources] is one list per service, best first; they take turns. [known]
     * adds places to watch (a whole Jellyfin library, say) but no cards.
     */
    fun combine(sources: List<List<Media>>, known: List<Media>, limit: Int): List<Media> {
        val byTitle = (sources.flatten() + known).filter { it.kind != Kind.Other }
            .flatMap { m -> m.names().map { it to m } }.groupBy({ it.first }, { it.second })
        val used = mutableSetOf<String>()
        val cards = mutableListOf<Media>()
        for (item in takeTurns(sources)) {
            if (cards.size == limit) break
            if (item.key in used) continue
            val same = if (item.kind == Kind.Other) listOf(item) else
                (listOf(item) + item.names().flatMap { byTitle[it].orEmpty() }.filter { sameTitle(item, it) }).distinctBy { it.key }
            used += same.map { it.key }
            // One place per service, Jellyfin first: it has the best pictures.
            val places = same.distinctBy { it.packageName }.sortedWith(compareBy({ it.jellyfinId == null }, { it.sourceLabel.lowercase() }))
            val lead = places.first()
            cards += if (places.size == 1) lead else lead.copy(
                overview = lead.overview.ifEmpty { places.firstOrNull { it.overview.isNotEmpty() }?.overview ?: "" },
                progress = null, minutesLeft = null, places = places,
            )
        }
        return cards
    }

    private fun takeTurns(lists: List<List<Media>>) = sequence {
        for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) for (l in lists) l.getOrNull(i)?.let { yield(it) }
    }

    private fun sameTitle(a: Media, b: Media): Boolean {
        if (a.kind != null && b.kind != null && a.kind != b.kind) return false
        // Apps date a series by its first or its latest season, so years only tell films apart.
        if (a.kind == Kind.Series || b.kind == Kind.Series) return true
        val x = a.year ?: return true
        val y = b.year ?: return true
        return abs(x - y) <= 1
    }

    private fun Media.names() = listOfNotNull(title, originalTitle).map(::plain).filter { it.isNotEmpty() }.distinct()

    /** "Amélie (2001)" and "AMELIE" are the same title. */
    fun plain(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFD).lowercase()
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\((19|20)\\d\\d\\)\\s*$"), "")
        .replace(Regex("\\s*[-:|,(]\\s*(season|seizoen)\\s+\\d+\\)?\\s*$"), "")
        .replace("&", " and ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}
