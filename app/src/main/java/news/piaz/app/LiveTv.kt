package news.piaz.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import news.piaz.shared.Kicker
import news.piaz.shared.LiveChannel
import news.piaz.shared.LiveLogo
import news.piaz.shared.LocalPalette
import news.piaz.shared.Piaz
import news.piaz.shared.stage
import kotlin.math.roundToInt

/**
 * Live TV: the multi-channel wall, favorites (★ float to the top), pins (📌 fill the first tiles),
 * drag to reorder, and the channel groups from app-config.json, with Mainstream (compare) clearly labeled.
 */
@Composable
fun LiveTvScreen() {
    val lineup = Piaz.lineup
    val wall = LocalWall.current
    val nav = LocalNav.current
    val p = LocalPalette.current
    var editing by remember { mutableStateOf(false) }
    fun open(n: Int, first: LiveChannel? = null, order: List<LiveChannel> = lineup.wallOrder) {
        Piaz.audio.pause(); wall.start(n, first, order); nav.wall = true
    }
    fun compare() {
        val order = lineup.wallOrder
        val ind = order.firstOrNull { !it.mainstream } ?: return
        val main = order.firstOrNull { it.mainstream } ?: return
        open(2, ind, listOf(main) + order)
    }
    Column(Modifier.fillMaxSize().stage(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar("Live TV")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.col(1180).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Kicker("Live now", p.alertInk)
                Muted("Watch several channels at once. The one you tap is the one you hear.", size = 14)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    wall.allowed.filter { it > 1 }.forEach { n ->
                        OutlinedButton({ open(n) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                            Icon(Icons.Filled.GridView, null, Modifier.size(16.dp)); HGap(4); Text("$n")
                        }
                    }
                    OutlinedButton({ compare() }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                        Icon(Icons.Filled.CompareArrows, null, Modifier.size(16.dp)); HGap(4); Text("Compare")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Headline("My channels", 24, Modifier.weight(1f))
                    TextButton({ nav.adding = AddMode.Live }) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); HGap(4); Text("Add", fontWeight = FontWeight.SemiBold) }
                    if (lineup.favorites.size > 1) TextButton({ editing = !editing }) { Text(if (editing) "Done" else "Reorder", fontWeight = FontWeight.SemiBold) }
                }
                val favs = lineup.favoriteChannels
                if (favs.isEmpty()) Muted("Tap ☆ on a channel to keep it here. Pinned channels 📌 always fill the first tiles.", size = 13)
                else if (editing) Reorder(favs) else favs.forEach { ChannelRow(it, { c -> open(1, c) }) }
            }
            val custom = lineup.custom.filter { it.id !in lineup.hidden && !lineup.isFavorite(it) }
            if (custom.isNotEmpty()) Group("Added by you", null, custom) { open(1, it) }
            lineup.groups.forEach { g ->
                val list = lineup.group(g.id).filter { !lineup.isFavorite(it) }
                if (list.isNotEmpty()) Group(g.name, g.about, list) { open(1, it) }
            }
            Column(Modifier.col(1180).padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ nav.adding = AddMode.Live }, Modifier.fillMaxWidth().height(48.dp)) {
                    Icon(Icons.Filled.Search, null, Modifier.size(18.dp)); HGap(8); Text("Find more TV channels", fontWeight = FontWeight.SemiBold)
                }
                Muted(if (news.piaz.shared.BuildConfig.FDROID) "Most channels play their official live stream in YouTube's player; channels not on YouTube play their web stream. A channel shows its stream only while it is broadcasting."
                    else "Channels play their official live stream in YouTube's player. A channel shows its stream only while it is broadcasting.", size = 12)
            }
            Gap(40)
        }
    }
}

@Composable
private fun Group(name: String, about: String?, list: List<LiveChannel>, open: (LiveChannel) -> Unit) {
    Column(Modifier.col(1180).padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Headline(name, 22)
        if (about != null) Muted(about, size = 13)
        Gap(6)
        list.forEach { ChannelRow(it, open) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRow(c: LiveChannel, open: (LiveChannel) -> Unit) {
    val lineup = Piaz.lineup
    val p = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClickLabel = "Watch ${c.name}", onLongClick = { menu = true }) { open(c) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LiveLogo(c, 46.dp)
            Column(Modifier.weight(1f)) {
                Text(c.name, color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(c.about, size = 12, maxLines = 1)
            }
            val pinned = lineup.isPinned(c)
            IconButton({ lineup.togglePin(c) }) {
                Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (pinned) "Unpin ${c.name}" else "Pin ${c.name} to the first tile", tint = if (pinned) p.accentInk else p.muted)
            }
            val fav = lineup.isFavorite(c)
            IconButton({ lineup.toggleFavorite(c) }) {
                Icon(if (fav) Icons.Filled.Star else Icons.Outlined.StarOutline, if (fav) "Remove ${c.name} from favorites" else "Add ${c.name} to favorites", tint = if (fav) news.piaz.shared.Brand.turquoise else p.muted)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            if (c.custom) DropdownMenuItem({ Text("Remove") }, { lineup.remove(c); menu = false })
            else DropdownMenuItem({ Text("Hide") }, { lineup.toggle(c); menu = false })
        }
    }
}

/** Favorites with drag handles. Drag a row by its handle to move it. */
@Composable
private fun Reorder(list: List<LiveChannel>) {
    val lineup = Piaz.lineup
    val p = LocalPalette.current
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    Column {
        list.forEachIndexed { i, c ->
            val me = dragging == c.id
            Row(
                Modifier.fillMaxWidth().height(64.dp).zIndex(if (me) 1f else 0f)
                    .offset { IntOffset(0, if (me) offset.roundToInt() else 0) }
                    .clip(RoundedCornerShape(12.dp)).background(if (me) p.card else androidx.compose.ui.graphics.Color.Transparent),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LiveLogo(c, 46.dp)
                Text(c.name, Modifier.weight(1f), color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Icon(Icons.Filled.DragHandle, "Move ${c.name}", tint = p.muted, modifier = Modifier.size(48.dp).padding(12.dp).pointerInput(c.id) {
                    detectDragGestures(
                        onDragStart = { dragging = c.id; offset = 0f },
                        onDragEnd = {
                            val from = lineup.favorites.indexOf(c.id)
                            val steps = (offset / rowPx).roundToInt()
                            if (from >= 0 && steps != 0) lineup.move(c.id, from + steps)
                            dragging = null; offset = 0f
                        },
                        onDragCancel = { dragging = null; offset = 0f },
                    ) { change, d -> change.consume(); offset = (offset + d.y).coerceIn(-i * rowPx, (list.size - 1 - i) * rowPx) }
                })
            }
        }
    }
}
