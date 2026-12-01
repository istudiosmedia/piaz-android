package news.piaz.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import news.piaz.shared.Brand
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import news.piaz.shared.BrandMark
import news.piaz.shared.Kicker
import news.piaz.shared.LocalPalette
import news.piaz.shared.Piaz
import news.piaz.shared.RemoteImage
import news.piaz.shared.Story
import news.piaz.shared.Topic
import news.piaz.shared.ago
import news.piaz.shared.stage
import news.piaz.shared.todayLine

/**
 * News: a never-ending story feed. The next 20 stories load before the reader reaches the bottom, a pill offers
 * stories published since, and a Support & Shop card follows every 15 stories.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen() {
    val store = Piaz.store
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var chip by rememberSaveable { mutableStateOf<String?>(null) }
    val topic = Topic.chips.firstOrNull { it.name == chip }
    val stories = store.stories
    val list = topic?.let { t -> stories.filter(t::matches) } ?: stories
    val state = rememberLazyListState()
    // Load ahead: when the last few rows come into view, and while a chip has too few stories to fill the screen.
    val nearEnd by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= state.layoutInfo.totalItemsCount - 6 } ?: false } }
    LaunchedEffect(nearEnd, list.size, chip) { if (stories.isNotEmpty() && (nearEnd || list.size < 12)) store.loadMoreStories() }
    LaunchedEffect(Unit) { while (true) { delay(180_000); store.checkForNewStories() } }
    Column(Modifier.fillMaxSize().stage(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar("News")
        Strip {
            item { PiazChip("Top", topic == null) { chip = null; scope.launch { state.scrollToItem(0) } } }
            items(Topic.chips, key = { it.name }) { t -> PiazChip(t.name, topic == t) { chip = t.name; scope.launch { state.scrollToItem(0) } } }
        }
        Gap(6)
        Box(Modifier.fillMaxSize()) {
            PullToRefreshBox(store.loading, { scope.launch { store.refresh() } }, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), state = state, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (stories.isEmpty()) {
                        if (store.storiesFailed) item { Notice("Stories did not load", "Check your connection and try again.") { scope.launch { store.refresh() } } }
                        else items(5) { Skeleton(Modifier.col(), big = it == 0) }
                        return@LazyColumn
                    }
                    if (store.storiesFailed) item { Text("Offline. Showing saved stories.", Modifier.padding(20.dp, 4.dp), color = p.alertInk, fontSize = 13.sp) }
                    list.firstOrNull()?.let { first -> item(key = "hero" + first.id) { Column(Modifier.col().padding(top = 8.dp)) { Hero(first) } } }
                    if (topic == null) store.episodes.firstOrNull()?.let { e -> item(key = "brief") { Gap(24); BriefCard(e, Modifier.col()); Gap(8) } }
                    list.drop(1).forEachIndexed { i, story ->
                        item(key = "s" + story.id) { Column(Modifier.col()) { StoryRow(story) } }
                        if ((i + 2) % 15 == 0) item(key = "support$i") { Gap(16); SupportCard(Modifier.col()); Gap(8) }
                    }
                    item(key = "end") {
                        Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                            if (store.storiesEnd) Muted("You're all caught up.", size = 13)
                            else androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = p.accentInk, strokeWidth = 2.dp)
                        }
                    }
                }
            }
            if (store.newStories.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 10.dp).clip(RoundedCornerShape(50)).background(Brand.turquoise)
                        .clickable(onClickLabel = "Show new stories") { store.showNewStories(); scope.launch { state.animateScrollToItem(0) } }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text("New stories ↑", color = Brand.deep, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
            }
        }
    }
}

/** A grey placeholder card while the first stories load. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, big: Boolean = false) {
    val p = LocalPalette.current
    val shade = p.muted.copy(alpha = 0.14f)
    Column(modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (big) Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)).background(shade))
        Box(Modifier.fillMaxWidth(0.4f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(shade))
        Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(6.dp)).background(shade))
        Box(Modifier.fillMaxWidth(0.8f).height(18.dp).clip(RoundedCornerShape(6.dp)).background(shade))
    }
}

fun Modifier.col(max: Int = 820) = this.widthIn(max = max.dp).fillMaxWidth().padding(horizontal = 20.dp)

@Composable
fun Hero(story: Story) {
    val nav = LocalNav.current
    val p = LocalPalette.current
    Column(Modifier.clickable { nav.push(Route.Page(story.link)) }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RemoteImage(story.image, Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)))
        Kicker("${story.source}  ·  ${story.date.ago()}")
        Headline(story.title, 32)
        Muted(story.summary, size = 16, maxLines = 3)
    }
}

@Composable
private fun ShortsRail() {
    val nav = LocalNav.current
    val shorts = Piaz.store.piaz.filter { it.isShort }
    if (shorts.isEmpty()) return
    Column {
        Gap(30)
        SectionHeader("The Piaz", "Shorts", Modifier.col(), "See all") { nav.tab = Tab.Shorts }
        Gap(14)
        Strip { items(shorts.take(10), key = { it.id }) { ShortCard(it) } }
    }
}

@Composable
private fun Featured() {
    val nav = LocalNav.current
    val v = Piaz.store.piaz.filter { !it.isShort }
    if (v.isEmpty()) return
    Column {
        Gap(30)
        SectionHeader("The Piaz", "Interviews and explainers", Modifier.col(), "Watch") { nav.tab = Tab.Watch }
        Gap(14)
        Strip { items(v.take(8), key = { it.id }) { VideoCard(it, Modifier.width(280.dp), showChannel = false) } }
    }
}
