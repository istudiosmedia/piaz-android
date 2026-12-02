package news.piaz.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Finds sources by name, so nobody has to type a link. YouTube channels and live broadcasts come from YouTube's own
 * search (no API key); TV streams from the public iptv-org lists of free streams (news, Persian and Arabic), which
 * only the F-Droid build searches.
 */
object Directory {
    data class Found(val id: String, val name: String, val detail: String, val logo: String? = null)

    /** A broadcaster found by name. `live` is set when it is broadcasting on YouTube right now. */
    data class TVFound(val id: String, val name: String, val detail: String, val logo: String?, val live: Boolean)

    /** One row of the Add TV channels list. */
    data class Item(val channel: LiveChannel, val detail: String, val live: Boolean)

    /** Picks shown before anyone types, so most people add a channel with one press. Blocked channels never appear. */
    val suggestedChannels get() = suggested.filter { !Config.current.blocked(it.id, it.name) }
    private val suggested = listOf(
        Found("UCDRIjKy6eZOvKtOELtTdeUA", "Breaking Points", "Independent news show"),
        Found("UCJX8Wn6opMsBng3QWh0dK6g", "Middle East Monitor", "News from West Asia"),
        Found("UCB1u_wJThc3_e5J4VVj7hQQ", "Richard Medhurst", "Independent journalist"),
        Found("UCwlvSJdcMc7iGdR-aducSog", "Geopolitical Economy Report", "Ben Norton"),
        Found("UCoJTOwZxbvq8Al8Qat2zgTA", "Kim Iversen", "Commentary"),
        Found("UCSYCo8uRGF39qDCxF870K5Q", "Owen Jones", "UK journalist"),
        Found("UCmuTmpLY35O3csvhyA6vrkg", "teleSUR English", "Caracas"),
        Found("UCgrNz-aDmcr2uuto8_DL2jg", "CGTN", "Beijing"),
        Found("UCZCFHCU-2eGF7V5ciMkoPHw", "Al Mayadeen", "Beirut, in Arabic"),
        Found("UCfiwzLy-8yKzIbsmZTzxDgw", "Al Jazeera Arabic", "Doha, in Arabic"),
        Found("UCzW1oJMWo5BpHys5QGbpJrA", "Al Mayadeen English", "Beirut"),
        Found("UC7fWeaHhqgM4Ry-RMpM2YYw", "TRT World", "Istanbul"),
    )

    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    /** Letters and digits only, for comparing names ("Al-Jazeera" and "Al Jazeera" match). */
    private fun key(s: String) = fold(s).filter { it.isLetterOrDigit() }

    // YouTube

    private const val CHANNELS = "EgIQAg=="
    private const val LIVE_NOW = "EgJAAQ=="

    /** Channels whose name matches, most relevant first. Handles and links still work too. */
    suspend fun channels(query: String): List<Found> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        if (q.contains("youtube.com") || q.startsWith("@") || Regex("UC[A-Za-z0-9_-]{22}").containsMatchIn(q)) {
            runCatching { Feeds.resolve(q) }.getOrNull()?.takeIf { !Config.current.blocked(it.id, it.name) }?.let { return listOf(Found(it.id, it.name, "YouTube channel")) }
        }
        val root = search(q, CHANNELS) ?: return emptyList()
        val out = mutableListOf<Found>()
        walk(root) { o ->
            o.optJSONObject("channelRenderer")?.let { c ->
                val id = c.optString("channelId")
                if (id.isNotEmpty() && out.none { it.id == id }) {
                    val subs = listOf(text(c.opt("videoCountText")), text(c.opt("subscriberCountText"))).firstOrNull { it.contains("subscriber") } ?: ""
                    out += Found(id, text(c.opt("title")), subs, lastThumb(c.optJSONObject("thumbnail")))
                }
            }
        }
        return out.filter { !Config.current.blocked(it.id, it.name) }.take(20)
    }

    /** Channels broadcasting live on YouTube now, one entry per channel, from YouTube's own "Live" filter. */
    suspend fun liveNow(query: String): List<TVFound> {
        val root = search(query, LIVE_NOW) ?: return emptyList()
        val out = mutableListOf<TVFound>()
        walk(root) { o ->
            o.optJSONObject("videoRenderer")?.let { v ->
                val owner = (v.optJSONObject("ownerText") ?: v.optJSONObject("longBylineText"))?.optJSONArray("runs")?.optJSONObject(0)
                val id = owner?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                val name = owner?.optString("text").orEmpty()
                if (id.startsWith("UC") && name.isNotEmpty() && out.none { it.id == id }) {
                    val thumb = lastThumb(v.optJSONObject("channelThumbnailSupportedRenderers")?.optJSONObject("channelThumbnailWithLinkRenderer")?.optJSONObject("thumbnail"))
                    val watching = text(v.opt("viewCountText"))
                    out += TVFound(id, name, if (watching.isEmpty()) "Live now" else "Live now · $watching", thumb, live = true)
                }
            }
        }
        return out.filter { !Config.current.blocked(it.id, it.name) }.take(25)
    }

    /**
     * TV channels for a name: channels live on YouTube right now first (best name match first), then other channels
     * with that name, whose live stream plays whenever they broadcast. With nothing typed, what is live in news now.
     */
    suspend fun tv(query: String): List<TVFound> = coroutineScope {
        val q = query.trim()
        val live = async { liveNow(if (q.isEmpty()) "news live" else "$q live") }
        val named = async { if (q.length > 1) channels(q) else emptyList() }
        val k = fold(q)
        fun hit(n: String) = k.isNotEmpty() && fold(n).contains(k)
        val now = live.await()
        val out = (now.filter { hit(it.name) } + now.filter { !hit(it.name) }).toMutableList()
        for (f in named.await()) if (out.none { it.id == f.id }) out += TVFound(f.id, f.name, f.detail, f.logo, live = false)
        out
    }

    /**
     * YouTube search results as JSON. Asks YouTube's own JSON search first (the one its website uses), then falls back
     * to reading the results page. `params` picks the filter: channels or live now. The consent cookie skips the
     * consent page some regions show first.
     */
    private suspend fun search(query: String, params: String): JSONObject? {
        val loc = Locale.getDefault()
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20251120.01.00")
                .put("hl", loc.language.ifEmpty { "en" }).put("gl", loc.country.ifEmpty { "US" })))
            .put("query", query).put("params", params)
        runCatching {
            JSONObject(Net.post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body.toString(), browser = true, headers = mapOf("Cookie" to "SOCS=CAI")))
        }.getOrNull()?.let { return it }
        val url = "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}&sp=${URLEncoder.encode(params, "UTF-8")}"
        val html = runCatching { Net.text(url, browser = true, headers = mapOf("Cookie" to "SOCS=CAI")) }.getOrNull() ?: return null
        for (marker in listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ")) {
            val start = html.indexOf(marker).takeIf { it >= 0 } ?: continue
            val from = start + marker.length
            val end = html.indexOf(";</script>", from).takeIf { it > 0 } ?: continue
            var raw = html.substring(from, end)
            if (raw.startsWith("'")) { // sometimes served as an escaped string
                raw = raw.drop(1).dropLast(1).replace(Regex("\\\\x([0-9A-Fa-f]{2})")) { it.groupValues[1].toInt(16).toChar().toString() }.replace("\\\\", "\\")
            }
            runCatching { JSONObject(raw) }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun text(o: Any?): String {
        val d = o as? JSONObject ?: return ""
        d.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
        val runs = d.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text") ?: "" }
    }
    private fun lastThumb(t: JSONObject?): String? {
        val a = t?.optJSONArray("thumbnails") ?: return null
        return a.optJSONObject(a.length() - 1)?.optString("url")?.takeIf { it.isNotEmpty() }?.let { if (it.startsWith("//")) "https:$it" else it }
    }
    private fun walk(o: Any?, visit: (JSONObject) -> Unit) {
        when (o) {
            is JSONObject -> { visit(o); o.keys().forEach { walk(o.opt(it), visit) } }
            is JSONArray -> for (i in 0 until o.length()) walk(o.opt(i), visit)
        }
    }

    // TV streams

    /** Streams published by the broadcasters themselves, for channels that are not on YouTube. They win over list copies. */
    val officialStreams = listOf(
        LiveChannel("https://live.presstv.co.uk/hls/presstv.m3u8", "Press TV", "Tehran, in English", "https://live.presstv.co.uk/hls/presstv.m3u8", custom = true,
            logo = "https://upload.wikimedia.org/wikipedia/commons/thumb/f/fb/Press_TV_logo.svg/960px-Press_TV_logo.svg.png"),
    )
    private val lists = listOf("categories/news", "languages/fas", "languages/ara").map { "https://iptv-org.github.io/iptv/$it.m3u" }
    /** Downloads run here, so a search that is cancelled (the viewer kept typing) never cuts one short. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var cache: List<LiveChannel> = emptyList()
    private var cachedAt = 0L
    private var loading: Deferred<List<LiveChannel>>? = null

    /** The whole directory, fetched once a day and shared by every search. Empty or partial downloads are not kept. */
    suspend fun liveDirectory(): List<LiveChannel> {
        val job = lock.withLock {
            if (cache.isNotEmpty() && System.currentTimeMillis() - cachedAt < 86_400_000) return cache
            loading ?: background.async { download() }.also { loading = it }
        }
        return job.await()
    }

    private suspend fun download(): List<LiveChannel> {
        val parts = coroutineScope { lists.map { u -> async { runCatching { LiveChannel.playlist(Net.text(u), limit = 5000) }.getOrNull() } }.awaitAll() }
        val all = parts.filterNotNull().flatten()
        val seen = mutableSetOf<String>()
        val out = all.mapNotNull { c ->
            // "Al Jazeera (1080p) [Geo-blocked]" becomes "Al Jazeera".
            val name = c.name.replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").trim()
            if (name.isEmpty() || !seen.add(fold(name))) null
            else LiveChannel(c.stream, name, "Live TV", c.stream, custom = true, logo = c.logo, headers = c.headers)
        }.filter { o -> officialStreams.none { it.name.equals(o.name, ignoreCase = true) } }
        val result = if (out.isEmpty()) emptyList() else officialStreams + out
        lock.withLock {
            if (result.isNotEmpty() && parts.none { it == null }) { cache = result; cachedAt = System.currentTimeMillis() }
            loading = null
        }
        return result
    }

    /** TV streams whose name matches, best match first. F-Droid build only; blocked names never appear. */
    suspend fun streams(query: String): List<LiveChannel> {
        if (!BuildConfig.FDROID) return emptyList()
        val q = fold(query.trim())
        if (q.length < 2) return emptyList()
        val cfg = Config.current
        return liveDirectory().filter { !cfg.blocked(null, it.name) && fold(it.name).contains(q) }
            .sortedWith(compareBy<LiveChannel> { !fold(it.name).startsWith(q) }.thenBy { it.name.length }).take(40)
    }

    /**
     * The Add TV channels list. With nothing typed: what is live on YouTube in news now. With a name: one list of
     * channels live on YouTube now, then TV streams, then other YouTube channels, best name match first in each group.
     * Live channels that do not match the name are left out; a stream is left out when the same broadcaster's YouTube
     * stream is live or the channel is already in the catalog.
     */
    suspend fun addable(query: String, catalog: List<LiveChannel>): List<Item> = coroutineScope {
        val q = query.trim()
        val tv = async { tv(q) }
        val web = async { if (q.length > 1) streams(q) else emptyList() }
        val youtube = tv.await().map { f ->
            val c = catalog.firstOrNull { it.youtube == f.id } ?: LiveChannel("yt:${f.id}", f.name, "Added by you", "", custom = true, logo = f.logo, youtube = f.id)
            Item(c, f.detail, f.live)
        }
        val streams = web.await().map { c -> Item(catalog.firstOrNull { it.stream == c.stream } ?: c, "TV stream", false) }
        rank(q, youtube, streams, catalog)
    }

    private fun rank(query: String, youtube: List<Item>, web: List<Item>, known: List<LiveChannel>): List<Item> {
        val q = key(query)
        if (q.isEmpty()) return youtube
        fun score(i: Item): Int { val k = key(i.channel.name); return if (k == q) 0 else if (k.startsWith(q)) 1 else if (k.contains(q)) 2 else 3 }
        fun source(i: Item) = if (i.live) 0 else if (i.channel.youtube == null) 1 else 2
        val official = (youtube.filter { it.live }.map { it.channel } + known).map { key(it.name) }.toSet()
        val pool = youtube.filter { !it.live || score(it) < 3 } + web.filter { key(it.channel.name) !in official && score(it) < 3 }.take(20)
        return pool.withIndex().sortedWith(compareBy({ source(it.value) }, { score(it.value) }, { it.index })).map { it.value }
    }
}
