package nl.moonhome

/** One card in a media row, from Jellyfin or from another app's Continue Watching. */
data class Media(
    val key: String,
    /** Set for Jellyfin items. */
    val jellyfinId: String? = null,
    /** Set for episodes. */
    val seriesId: String? = null,
    /** Set for items another app published. */
    val packageName: String? = null,
    val intentUri: String? = null,
    /** Set for items this launcher remembered by itself. */
    val watchedKey: String? = null,
    val sourceLabel: String = "Jellyfin",
    val title: String,
    /** "S2 E5 · Episode name" for episodes. */
    val lead: String = "",
    val overview: String = "",
    val year: Int? = null,
    val officialRating: String? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val communityRating: Double? = null,
    val poster: String? = null,
    /** The wide picture a focused card grows into. */
    val wide: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    /** 0..1, or null when it hasn't been started. */
    val progress: Float? = null,
    val minutesLeft: Int? = null,
    val lastPlayed: Long = 0,
)

data class MediaRow(val key: String, val title: String, val items: List<Media>)

data class Library(val id: String, val name: String, val type: String)
