package news.piaz.shared

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI

@Serializable
data class LiveChannel(
    val id: String, val name: String, val about: String, val stream: String,
    val custom: Boolean = false, val logo: String? = null,
    /** The broadcaster's YouTube channel. Set when the channel plays its official YouTube live stream. */
    val youtube: String? = null,
    /** "independent", "mainstream" or null for channels the viewer added. */
    val group: String? = null,
    /** Request headers some web streams require (Referer, User-Agent), read from the stream list. */
    val headers: Map<String, String>? = null,
) {
    val isYouTube get() = youtube != null
    val logos get() = Logos.live(id, logo, stream) + listOfNotNull(youtube?.let { LogoSource.YouTube(it) })
    val mainstream get() = group == "mainstream"

    companion object {
        /** Reads "#EXTINF:-1 ...,Name" followed by an address. Capped so one list cannot flood the app. */
        fun playlist(text: String, limit: Int = 60): List<LiveChannel> {
            val out = mutableListOf<LiveChannel>()
            var title = ""; var logo: String? = null
            val headers = mutableMapOf<String, String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.startsWith("#EXTINF")) {
                    logo = Regex("tvg-logo=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                    title = line.substringAfterLast(",", "").trim()
                    Regex("http-referrer=\"([^\"]+)\"").find(line)?.let { headers["Referer"] = it.groupValues[1] }
                    Regex("http-user-agent=\"([^\"]+)\"").find(line)?.let { headers["User-Agent"] = it.groupValues[1] }
                } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) headers["Referer"] = line.substringAfter("=")
                else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) headers["User-Agent"] = line.substringAfter("=")
                else if (line.isNotEmpty() && !line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://"))) {
                    if (out.none { it.id == line }) {
                        val host = runCatching { URI(line).host }.getOrNull()
                        out += LiveChannel(line, title.ifEmpty { host ?: "Channel" }, "Added by you", line, custom = true, logo = logo, headers = headers.toMap().ifEmpty { null })
                    }
                    title = ""; logo = null; headers.clear()
                    if (out.size == limit) break
                }
            }
            return out
        }

        /** Opens the address for real: refuses pages that merely look like a stream. */
        suspend fun plays(url: String): Boolean = runCatching {
            val head = Net.text(url).take(4000)
            head.contains("#EXTM3U")
        }.getOrDefault(false)
    }
}

class Problem(text: String) : Exception(text)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Live channels on phone and TV: the groups in app-config.json plus any the viewer adds.
 * Favorites float to the top in the viewer's order; pinned channels always fill the first tiles of the wall.
 * Kept in SharedPreferences, which Android backup carries to a new device.
 */
class LiveLineup(context: Context) {
    private val prefs = context.getSharedPreferences("live", Context.MODE_PRIVATE)
    var custom by mutableStateOf(load<List<LiveChannel>>("custom") ?: emptyList()); private set
    var hidden by mutableStateOf(load<Set<String>>("hidden") ?: emptySet()); private set
    var favorites by mutableStateOf(load<List<String>>("favorites") ?: emptyList()); private set
    var pins by mutableStateOf(load<Set<String>>("pins") ?: emptySet()); private set

    private val config get() = Config.current
    val builtIn get() = config.liveChannels
    val all get() = (custom + builtIn).distinctBy { it.id }.filter { !config.blocked(it.youtube, it.name) }
    fun group(id: String) = builtIn.filter { it.group == id && it.id !in hidden }
    val groups get() = config.live.groups

    /** Everything the viewer can watch, favorites first in their order. */
    val live: List<LiveChannel>
        get() {
            val shown = all.filter { it.id !in hidden }
            val fav = favorites.mapNotNull { id -> shown.firstOrNull { it.id == id } }
            return fav + shown.filter { it.id !in favorites }
        }
    val favoriteChannels get() = favorites.mapNotNull { id -> all.firstOrNull { it.id == id } }

    /** What fills the wall: pins, then favorites, then the config's defaults, then the rest. */
    val wallOrder: List<LiveChannel>
        get() {
            val l = live
            val pinned = l.filter { it.id in pins }
            val defaults = config.live.defaults.mapNotNull { id -> l.firstOrNull { it.id == id } }
            val independent = l.filter { !it.mainstream }
            return (pinned + favoriteChannels.filter { it.id !in hidden } + defaults + independent + l).distinctBy { it.id }
        }

    fun isFavorite(c: LiveChannel) = c.id in favorites
    fun isPinned(c: LiveChannel) = c.id in pins
    fun toggleFavorite(c: LiveChannel) { favorites = if (c.id in favorites) favorites - c.id else favorites + c.id; save("favorites", favorites) }
    fun togglePin(c: LiveChannel) {
        pins = if (c.id in pins) pins - c.id else pins + c.id; save("pins", pins)
        if (c.id in pins && c.id !in favorites) toggleFavorite(c)
    }
    /** Moves a favorite to a new place in the list (drag on phones, hold Select on TV). */
    fun move(id: String, to: Int) {
        val l = favorites.toMutableList()
        if (!l.remove(id)) return
        l.add(to.coerceIn(0, l.size), id)
        favorites = l; save("favorites", favorites)
    }

    fun contains(c: LiveChannel) = live.any { it.id == c.id || (c.youtube != null && it.youtube == c.youtube) || it.name.equals(c.name, ignoreCase = true) }
    fun add(c: LiveChannel) {
        hidden = hidden - c.id; save("hidden", hidden)
        if (all.any { it.id == c.id || (c.youtube != null && it.youtube == c.youtube) }) return
        custom = listOf(c) + custom; save("custom", custom)
    }

    /** A stream or playlist address pasted by hand (F-Droid build only). Returns what was added. */
    suspend fun add(address: String): String {
        val a = address.trim().let { if (it.contains("://")) it else "https://$it" }
        if (!(a.startsWith("http://") || a.startsWith("https://"))) throw Problem("Use a full stream address.")
        val text = runCatching { Net.text(a) }.getOrNull()
        if (text != null && text.contains("#EXTINF") && !text.contains("#EXT-X-")) {
            val found = LiveChannel.playlist(text).filter { c -> all.none { it.id == c.id } && !config.blocked(null, c.name) }
            if (found.isEmpty()) throw Problem("No new channels were found in that playlist.")
            found.reversed().forEach(::add)
            return if (found.size == 1) found[0].name else "${found.size} channels"
        }
        if (text == null || !text.contains("#EXTM3U")) throw Problem("That address is not a live stream this device can play.")
        val c = LiveChannel(a, runCatching { URI(a).host }.getOrNull() ?: "Live stream", "Added by you", a, custom = true)
        add(c); return c.name
    }

    fun toggle(c: LiveChannel) { hidden = if (c.id in hidden) hidden - c.id else hidden + c.id; save("hidden", hidden) }
    fun remove(c: LiveChannel) {
        custom = custom.filter { it.id != c.id }; save("custom", custom)
        if (c.id in favorites) toggleFavorite(c)
        if (c.id in pins) { pins = pins - c.id; save("pins", pins) }
    }
    fun removeAllCustom() { custom = emptyList(); save("custom", custom) }

    private inline fun <reified T> save(k: String, v: T) = prefs.edit().putString(k, json.encodeToString(v)).apply()
    private inline fun <reified T> load(k: String): T? = prefs.getString(k, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }
}
