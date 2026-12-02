package news.piaz.app

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import news.piaz.shared.Brand
import news.piaz.shared.Directory
import news.piaz.shared.FoundLogo
import news.piaz.shared.Kicker
import news.piaz.shared.LiveChannel
import news.piaz.shared.LiveLogo
import news.piaz.shared.LiveFeed
import news.piaz.shared.LocalPalette
import news.piaz.shared.Palette
import news.piaz.shared.Piaz
import news.piaz.shared.Profile

/** Up to nine live feeds (the screen decides). Tap one to hear it, double-tap to fill the screen, hold for more. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhoneWall() {
    val wall = LocalWall.current
    val nav = LocalNav.current
    val lineup = Piaz.lineup
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf<Int?>(null) }
    BackHandler { if (picking != null) picking = null else nav.wall = false }
    DisposableEffect(Unit) {
        val w = (ctx as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); wall.stopAll() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { wall.suspend() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { wall.wake() }
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides Palette.Dark) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = false) {}) {
            val wide = maxWidth > maxHeight
            val n = wall.slots.size
            val tablet = minOf(maxWidth, maxHeight) >= 600.dp
            // Phone portrait stacks feeds full width (2×2 is too small to see); 6 and 9 use three columns.
            val cols = when { n <= 1 -> 1; n <= 4 -> if (wide || tablet) 2 else 1; else -> 3 }
            val rows = maxOf(1, (n + cols - 1) / cols)
            val barH = if (wall.full == null) (if (wide) 64.dp else 150.dp) else 0.dp
            val gap = 8.dp
            val w = minOf((maxWidth - gap * (cols + 1)) / cols, (maxHeight - barH - gap * (rows + 1)) / rows * 16f / 9f)
            val h = w * 9f / 16f
            val full = wall.full
            if (full != null && full in wall.slots.indices) Tile(full, wall.slots[full], Modifier.fillMaxSize()) { picking = it }
            else Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (r in 0 until rows) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until cols) {
                            val i = r * cols + c
                            if (i in wall.slots.indices) Tile(i, wall.slots[i], Modifier.size(w, h)) { picking = it } else Spacer(Modifier.size(w, h))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Controls(wide, Modifier.height(barH)) { picking = it }
            }
        }
        picking?.let { slot ->
            ModalBottomSheet({ picking = null }, sheetState = rememberModalBottomSheetState()) {
                Text("Change channel", Modifier.padding(20.dp, 4.dp), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                LazyColumn {
                    items(lineup.live, key = { it.id }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { wall.put(c, slot); picking = null }.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            LiveLogo(c, 40.dp)
                            Column { Text(c.name); Muted(c.about, size = 12) }
                        }
                    }
                    item { Gap(30) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(i: Int, c: LiveChannel, modifier: Modifier, pick: (Int) -> Unit) {
    val wall = LocalWall.current
    val heard = wall.heard == i
    val isFull = wall.full == i
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (isFull) 0.dp else 10.dp)
    Box(
        modifier.clip(shape).background(Brand.night)
            .border(3.dp, if (heard && wall.full == null && wall.slots.size > 1) Brand.turquoise else Color.Transparent, shape)
            .combinedClickable(
                onClickLabel = "Hear this channel",
                onDoubleClick = { wall.expand(if (wall.full == null) i else null) },
                onLongClick = { menu = true },
            ) { if (wall.full != null) wall.expand(null) else wall.hear(i) },
    ) {
        LiveFeed(wall, i, c, Modifier.fillMaxSize())
        if (i in wall.failed) OffAir(c) { pick(i) }
        Row(
            Modifier.align(Alignment.BottomStart).padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LiveLogo(c, 22.dp)
            if (heard) Icon(if (wall.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(14.dp), tint = if (wall.muted) Brand.coral else Brand.turquoise)
            Text(c.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Hear this channel") }, { wall.hear(i); menu = false })
            DropdownMenuItem({ Text("Full screen") }, { wall.expand(i); menu = false })
            DropdownMenuItem({ Text("Change channel") }, { pick(i); menu = false })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(wide: Boolean, modifier: Modifier, pick: (Int) -> Unit) {
    val wall = LocalWall.current
    val nav = LocalNav.current
    val lineup = Piaz.lineup
    val top: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WallButton(Icons.Filled.Close, "Close") { nav.wall = false }
            val sizes = wall.allowed
            SingleChoiceSegmentedButtonRow(Modifier.width((48 * sizes.size).dp)) {
                sizes.forEachIndexed { k, n ->
                    SegmentedButton(wall.slots.size == n, { wall.resize(n, lineup.wallOrder) }, SegmentedButtonDefaults.itemShape(k, sizes.size), icon = {},
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = Brand.turquoise, activeContentColor = Brand.deep, inactiveContainerColor = Color.Transparent, inactiveContentColor = Color.White, activeBorderColor = Color.White.copy(alpha = 0.4f), inactiveBorderColor = Color.White.copy(alpha = 0.4f))) { Text("$n") }
                }
            }
            Spacer(Modifier.weight(1f))
            WallButton(Icons.Filled.Add, "Add a live channel") { nav.adding = AddMode.Live }
            WallButton(Icons.Filled.SwapHoriz, "Change channel") { if (wall.heard in wall.slots.indices) pick(wall.heard) }
        }
    }
    val bottom: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton({ wall.toggleMute() }) { Icon(if (wall.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (wall.muted) "Unmute" else "Mute", tint = if (wall.muted) Brand.coral else Color.White) }
            Slider(wall.volume, { wall.setLevel(it) }, Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Brand.turquoise, activeTrackColor = Brand.turquoise))
        }
    }
    if (wide) Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.weight(1f)) { top() }; Box(Modifier.weight(1f)) { bottom() }
    } else Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) { top(); bottom() }
}

@Composable
private fun WallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White)
    }

/** Shown over a tile whose channel is not broadcasting. On a wall of several, the tile soon moves to the next channel. */
@Composable
fun OffAir(c: LiveChannel, change: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Brand.night), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        LiveLogo(c, 40.dp)
        Text("Not live right now", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        OutlinedButton(change, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 4.dp), modifier = Modifier.height(32.dp)) {
            Text("Change channel", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Find a TV channel by name and add it with one tap. Channels live on YouTube right now come first; any other
 * broadcaster's channel can be added too and plays whenever it goes live. Links and @handles work as well.
 * Tapping a name plays a preview at the top of the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLiveSheet() {
    val nav = LocalNav.current
    val lineup = Piaz.lineup
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Directory.Item>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<LiveChannel?>(null) }
    val previewWall = remember { news.piaz.shared.LiveWall(ctx, listOf(1)) }
    DisposableEffect(Unit) { onDispose { previewWall.stopAll(); previewWall.release() } }
    LaunchedEffect(preview) { preview?.let { Piaz.audio.pause(); previewWall.start(1, it, listOf(it)) } ?: previewWall.stopAll() }
    LaunchedEffect(query) {
        if (query.isNotEmpty()) delay(450) // waits for typing to pause
        searching = true
        results = Directory.addable(query, lineup.builtIn)
        searching = false
    }
    val picks = lineup.builtIn.filter { !lineup.contains(it) }
    ModalBottomSheet({ nav.adding = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.page) {
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Headline("Add TV channels", 26, Modifier.weight(1f))
                        TextButton({ nav.adding = null }) { Text("Done", fontWeight = FontWeight.SemiBold) }
                    }
                    preview?.let { c ->
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
                            LiveFeed(previewWall, 0, c, Modifier.fillMaxSize())
                            if (0 in previewWall.failed) OffAir(c) { preview = null }
                            Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                                Text(c.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClickLabel = "Close preview") { preview = null }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, "Close preview", Modifier.size(18.dp), tint = Color.White)
                            }
                        }
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                        placeholder = { Text("Channel name, @handle or YouTube link") },
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                }
            }
            if (query.isEmpty() && picks.isNotEmpty()) {
                item { Kicker("Suggested", modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp)) }
                items(picks, key = { "s:" + it.id }) { c -> LiveRow(c, c.about, false) { preview = c } }
            }
            item {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Kicker(if (query.isEmpty()) "Live on YouTube now" else "Results", modifier = Modifier.weight(1f))
                    if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
            if (!searching && results.isEmpty()) item {
                Muted(if (query.isEmpty()) "Nothing is live right now. Search by name." else "No channels found. Try another name.", Modifier.padding(20.dp, 10.dp))
            }
            items(results, key = { "r:" + it.channel.id }) { r -> LiveRow(r.channel, r.detail, r.live) { preview = r.channel } }
            item {
                Muted(
                    if (news.piaz.shared.BuildConfig.FDROID) "Most channels play their official live stream from YouTube. Channels not on YouTube play a web stream from public lists of free TV streams, and some may not play in your region."
                    else "Channels play their official live stream from YouTube. A channel shows its stream only while it is broadcasting.",
                    Modifier.padding(20.dp), size = 12,
                )
            }
            item { Gap(40) }
        }
    }
}

@Composable
private fun LiveRow(c: LiveChannel, detail: String, live: Boolean, preview: () -> Unit) {
    val lineup = Piaz.lineup
    val p = LocalPalette.current
    val added = lineup.contains(c)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Play a preview", onClick = preview).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box {
                LiveLogo(c, 44.dp)
                if (live) Box(Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(12.dp).clip(CircleShape).background(p.page).padding(2.dp).clip(CircleShape).background(Color(0xFFE53935)))
            }
            Column(Modifier.weight(1f)) {
                Text(c.name, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotEmpty()) Text(detail, color = if (live) p.alertInk else p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton({ if (added) remove(c) else lineup.add(c) }, Modifier.size(48.dp)) {
            Icon(if (added) Icons.Filled.CheckCircle else Icons.Filled.AddCircle, if (added) "${c.name}, added. Remove" else "Add ${c.name}", Modifier.size(28.dp), tint = if (added) p.muted else p.accentInk)
        }
    }
    HorizontalDivider(Modifier.padding(start = 78.dp), color = p.rule)
}

/** Takes a channel out of My channels: an added one is removed, a built-in one hidden. */
private fun remove(c: LiveChannel) {
    val lineup = Piaz.lineup
    val mine = lineup.live.firstOrNull { it.id == c.id || (c.youtube != null && it.youtube == c.youtube) || it.name.equals(c.name, ignoreCase = true) } ?: return
    if (mine.custom) lineup.remove(mine) else if (mine.id !in lineup.hidden) lineup.toggle(mine)
}

/** Add a source: a YouTube channel by name, or a Rumble, Instagram, X or Facebook profile by link or handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSourceSheet() {
    val nav = LocalNav.current
    val store = Piaz.store
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf<Profile.Platform?>(null) } // null is YouTube
    var query by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf(Directory.suggestedChannels) }
    var searching by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(setOf<String>()) }
    var note by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(kind, query) {
        if (kind != null) return@LaunchedEffect
        delay(if (query.isEmpty()) 0 else 450) // waits for typing to pause
        searching = true
        channels = if (query.isEmpty()) Directory.suggestedChannels else Directory.channels(query)
        searching = false
    }
    fun addProfile() {
        val platform = kind ?: return
        if (checking) return
        val found = Profile.parse(query, platform)
        if (found == null) { note = "That doesn't look like a ${platform.title} ${if (platform == Profile.Platform.Rumble) "channel" else "profile"}. Paste its link or type the @handle."; return }
        if (store.hasProfile(found.id)) { note = "${found.name} is already in Watch."; return }
        checking = true; note = null
        scope.launch {
            val ok = Profile.confirm(found)
            if (ok != null) { store.add(ok); note = "Added ${ok.name}. It appears in Watch."; query = "" }
            else note = "No ${platform.title} channel was found at that address."
            checking = false
        }
    }
    ModalBottomSheet({ nav.adding = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.page) {
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Headline("Add a source", 26, Modifier.weight(1f))
                        TextButton({ nav.adding = null }) { Text("Done", fontWeight = FontWeight.SemiBold) }
                    }
                    val kinds = listOf<Profile.Platform?>(null) + Profile.Platform.entries
                    // Segmented tabs, drawn here so all five names fit on a phone.
                    Row(Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).border(1.dp, p.rule, CircleShape)) {
                        kinds.forEachIndexed { i, k ->
                            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.rule))
                            Box(Modifier.weight(1f).fillMaxHeight().background(if (kind == k) Brand.turquoise.copy(alpha = 0.25f) else Color.Transparent)
                                .clickable(onClickLabel = k?.title ?: "YouTube") { kind = k; query = ""; note = null }, contentAlignment = Alignment.Center) {
                                Text(k?.let { if (it == Profile.Platform.Instagram) "Instagram" else it.title } ?: "YouTube", color = p.ink, fontSize = 12.sp,
                                    fontWeight = if (kind == k) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(if (kind == null) Icons.Filled.Search else Icons.Filled.AlternateEmail, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                        placeholder = { Text(kind?.prompt ?: "Channel name, @handle or link") },
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (kind == null) KeyboardType.Text else KeyboardType.Uri, imeAction = if (kind == null) ImeAction.Search else ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addProfile() }))
                    if (kind != null) Button({ addProfile() }, Modifier.fillMaxWidth(), enabled = query.isNotBlank() && !checking) {
                        if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.page) else Text("Add")
                    }
                    note?.let { Muted(it, size = 13) }
                    kind?.let { Muted("${it.title} has no open feed, so its posts and videos open in an in-app browser when you tap the source in Watch.", size = 12) }
                    if (kind == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Kicker(if (query.isEmpty()) "Suggested" else "Results", modifier = Modifier.weight(1f))
                        if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            }
            val k = kind
            if (k == null) {
                if (!searching && channels.isEmpty()) item { Muted("No channels found. Try another name.", Modifier.padding(20.dp)) }
                items(channels, key = { it.id }) { f ->
                    val added = store.has(f.id)
                    SourceRow(f.name, f.detail, added, f.id in adding, { FoundLogo(f, 44.dp) }) {
                        adding = adding + f.id; scope.launch { store.add(f); adding = adding - f.id }
                    }
                }
            } else {
                val mine = store.profiles.filter { it.platform == k }
                if (mine.isNotEmpty()) {
                    item { Kicker("Added", modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp)) }
                    items(mine, key = { it.id }) { pr ->
                        Row(Modifier.fillMaxWidth().padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ProfileAvatar(pr, 40.dp)
                            Column(Modifier.weight(1f)) { Text(pr.name, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(pr.subtitle, size = 12, maxLines = 1) }
                            TextButton({ store.remove(pr) }) { Text("Remove", color = p.alertInk) }
                        }
                        HorizontalDivider(Modifier.padding(start = 74.dp), color = p.rule)
                    }
                }
            }
            item { Gap(40) }
        }
    }
}

@Composable
private fun SourceRow(name: String, detail: String, added: Boolean, busy: Boolean, logo: @Composable () -> Unit, add: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(enabled = !added && !busy, onClickLabel = "Add $name", onClick = add).padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        logo()
        Column(Modifier.weight(1f)) {
            Text(name, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Muted(detail, size = 12, maxLines = 1)
        }
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(if (added) Icons.Filled.CheckCircle else Icons.Filled.AddCircle, if (added) "$name, added" else "Add $name", Modifier.size(28.dp), tint = if (added) p.muted else p.accentInk)
    }
    HorizontalDivider(Modifier.padding(start = 78.dp), color = p.rule)
}

/** Round avatar with the platform's mark in the corner. Rumble channels show their own picture. */
@Composable
fun ProfileAvatar(pr: Profile, size: androidx.compose.ui.unit.Dp = 64.dp) {
    val p = LocalPalette.current
    Box(Modifier.size(size)) {
        news.piaz.shared.SourceLogo(pr.name, pr.id, pr.logos, size)
        Box(Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(size * 0.38f).clip(CircleShape).background(p.page).padding(2.dp).clip(CircleShape).background(Color(pr.platform.color)), contentAlignment = Alignment.Center) {
            Text(pr.platform.letter, color = Color.White, fontSize = (size.value * 0.17f).sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}

/** Opens a profile in a Custom Tab, the in-app browser; falls back to the browser app. */
fun openProfile(ctx: android.content.Context, pr: Profile) {
    val uri = android.net.Uri.parse(pr.url)
    runCatching {
        androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true)
            .setDefaultColorSchemeParams(androidx.browser.customtabs.CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF0B1E33.toInt()).build())
            .build().launchUrl(ctx, uri)
    }.onFailure { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) } }
}
