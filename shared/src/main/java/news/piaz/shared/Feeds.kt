package news.piaz.shared

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One HTTP client for the app. No cookies are kept, so nothing identifies the viewer between requests. */
object Net {
    const val BROWSER_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true).build()

    suspend fun bytes(url: String, browser: Boolean = false, headers: Map<String, String> = emptyMap()): ByteArray = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(url).apply {
            if (browser) header("User-Agent", BROWSER_UA).header("Accept-Language", "en")
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(r).execute().use { resp ->
            if (resp.code != 200) throw IOException("HTTP ${resp.code}")
            resp.body?.bytes() ?: throw IOException("Empty")
        }
    }

    suspend fun text(url: String, browser: Boolean = false, headers: Map<String, String> = emptyMap()) = String(bytes(url, browser, headers), Charsets.UTF_8)

    /** POSTs a JSON body and returns the response text. Throws unless the answer is 200. */
    suspend fun post(url: String, json: String, browser: Boolean = false, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(url).post(json.toRequestBody("application/json".toMediaType())).apply {
            if (browser) header("User-Agent", BROWSER_UA).header("Accept-Language", "en")
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(r).execute().use { resp ->
            if (resp.code != 200) throw IOException("HTTP ${resp.code}")
            resp.body?.string() ?: throw IOException("Empty")
        }
    }
}

/** Minimal parser for RSS and Atom. Each item keeps the first text value and first attributes per element. */
class FeedParser private constructor() {
    class Item { val text = mutableMapOf<String, String>(); val attrs = mutableMapOf<String, Map<String, String>>() }
    val items = mutableListOf<Item>()
    var feedTitle = ""; private set
    var feedImage: String? = null; private set

    companion object {
        fun parse(xml: String): FeedParser {
            val f = FeedParser()
            val p = Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            p.setInput(xml.reader())
            var current: Item? = null
            val buffer = StringBuilder()
            var e = p.eventType
            while (e != XmlPullParser.END_DOCUMENT) {
                when (e) {
                    XmlPullParser.START_TAG -> {
                        buffer.setLength(0)
                        val n = p.name
                        val a = (0 until p.attributeCount).associate { p.getAttributeName(it) to p.getAttributeValue(it) }
                        if (n == "item" || n == "entry") current = Item()
                        else if (current != null) { if (n !in current.attrs && a.isNotEmpty()) current.attrs[n] = a }
                        else if (n == "itunes:image") a["href"]?.let { f.feedImage = it }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> buffer.append(p.text)
                    XmlPullParser.END_TAG -> {
                        val n = p.name
                        val t = buffer.toString().trim()
                        buffer.setLength(0)
                        if (n == "item" || n == "entry") { current?.let { f.items += it }; current = null }
                        else if (current != null) { if (n !in current.text && t.isNotEmpty()) current.text[n] = t }
                        else if (n == "title" && f.feedTitle.isEmpty()) f.feedTitle = t
                        else if (n == "url" && f.feedImage == null) f.feedImage = t
                    }
                }
                e = p.next() // merges text, CDATA and entities
            }
            return f
        }
    }
}

object Feeds {
    private const val BASE = "https://uoaatvrighkyjjrfyjia.supabase.co/functions/v1/"
    private fun rfc(s: String?): Long? = s?.let {
        listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z").firstNotNullOfOrNull { f ->
            runCatching { SimpleDateFormat(f, Locale.US).parse(it)?.time }.getOrNull()
        }
    }
    private fun iso(s: String?): Long? = s?.let { runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(it)?.time }.getOrNull() }
    fun clean(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    fun plain(html: String) = clean(
        html.replace("</p>", "\n\n").replace(Regex("<br[^>]*>"), "\n").replace(Regex("<[^>]+>"), "")
    ).trim()
    private fun seconds(s: String?) = (s ?: "").split(":").fold(0.0) { acc, p -> acc * 60 + (p.toDoubleOrNull() ?: 0.0) }

    /** The public anon key piaz.news ships in its own JavaScript. Read-only access to published stories. */
    private const val ANON = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InVvYWF0dnJpZ2hreWpqcmZ5amlhIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NTkyOTQxNTksImV4cCI6MjA3NDg3MDE1OX0.Nx6bm8afDN0nmuVuLVnPLHlhQwyzW9-TqkqbZTTsxSQ"
    private const val REST = "https://uoaatvrighkyjjrfyjia.supabase.co/rest/v1/"

    /** One page of published stories, newest first. The site's REST API pages; the RSS function does not. */
    suspend fun storyPage(offset: Int, limit: Int = 20): List<Story> {
        val url = REST + "articles_published?select=slug,published_at,cover_image_url,featured_image_url,rewrites!inner(hed,dek,body_html),articles_raw(image_url,source_site)" +
            "&published_at=not.is.null&order=published_at.desc&limit=$limit&offset=$offset"
        val text = Net.text(url, headers = mapOf("apikey" to ANON, "Authorization" to "Bearer $ANON"))
        val arr = org.json.JSONArray(text)
        val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val slug = o.optString("slug").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val rw = o.optJSONObject("rewrites") ?: o.optJSONArray("rewrites")?.optJSONObject(0) ?: return@mapNotNull null
            val raw = o.optJSONObject("articles_raw") ?: o.optJSONArray("articles_raw")?.optJSONObject(0)
            fun str(j: org.json.JSONObject?, k: String) = j?.optString(k)?.takeIf { it.isNotEmpty() && it != "null" }
            val date = runCatching { utc.parse(o.optString("published_at").take(19))?.time }.getOrNull() ?: return@mapNotNull null
            Story(
                title = clean(str(rw, "hed") ?: return@mapNotNull null), summary = clean(str(rw, "dek") ?: ""),
                source = str(raw, "source_site")?.split(" - ")?.get(0) ?: "The Piaz",
                link = "https://piaz.news/article/$slug",
                image = str(o, "cover_image_url") ?: str(o, "featured_image_url") ?: str(raw, "image_url"),
                date = date,
                body = str(rw, "body_html")?.let(::plain),
            )
        }
    }

    suspend fun stories(): List<Story> {
        val xml = FeedParser.parse(Net.text(BASE + "rss-feed"))
        return xml.items.mapNotNull { i ->
            val t = i.text["title"] ?: return@mapNotNull null
            val l = i.text["link"] ?: return@mapNotNull null
            val d = rfc(i.text["pubDate"]) ?: return@mapNotNull null
            Story(
                title = clean(t), summary = clean(i.text["description"] ?: ""),
                source = (i.text["source"] ?: "The Piaz").split(" - ")[0], link = l,
                image = i.attrs["enclosure"]?.get("url")?.let(::clean), date = d,
                body = i.text["content:encoded"]?.let(::plain),
            )
        }
    }

    suspend fun episodes(): List<Episode> {
        val xml = FeedParser.parse(Net.text(BASE + "podcast-rss"))
        return xml.items.mapNotNull { i ->
            val t = i.text["title"] ?: return@mapNotNull null
            val a = i.attrs["enclosure"]?.get("url") ?: return@mapNotNull null
            val d = rfc(i.text["pubDate"]) ?: return@mapNotNull null
            Episode(i.text["guid"] ?: a, t, i.text["description"] ?: "", a, d, seconds(i.text["itunes:duration"]))
        }
    }

    /** YouTube keeps separate long-form (UULF) and Shorts (UUSH) playlists. The mixed feed is the fallback. */
    suspend fun videos(c: Channel): List<Video> = coroutineScope {
        val suffix = c.id.drop(2)
        val long = async { runCatching { playlist("playlist_id=UULF$suffix", c, false) }.getOrNull() }
        val short = async { runCatching { playlist("playlist_id=UUSH$suffix", c, true) }.getOrNull() }
        val l = long.await(); val s = short.await()
        if (l == null && s == null) playlist("channel_id=${c.id}", c, null)
        else ((l ?: emptyList()) + (s ?: emptyList())).sortedByDescending { it.date }
    }

    private suspend fun playlist(q: String, c: Channel, short: Boolean?): List<Video> {
        val xml = FeedParser.parse(Net.text("https://www.youtube.com/feeds/videos.xml?$q"))
        return xml.items.mapNotNull { i ->
            val id = i.text["yt:videoId"] ?: return@mapNotNull null
            val t = i.text["title"] ?: return@mapNotNull null
            val d = iso(i.text["published"]) ?: return@mapNotNull null
            Video(
                id, clean(t), c.id, c.name, i.text["media:description"] ?: "", d,
                i.attrs["media:statistics"]?.get("views")?.toIntOrNull() ?: 0,
                short ?: (i.attrs["link"]?.get("href")?.contains("/shorts/") == true),
            )
        }
    }

    /** The channel's live video if it is streaming now, from its /live page. Null when it is not live. */
    suspend fun live(c: Channel): Video? {
        val html = Net.text("https://www.youtube.com/channel/${c.id}/live", browser = true)
        if (!html.contains("\"isLive\":true") || html.contains("\"isUpcoming\":true")) return null
        val id = Regex("<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/watch\\?v=([A-Za-z0-9_-]{11})").find(html)?.groupValues?.get(1) ?: return null
        val title = Regex("<meta name=\"title\" content=\"([^\"]*)\"").find(html)?.groupValues?.get(1)?.let(::clean) ?: "Live"
        return Video(id, title, c.id, c.name, "", System.currentTimeMillis(), 0, false)
    }

    private val idPattern = Regex("UC[A-Za-z0-9_-]{22}")

    /** Accepts a channel ID, @handle or any YouTube channel link. */
    suspend fun resolve(input: String): Channel {
        val s = input.trim()
        val id = idPattern.find(s)?.value ?: run {
            val handle = Regex("@[\\w.\\-]+").find(s)?.value
                ?: if (Regex("^[A-Za-z0-9._-]{3,30}$").matches(s)) "@$s" else throw IOException("Not a channel")
            val html = Net.text("https://www.youtube.com/$handle", browser = true)
            Regex("(?:channel_id=|\"externalId\":\")(UC[A-Za-z0-9_-]{22})").find(html)?.groupValues?.get(1)
        } ?: throw IOException("Channel not found")
        val feed = FeedParser.parse(Net.text("https://www.youtube.com/feeds/videos.xml?channel_id=$id"))
        return Channel(id, feed.feedTitle.ifEmpty { "Channel" }, "Added by you", custom = true)
    }
}
