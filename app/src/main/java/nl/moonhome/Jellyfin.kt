package nl.moonhome

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

class HttpException(val code: Int) : IOException("HTTP $code")

data class FoundServer(val name: String, val url: String)

class Jellyfin(private val deviceId: String) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private suspend fun call(
        method: String,
        base: String,
        path: String,
        token: String? = null,
        query: Map<String, Any?> = emptyMap(),
        body: JSONObject? = null,
    ): String = withContext(Dispatchers.IO) {
        val url = (base + path).toHttpUrlOrNull()?.newBuilder() ?: throw IOException("Not a valid address")
        query.forEach { (k, v) -> if (v != null) url.addQueryParameter(k, v.toString()) }
        val auth = buildString {
            append("MediaBrowser Client=\"Moonhome\", Device=\"Google TV\", DeviceId=\"$deviceId\", Version=\"1.0\"")
            if (token != null) append(", Token=\"$token\"")
        }
        val request = Request.Builder().url(url.build())
            .header("Authorization", auth)
            .header("Accept", "application/json")
            .method(
                method,
                if (method == "GET") null
                else (body?.toString() ?: "").toRequestBody("application/json".toMediaType()),
            )
            .build()
        http.newCall(request).execute().use {
            if (!it.isSuccessful) throw HttpException(it.code)
            it.body.string()
        }
    }

    private suspend fun get(s: Session, path: String, vararg query: Pair<String, Any?>) =
        call("GET", s.url, path, s.token, query.toMap())

    // ---- Signing in ----

    /** Asks the local network which Jellyfin servers are around. */
    suspend fun discover(): List<FoundServer> = withContext(Dispatchers.IO) {
        val answers = mutableSetOf<Pair<String, String>>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 1500
                val ask = "Who is JellyfinServer?".toByteArray()
                socket.send(DatagramPacket(ask, ask.size, InetAddress.getByName("255.255.255.255"), 7359))
                val buffer = ByteArray(4096)
                while (true) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try { socket.receive(packet) } catch (_: SocketTimeoutException) { break }
                    runCatching {
                        val address = JSONObject(String(packet.data, 0, packet.length)).getString("Address")
                        answers += address.trimEnd('/') to packet.address.hostAddress!!
                    }
                }
            }
        }
        // A server in Docker reports an address only Docker can reach, so
        // fall back on where the answer came from.
        coroutineScope {
            answers.map { (address, sender) -> async { firstServer(listOf(address) + guesses(sender)) } }.awaitAll()
        }.filterNotNull().distinctBy { it.url }
    }

    /** Finds the server behind what the user typed, trying the usual ports. */
    suspend fun resolve(input: String): FoundServer {
        // People also paste the address bar: http://nas:8096/web/#/home
        val typed = input.trim().substringBefore("/web").trimEnd('/')
        if (typed.isEmpty()) throw IOException("Type a server address first")
        val tries = when {
            "://" in typed -> listOf(typed)
            ':' in typed.substringBefore('/') -> listOf("http://$typed", "https://$typed")
            else -> guesses(typed)
        }
        return firstServer(tries) ?: throw IOException(
            "No Jellyfin server found at $typed. If it uses its own port, add it, like $typed:1234",
        )
    }

    /** 8096 is Jellyfin's own port, 30013 the one TrueNAS gives it. */
    private fun guesses(host: String) = listOf("http://$host:8096", "http://$host:30013", "https://$host", "http://$host")

    /** Asks all of [urls] at once and takes the first in the list that is a Jellyfin server. */
    private suspend fun firstServer(urls: List<String>): FoundServer? = coroutineScope {
        urls.map { url ->
            async {
                try {
                    val info = JSONObject(call("GET", url, "/System/Info/Public"))
                    if (info.has("ServerName")) FoundServer(info.getString("ServerName"), url) else null
                } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            }
        }.awaitAll().firstNotNullOfOrNull { it }
    }

    /** Returns the secret to poll with and the code to show. */
    suspend fun startQuickConnect(url: String): Pair<String, String> {
        val json = JSONObject(call("POST", url, "/QuickConnect/Initiate"))
        return json.getString("Secret") to json.getString("Code")
    }

    suspend fun quickConnectApproved(url: String, secret: String): Boolean =
        JSONObject(call("GET", url, "/QuickConnect/Connect", query = mapOf("secret" to secret)))
            .optBoolean("Authenticated")

    suspend fun finishQuickConnect(server: FoundServer, secret: String): Session = session(
        server,
        call("POST", server.url, "/Users/AuthenticateWithQuickConnect", body = JSONObject().put("Secret", secret)),
    )

    suspend fun signIn(server: FoundServer, user: String, password: String): Session = session(
        server,
        call(
            "POST", server.url, "/Users/AuthenticateByName",
            body = JSONObject().put("Username", user).put("Pw", password),
        ),
    )

    private fun session(server: FoundServer, response: String): Session {
        val json = JSONObject(response)
        val user = json.getJSONObject("User")
        return Session(server.url, json.getString("AccessToken"), user.getString("Id"), user.getString("Name"), server.name)
    }

    suspend fun signOut(s: Session) {
        runCatching { call("POST", s.url, "/Sessions/Logout", s.token) }
    }

    // ---- Reading ----

    suspend fun libraries(s: Session): List<Library> =
        JSONObject(get(s, "/UserViews", "userId" to s.userId)).items().map {
            Library(it.getString("Id"), it.optString("Name"), it.text("CollectionType") ?: "")
        }

    suspend fun resume(s: Session): List<Media> = JSONObject(
        get(
            s, "/UserItems/Resume",
            "userId" to s.userId, "mediaTypes" to "Video", "limit" to 20,
            "fields" to FIELDS, "enableTotalRecordCount" to false,
        ),
    ).items().map { media(s, it) }

    suspend fun nextUp(s: Session): List<Media> = JSONObject(
        get(
            s, "/Shows/NextUp",
            "userId" to s.userId, "limit" to 20, "fields" to FIELDS,
            "enableResumable" to false, "enableTotalRecordCount" to false,
        ),
    ).items().map { media(s, it) }

    suspend fun latest(s: Session, library: Library): List<Media> = JSONArray(
        get(s, "/Items/Latest", "userId" to s.userId, "parentId" to library.id, "limit" to 16, "fields" to FIELDS),
    ).objects().map { media(s, it) }

    /** Moonfin's media bar default: random films and series that have a backdrop. */
    suspend fun featured(s: Session, count: Int = 10): List<Media> = JSONObject(
        get(
            s, "/Items",
            "userId" to s.userId, "recursive" to true, "includeItemTypes" to "Movie,Series",
            "sortBy" to "Random", "imageTypes" to "Backdrop", "limit" to count, "fields" to FIELDS,
            "enableTotalRecordCount" to false,
        ),
    ).items().map { media(s, it) }

    // ---- Suggestions. The server works these out from what you watched. ----

    suspend fun suggestions(s: Session): List<Media> = JSONObject(
        get(s, "/Items/Suggestions", "userId" to s.userId, "type" to "Movie,Series", "limit" to 20, "fields" to FIELDS),
    ).items().map { media(s, it) }

    /** "Because you watched …" rows. */
    suspend fun recommendations(s: Session): List<MediaRow> = JSONArray(
        get(s, "/Movies/Recommendations", "userId" to s.userId, "categoryLimit" to 5, "itemLimit" to 16, "fields" to FIELDS),
    ).objects().mapIndexedNotNull { i, j ->
        val name = j.text("BaselineItemName") ?: return@mapIndexedNotNull null
        val title = when (j.optString("RecommendationType")) {
            "SimilarToRecentlyPlayed" -> "Because you watched $name"
            "SimilarToLikedItem" -> "Because you like $name"
            "HasDirectorFromRecentlyPlayed", "HasLikedDirector" -> "Directed by $name"
            "HasActorFromRecentlyPlayed", "HasLikedActor" -> "With $name"
            else -> name
        }
        MediaRow("rec:$i:$name", title, j.items().map { media(s, it) })
    }

    /** Every film and series, to tell which suggestions you already have. */
    suspend fun everything(s: Session): List<Media> = JSONObject(
        get(
            s, "/Items",
            "userId" to s.userId, "recursive" to true, "includeItemTypes" to "Movie,Series",
            "fields" to "OriginalTitle", "enableTotalRecordCount" to false,
        ),
    ).items().map { media(s, it) }

    suspend fun similar(s: Session, id: String): List<Media> = JSONObject(
        get(s, "/Items/$id/Similar", "userId" to s.userId, "limit" to 16, "fields" to FIELDS),
    ).items().map { media(s, it) }

    suspend fun search(s: Session, term: String): List<Media> = JSONObject(
        get(
            s, "/Items",
            "userId" to s.userId, "recursive" to true, "includeItemTypes" to "Movie,Series,Episode",
            "searchTerm" to term, "limit" to 24, "fields" to FIELDS, "enableTotalRecordCount" to false,
        ),
    ).items().map { media(s, it) }

    // ---- Changing (only from the long-press menu) ----

    suspend fun markWatched(s: Session, id: String) {
        call("POST", s.url, "/UserPlayedItems/$id", s.token, mapOf("userId" to s.userId))
    }

    suspend fun clearProgress(s: Session, id: String) {
        call(
            "POST", s.url, "/UserItems/$id/UserData", s.token, mapOf("userId" to s.userId),
            JSONObject().put("PlaybackPositionTicks", 0),
        )
    }

    fun avatar(s: Session) = "${s.url}/UserImage?userId=${s.userId}"

    private fun media(s: Session, j: JSONObject): Media {
        val id = j.getString("Id")
        val episode = j.optString("Type") == "Episode"
        val tags = j.optJSONObject("ImageTags")
        val user = j.optJSONObject("UserData")
        fun image(item: String, type: String, tag: String, width: Int) =
            "${s.url}/Items/$item/Images/$type?tag=$tag&maxWidth=$width&quality=90"

        val primary = tags?.text("Primary")
        val seriesId = j.text("SeriesId")
        val seriesPrimary = j.text("SeriesPrimaryImageTag")
        val ownBackdrop = j.optJSONArray("BackdropImageTags")?.optString(0)?.ifEmpty { null }
        val parentBackdrop = j.optJSONArray("ParentBackdropImageTags")?.optString(0)?.ifEmpty { null }
        val parentBackdropId = j.text("ParentBackdropItemId")
        val backdrop = when {
            ownBackdrop != null -> image(id, "Backdrop", ownBackdrop, 1920)
            parentBackdrop != null && parentBackdropId != null -> image(parentBackdropId, "Backdrop", parentBackdrop, 1920)
            else -> null
        }
        val own = primary?.let { image(id, "Primary", it, 600) }
        val logo = tags?.text("Logo")?.let { image(id, "Logo", it, 700) }
            ?: j.text("ParentLogoImageTag")?.let { t -> j.text("ParentLogoItemId")?.let { image(it, "Logo", t, 700) } }

        val runtime = j.optLong("RunTimeTicks", 0) / TICKS_PER_MINUTE
        val position = (user?.optLong("PlaybackPositionTicks", 0) ?: 0) / TICKS_PER_MINUTE
        val percent = user?.optDouble("PlayedPercentage", 0.0)?.takeIf { it > 0 }
        val season = j.optInt("ParentIndexNumber", -1)
        val number = j.optInt("IndexNumber", -1)

        return Media(
            key = "jf:$id",
            jellyfinId = id,
            seriesId = seriesId,
            originalTitle = j.text("OriginalTitle").takeIf { !episode },
            kind = when (j.optString("Type")) { "Movie" -> Kind.Movie; "Series", "Episode" -> Kind.Series; else -> Kind.Other },
            title = if (episode) j.text("SeriesName") ?: j.optString("Name") else j.optString("Name"),
            lead = if (!episode) "" else listOfNotNull(
                if (season >= 0 && number >= 0) "S$season E$number" else null,
                j.text("Name"),
            ).joinToString("  ·  "),
            overview = j.text("Overview") ?: "",
            year = j.optInt("ProductionYear", 0).takeIf { it > 0 },
            officialRating = j.text("OfficialRating"),
            runtimeMinutes = runtime.toInt().takeIf { it > 0 && j.optString("Type") != "Series" },
            genres = j.optJSONArray("Genres")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            communityRating = j.optDouble("CommunityRating", 0.0).takeIf { it > 0 },
            poster = if (episode && seriesId != null && seriesPrimary != null) {
                image(seriesId, "Primary", seriesPrimary, 400)
            } else own,
            wide = if (episode && own != null) own else backdrop?.replace("maxWidth=1920", "maxWidth=640"),
            backdrop = backdrop,
            logo = logo,
            progress = percent?.let { (it / 100).toFloat() },
            minutesLeft = if (position > 0 && runtime > position) (runtime - position).toInt() else null,
            lastPlayed = user?.text("LastPlayedDate")
                ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() } ?: 0,
        )
    }

    private companion object {
        const val FIELDS = "Overview,Genres"
        const val TICKS_PER_MINUTE = 600_000_000L
    }
}

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
private fun JSONObject.items() = getJSONArray("Items").objects()

/** optString turns a JSON null into the text "null"; this doesn't. */
private fun JSONObject.text(name: String): String? =
    if (isNull(name)) null else optString(name).ifEmpty { null }
