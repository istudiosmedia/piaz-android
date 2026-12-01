package news.piaz.shared

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The shared app-config.json, read by every Piaz app (iOS, tvOS and Android).
 * The bundled copy in assets is used until https://piaz.news/app-config.json has been fetched once;
 * after that the last good copy is kept on disk, so it also works offline.
 */
@Serializable
data class AppConfig(
    val version: Int = 1,
    val updated: String = "",
    val live: Live = Live(),
    val searchableOnly: Names = Names(),
    val blocklist: Blocklist = Blocklist(),
    val support: Support = Support(),
    val breaking: Breaking? = null,
) {
    @Serializable data class Live(
        val groups: List<Group> = emptyList(),
        val defaults: List<String> = emptyList(),
        val maxTiles: MaxTiles = MaxTiles(),
    )
    @Serializable data class Group(val id: String, val name: String, val about: String? = null, val channels: List<Ch> = emptyList())
    @Serializable data class Ch(
        val id: String, val name: String, val about: String = "",
        val youtube: String? = null, val hls: String? = null, val permission: Boolean = false,
    )
    @Serializable data class MaxTiles(val phonePortrait: Int = 4, val phoneLandscape: Int = 6, val tablet: Int = 9, val tv: Int = 9)
    @Serializable data class Names(val names: List<String> = emptyList())
    @Serializable data class Blocklist(val youtube: List<String> = emptyList(), val names: List<String> = emptyList())
    @Serializable data class Support(
        val member: String = "https://piaz.news/support", val gift: String = "https://piaz.news/support",
        val shop: String? = null, val iap: Iap? = null,
    )
    @Serializable data class Iap(val member: String? = null, val tips: List<String> = emptyList())
    /** A story the editors marked Breaking. Shown as a banner in the apps and sent as an alert once. */
    @Serializable data class Breaking(val id: String = "", val title: String = "", val url: String = "", val until: String? = null)

    /** Never shown in suggestions, search results or defaults. Matches YouTube IDs and names. */
    fun blocked(youtube: String?, name: String): Boolean {
        if (youtube != null && youtube in blocklist.youtube) return true
        val n = name.lowercase()
        return blocklist.names.any { n.contains(it.lowercase()) }
    }

    /** Not built in or suggested, but findable by name where stream search exists. */
    fun searchableOnly(name: String) = searchableOnly.names.any { name.equals(it, ignoreCase = true) || name.lowercase().startsWith(it.lowercase()) }

    val liveChannels: List<LiveChannel>
        get() = live.groups.flatMap { g ->
            g.channels.mapNotNull { c ->
                // A raw stream is used only with written permission; otherwise the broadcaster's YouTube live stream.
                val stream = c.hls?.takeIf { c.permission }
                if (stream == null && c.youtube == null) null
                else LiveChannel(c.id, c.name, c.about, stream ?: "", youtube = if (stream == null) c.youtube else null, group = g.id)
            }
        }.filter { !blocked(it.youtube, it.name) }

    companion object {
        const val URL = "https://piaz.news/app-config.json"
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}

object Config {
    var current by mutableStateOf(AppConfig()); private set
    private lateinit var file: File
    private var fetchedAt = 0L

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "app-config.json")
        val text = runCatching { file.readText() }.getOrNull()
            ?: runCatching { ctx.assets.open("app-config.json").bufferedReader().readText() }.getOrNull()
        text?.let { parse(it) }?.let { current = it }
    }

    private fun parse(text: String) = runCatching { AppConfig.json.decodeFromString<AppConfig>(text) }.getOrNull()

    /** Fetches the hosted copy at most every 30 minutes. Keeps the old one if the new one is missing or broken. */
    suspend fun refresh(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - fetchedAt < 1_800_000) return
        val text = runCatching { Net.text(AppConfig.URL) }.getOrNull() ?: return
        val c = parse(text) ?: return
        if (c.live.groups.isEmpty()) return
        fetchedAt = System.currentTimeMillis()
        current = c
        withContext(Dispatchers.IO) { runCatching { file.writeText(text) } }
    }
}
