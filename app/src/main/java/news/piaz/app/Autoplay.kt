package news.piaz.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import news.piaz.shared.Brand
import news.piaz.shared.ChannelAvatar
import news.piaz.shared.Kicker
import news.piaz.shared.LocalPalette
import news.piaz.shared.Piaz
import news.piaz.shared.RemoteImage
import news.piaz.shared.Video
import news.piaz.shared.YouTubePlayer
import news.piaz.shared.ago

/** Watch autoplays the video most in view, muted. Wi-Fi only by default; never with Battery or Data Saver on. */
object Autoplay {
    enum class Mode(val title: String) { Wifi("Wi-Fi only"), Always("Always"), Off("Off") }
    var mode by mutableStateOf(Mode.Wifi)
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        mode = runCatching { Mode.valueOf(ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("autoplay", "Wifi")!!) }.getOrDefault(Mode.Wifi)
    }
    fun set(ctx: Context, m: Mode) { mode = m; ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("autoplay", m.name).apply() }

    fun allowed(ctx: Context): Boolean {
        load(ctx)
        if (mode == Mode.Off) return false
        val power = ctx.getSystemService(PowerManager::class.java)
        if (power?.isPowerSaveMode == true) return false
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        if (cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) return false
        if (mode == Mode.Always) return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}

/** A video card that plays muted, with captions, while it is the one most in view. Tap for sound and details. */
@Composable
fun AutoVideoCard(video: Video, playing: Boolean, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val play = playing && nav.video == null && !nav.wall && Autoplay.allowed(ctx)
    Column(modifier.clickable(onClickLabel = "Play ${video.title}") { nav.video = video }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))) {
            RemoteImage(video.thumb, Modifier.fillMaxSize(), fallback = video.thumbFallback)
            if (play) {
                YouTubePlayer(video.id, Modifier.fillMaxSize(), muted = true, focusable = false)
                // Taps open the video with sound instead of reaching YouTube's controls.
                Box(Modifier.fillMaxSize().clickable(onClickLabel = "Play with sound") { nav.video = video })
            }
        }
        Row2(video)
    }
}

@Composable
private fun Row2(video: Video) {
    val p = LocalPalette.current
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChannelAvatar(video, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(video.title, color = p.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Muted("${video.channel}  ·  ${video.date.ago()}", size = 12, maxLines = 1)
        }
    }
}

/** Followed channels that are live on YouTube right now, with a red LIVE badge. Hidden when none are. */
@Composable
fun LiveNowRow() {
    val store = Piaz.store
    val nav = LocalNav.current
    val p = LocalPalette.current
    LaunchedEffect(Unit) { while (true) { store.checkLive(); kotlinx.coroutines.delay(300_000) } }
    val live = store.channels.mapNotNull { c -> store.liveNow[c.id] }
    if (live.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker("Live now", p.alertInk, Modifier.padding(horizontal = 20.dp))
        Strip {
            items(live, key = { it.id }) { v ->
                Column(Modifier.width(78.dp).clickable(onClickLabel = "Watch ${v.channel} live") { nav.video = v }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.border(2.dp, Brand.coral, CircleShape).padding(3.dp)) { ChannelAvatar(v, 60.dp) }
                        Text("LIVE", Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFE0322F)).padding(horizontal = 5.dp, vertical = 1.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(v.channel, color = p.ink, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
