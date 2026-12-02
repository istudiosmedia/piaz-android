package news.piaz.shared

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import android.webkit.WebView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Several live feeds at once. One is heard at a time; each channel keeps its own volume.
 * A phone shows four at most. Small tiles get small renditions so all feeds fit on one connection.
 */
class LiveWall(context: Context, val sizes: List<Int> = listOf(1, 2, 4, 6, 9)) {
    val most = sizes.last()
    /** How many this screen may show (app-config.json maxTiles: phone portrait 4, landscape 6, tablet and TV 9). */
    var max by mutableIntStateOf(sizes.last())
    val allowed get() = sizes.filter { it <= max }.ifEmpty { listOf(1) }
    /** YouTube live tiles: their WebViews, so volume and pause reach them. */
    private val webs = mutableMapOf<Int, WebView>()
    /** Bumped to reload a YouTube tile. */
    var epoch by mutableStateOf<Map<Int, Int>>(emptyMap()); private set
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("wall", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var slots by mutableStateOf<List<LiveChannel>>(emptyList()); private set
    var heard by mutableIntStateOf(0); private set
    var muted by mutableStateOf(false); private set
    var full by mutableStateOf<Int?>(null); private set
    var failed by mutableStateOf<Set<Int>>(emptySet()); private set
    var running by mutableStateOf(false); private set
    private var volumes: Map<String, Float> = prefs.getString("volumes", null)?.let { runCatching { Json.decodeFromString<Map<String, Float>>(it) }.getOrNull() } ?: emptyMap()
    var volume by mutableStateOf(1f); private set
    private val retries = mutableMapOf<Int, Int>()
    /** Tiles whose feed has played at least once since it was opened; a later drop is retried, not called off the air. */
    private val played = mutableSetOf<Int>()
    /** Channels found off the air during this session. The wall fills their tiles with the next channel instead. */
    var dark by mutableStateOf<Set<String>>(emptySet()); private set
    /** The viewer's order, used to pick the next channel when a tile goes dark. */
    private var pool: List<LiveChannel> = emptyList()
    private val timers = mutableMapOf<Int, kotlinx.coroutines.Job>()
    private val players = mutableMapOf<Int, ExoPlayer>()

    @OptIn(UnstableApi::class)
    fun player(i: Int): ExoPlayer = players.getOrPut(i) {
        ExoPlayer.Builder(app)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 15_000, 1_500, 2_500).build())
            .build().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), i == 0)
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) { if (i in played) recover(i) else offAir(i) }
                    override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { retries[i] = 0; played += i; timers.remove(i)?.cancel() } }
                })
            }
    }

    fun start(size: Int, first: LiveChannel?, all: List<LiveChannel>) {
        if (all.isEmpty()) return
        running = true; muted = false; full = null; heard = 0; dark = emptySet()
        // The caller passes the viewer's order: pinned channels first, then favorites (LiveLineup.wallOrder).
        val order = if (first != null) listOf(first) + all.filter { it.id != first.id } else all
        resize(size, order, keep = false)
    }

    fun resize(n: Int, all: List<LiveChannel>, keep: Boolean = true) {
        val size = minOf(n, max, most)
        full = null
        pool = all
        prefs.edit().putInt("size", size).apply()
        val next = (if (keep) slots.take(size) else emptyList()).toMutableList()
        for (c in all) if (next.size < size && next.none { it.id == c.id } && c.id !in dark) next += c
        for (c in all) if (next.size < size && next.none { it.id == c.id }) next += c
        val old = slots
        slots = next
        for (i in 0 until most) {
            if (i < next.size) { if (!keep || old.getOrNull(i)?.id != next[i].id) open(i) else quality(i) } else stop(i)
        }
        heard = heard.coerceIn(0, maxOf(0, next.size - 1))
        apply()
    }

    fun put(c: LiveChannel, i: Int) {
        if (i !in slots.indices) return
        val list = slots.toMutableList()
        val j = list.indexOfFirst { it.id == c.id }
        if (j >= 0) { list[j] = list[i]; list[i] = c; slots = list; open(j) } else { list[i] = c; slots = list }
        open(i); apply()
        prefs.edit().putString("order", slots.joinToString("\n") { it.id }).apply()
    }

    fun hear(i: Int) { heard = i; muted = false; apply() }
    fun toggleMute() { muted = !muted; apply() }
    fun setLevel(v: Float) {
        val c = slots.getOrNull(heard) ?: return
        volumes = volumes + (c.id to v.coerceIn(0f, 1f)); muted = false; apply()
        prefs.edit().putString("volumes", Json.encodeToString(volumes)).apply()
    }
    fun nudge(d: Float) = setLevel(((volume + d) * 10).let { Math.round(it) / 10f })
    fun expand(i: Int?) { full = i; if (i != null) hear(i); slots.indices.forEach(::quality) }
    fun retry(i: Int) { retries[i] = 0; slots.getOrNull(i)?.let { dark = dark - it.id }; open(i); apply() }
    fun stopAll() {
        running = false
        webs.clear()
        timers.values.forEach { it.cancel() }; timers.clear()
        (0 until most).forEach(::stop)
        slots = emptyList()
    }
    fun suspend() { players.values.forEach { it.pause() }; webs.values.forEach { it.evaluateJavascript("window.p&&p.pauseVideo&&p.pauseVideo()", null) } }
    fun wake() {
        if (!running) return
        slots.indices.forEach { if (slots[it].isYouTube) webs[it]?.evaluateJavascript("window.p&&p.playVideo&&p.playVideo()", null) else open(it) }
        apply()
    }

    fun attach(i: Int, w: WebView) { webs[i] = w; apply() }
    fun detach(i: Int, w: WebView) { if (webs[i] === w) webs.remove(i) }
    /** A YouTube tile reported an error, usually because the channel is not live right now. */
    fun fail(i: Int) = offAir(i)
    /**
     * The tile's channel is off the air. It shows "Not live right now"; on a wall of two or more, the tile then hands
     * its place to the next channel that is not already showing and has not been found off the air. A single preview
     * keeps its card.
     */
    fun offAir(i: Int) {
        val c = slots.getOrNull(i) ?: return
        timers.remove(i)?.cancel()
        players[i]?.pause()
        dark = dark + c.id
        failed = failed + i
        if (slots.size < 2) return
        scope.launch {
            delay(1200)
            if (!running || slots.getOrNull(i)?.id != c.id) return@launch
            val next = pool.firstOrNull { a -> slots.none { it.id == a.id } && a.id !in dark } ?: return@launch
            put(next, i)
        }
    }
    /** Replaces a dead tile with the next channel in the viewer's order that is not on the wall. */
    fun next(i: Int, all: List<LiveChannel>) {
        val c = all.firstOrNull { a -> slots.none { it.id == a.id } && a.id !in dark } ?: all.firstOrNull { a -> slots.none { it.id == a.id } } ?: return
        put(c, i)
    }
    fun release() { players.values.forEach { it.release() }; players.clear() }

    @OptIn(UnstableApi::class)
    private fun open(i: Int) {
        failed = failed - i
        played -= i
        timers.remove(i)?.cancel()
        if (slots[i].isYouTube) {
            players[i]?.run { stop(); clearMediaItems() }
            epoch = epoch + (i to ((epoch[i] ?: 0) + 1))
            return
        }
        val c = slots[i]
        val p = player(i)
        val item = MediaItem.Builder().setUri(c.stream).setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build()).build()
        // Some web streams only answer with the Referer or User-Agent their list names.
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
            .setUserAgent(c.headers?.get("User-Agent") ?: Net.BROWSER_UA)
            .setDefaultRequestProperties(c.headers.orEmpty().filterKeys { it != "User-Agent" })
        p.setMediaSource(DefaultMediaSourceFactory(http).createMediaSource(item))
        quality(i)
        p.prepare(); p.play()
        // A stream that never starts counts as off the air.
        timers[i] = scope.launch { delay(15_000); if (running && slots.getOrNull(i)?.id == c.id && p.playbackState != Player.STATE_READY && i !in played) offAir(i) }
    }

    /** Reopens a dropped feed a few times before asking the viewer. */
    private fun recover(i: Int) {
        if (!running || i !in slots.indices) return
        val n = (retries[i] ?: 0) + 1
        retries[i] = n
        if (n > 3) { failed = failed + i; return }
        scope.launch { delay(n * 2000L); if (running && i in slots.indices && retries[i] == n) { open(i); apply() } }
    }

    private fun stop(i: Int) { failed = failed - i; played -= i; timers.remove(i)?.cancel(); players[i]?.run { stop(); clearMediaItems() } }

    private fun quality(i: Int) {
        if (slots.getOrNull(i)?.isYouTube == true) return // YouTube picks the size from the tile
        val p = players[i] ?: return
        val big = full == i || slots.size == 1
        val small = slots.size > 2
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().apply {
            if (big) clearVideoSizeConstraints().setMaxVideoBitrate(Int.MAX_VALUE)
            else if (small) setMaxVideoSize(960, 540).setMaxVideoBitrate(1_200_000)
            else setMaxVideoSize(1280, 720).setMaxVideoBitrate(3_000_000)
        }.build()
    }

    private fun apply() {
        volume = slots.getOrNull(heard)?.let { volumes[it.id] } ?: 1f
        for ((i, p) in players) {
            p.volume = if (muted || i != heard || i !in slots.indices) 0f else volumes[slots[i].id] ?: 1f
        }
        for ((i, w) in webs) {
            val v = if (muted || i != heard || i !in slots.indices) 0 else ((volumes[slots[i].id] ?: 1f) * 100).toInt()
            w.evaluateJavascript("window.piazVol&&piazVol($v)", null)
        }
    }
}

/** One live feed's picture. */
@OptIn(UnstableApi::class)
@Composable
fun LiveSurface(player: Player, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(true)
                isFocusable = false
                this.player = player
            }
        },
        update = { if (it.player !== player) it.player = player },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}
