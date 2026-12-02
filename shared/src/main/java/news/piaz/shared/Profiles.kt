package news.piaz.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.net.URI

/**
 * A source on a platform other than YouTube. These platforms offer no open feed, so the app keeps the list and opens
 * each profile in a Custom Tab (the in-app browser), where its posts and videos play as they do on the web.
 */
@Serializable
data class Profile(
    val platform: Platform,
    /** For Rumble, the path ("c/name" or "user/name"); elsewhere the handle without "@". */
    val handle: String,
    val name: String,
) {
    @Serializable
    enum class Platform(val title: String, val host: String, val letter: String, val color: Long) {
        Rumble("Rumble", "rumble.com", "R", 0xFF85BF45),
        Instagram("Instagram", "instagram.com", "IG", 0xFFD62975),
        X("X", "x.com", "X", 0xFF000000),
        Facebook("Facebook", "facebook.com", "f", 0xFF1778F2);
        val prompt get() = if (this == Rumble) "Rumble channel link or name" else "$title @handle or profile link"
    }

    val id get() = platform.name.lowercase() + ":" + handle.lowercase()
    val url get() = "https://${if (platform == Platform.X) "x.com" else "www." + platform.host}/$handle"
    val subtitle get() = if (platform == Platform.Rumble) "Rumble" else "${platform.title} · @$handle"
    val logos: List<LogoSource> get() = if (platform == Platform.Rumble) listOf(LogoSource.Rumble(handle)) else emptyList()

    companion object {
        private val reserved = setOf("home", "explore", "search", "watch", "reel", "reels", "p", "i", "intent", "share", "login", "videos", "groups", "events", "hashtag")

        /** Reads a link or handle. Returns null when it is not a profile on that platform. */
        fun parse(input: String, on: Platform): Profile? {
            var s = input.trim()
            if (s.isEmpty()) return null
            val hosts = if (on == Platform.X) listOf("x.com", "twitter.com") else listOf(on.host)
            val uri = runCatching { URI(if (s.contains("://")) s else "https://$s") }.getOrNull()
            val host = uri?.host?.lowercase()
            if (uri != null && host != null && hosts.any { host == it || host.endsWith(".$it") }) {
                val parts = (uri.path ?: "").split("/").filter { it.isNotEmpty() }
                if (on == Platform.Rumble) {
                    if (parts.size < 2 || parts[0].lowercase() !in setOf("c", "user")) return null
                    return Profile(on, parts[0].lowercase() + "/" + parts[1], parts[1])
                }
                if (on == Platform.Facebook && parts.firstOrNull() == "profile.php") {
                    val id = uri.query?.split("&")?.firstOrNull { it.startsWith("id=") }?.substringAfter("=")
                    if (!id.isNullOrEmpty()) return Profile(on, "profile.php?id=$id", "Facebook page")
                }
                s = parts.firstOrNull() ?: return null
            } else if (s.contains("/") || (s.contains(".") && s.contains(" "))) return null
            s = s.removePrefix("@")
            val ok = Regex(if (on == Platform.Rumble) "^[A-Za-z0-9_-]{2,60}$" else "^[A-Za-z0-9._]{1,50}$").matches(s)
            if (!ok || s.lowercase() in reserved) return null
            return if (on == Platform.Rumble) Profile(on, "c/$s", s) else Profile(on, s, s)
        }

        /**
         * Confirms a Rumble channel exists (HTTP 200) and reads its display name from the page title. Other platforms
         * block anonymous checks, so they are kept as typed. Offline, the profile is kept and the page shows later.
         */
        suspend fun confirm(p: Profile): Profile? {
            if (p.platform != Platform.Rumble) return p
            return withContext(Dispatchers.IO) {
                val r = Request.Builder().url(p.url).header("User-Agent", Net.BROWSER_UA).build()
                val resp = runCatching { Net.client.newCall(r).execute() }.getOrNull() ?: return@withContext p
                resp.use {
                    if (it.code != 200) return@withContext null
                    val html = it.body?.string().orEmpty()
                    val t = Regex("<title>([^<]+)</title>").find(html)?.groupValues?.get(1)
                        ?.replace("&amp;", "&")?.replace("&#039;", "'")?.trim()
                    if (t.isNullOrEmpty()) p else p.copy(name = t)
                }
            }
        }
    }
}
