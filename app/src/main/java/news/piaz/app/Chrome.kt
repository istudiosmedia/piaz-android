package news.piaz.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import news.piaz.shared.Breaking
import news.piaz.shared.Brand
import news.piaz.shared.BrandMark
import news.piaz.shared.Config
import news.piaz.shared.LocalPalette
import news.piaz.shared.Privacy

/**
 * The top bar on every section: The Piaz logo (opens More), search, the light/dark toggle
 * (hold it for "Match system") and the Support heart.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopBar(title: String, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val p = LocalPalette.current
    val appearance = LocalAppearance.current
    var menu by remember { mutableStateOf(false) }
    Row(modifier.widthIn(max = 1180.dp).fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "More from The Piaz") { nav.push(Route.More) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BrandMark(34.dp); HGap(10)
            Headline(title, 24, maxLines = 1)
        }
        BarIcon(Icons.Filled.Search, "Search") { nav.push(Route.Search) }
        Box {
            val icon = if (p.dark) Icons.Filled.LightMode else Icons.Filled.DarkMode
            Box(Modifier.size(44.dp).clip(CircleShape).combinedClickable(
                onClickLabel = if (p.dark) "Switch to light" else "Switch to dark",
                onLongClickLabel = "Appearance options",
                onLongClick = { menu = true },
            ) { appearance.set(if (p.dark) "light" else "dark") }, contentAlignment = Alignment.Center) {
                Icon(icon, if (p.dark) "Switch to light" else "Switch to dark", tint = p.accentInk)
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Light") }, { appearance.set("light"); menu = false })
                DropdownMenuItem({ Text("Dark") }, { appearance.set("dark"); menu = false })
                DropdownMenuItem({ Text("Match system" + if (appearance.value == "auto") "  ✓" else "") }, { appearance.set("auto"); menu = false })
            }
        }
        BarIcon(Icons.Filled.Favorite, "Support The Piaz", tint = p.alertInk) { nav.support = true }
    }
}

@Composable
private fun BarIcon(icon: ImageVector, label: String, tint: androidx.compose.ui.graphics.Color = LocalPalette.current.accentInk, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint) }

/**
 * Become a member, make a one-time gift, and the shop when one exists (app-config.json support.shop).
 * Links open in the browser. Google Play Billing for readers outside the US waits on Play products (see README).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportSheet() {
    val nav = LocalNav.current
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val s = Config.current.support
    ModalBottomSheet({ nav.support = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.page) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Headline("Support The Piaz", 28)
            Muted("Independent news with no ads and no tracking, paid for by readers. Nothing in the app is locked.", size = 15)
            Gap(4)
            SupportRow(Icons.Filled.Star, "Become a member", "Monthly support for our reporting") { Privacy.openOutside(ctx, s.member); nav.support = false }
            SupportRow(Icons.Filled.CardGiftcard, "Make a one-time gift", "Any amount helps") { Privacy.openOutside(ctx, s.gift); nav.support = false }
            s.shop?.let { shop -> SupportRow(Icons.Filled.ShoppingBag, "Shop", "Shirts, mugs and more") { Privacy.openOutside(ctx, shop); nav.support = false } }
            Muted("Opens piaz.news in your browser.", size = 12)
        }
    }
}

@Composable
private fun SupportRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, tint = p.accentInk)
        Column(Modifier.weight(1f)) {
            Text(title, color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Muted(detail, size = 13)
        }
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = p.muted, modifier = Modifier.size(18.dp))
    }
}

/** The card shown after every 15 stories. */
@Composable
fun SupportCard(modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Brand.navy).clickable { nav.support = true }.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        news.piaz.shared.Kicker("Support & Shop", Brand.turquoise)
        Headline("Keep The Piaz independent", 22, color = Brand.paper)
        Text("Become a member or make a one-time gift.", color = Brand.paper.copy(alpha = 0.8f), fontSize = 14.sp)
    }
}

/** Asked once, from the second visit on: "Get alerts for major breaking news?" */
@Composable
fun AlertsPrompt() {
    var show by remember { mutableStateOf(Breaking.shouldAsk) }
    var choice by remember { mutableStateOf(Breaking.Mode.Breaking) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    if (!show) return
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Get alerts for major breaking news?") },
        text = {
            Column {
                Breaking.Mode.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { choice = m }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(choice == m, { choice = m }); Text(m.title)
                    }
                }
                Muted("At most a few a day. Change it any time in More.", size = 12)
            }
        },
        confirmButton = {
            TextButton({
                Breaking.mode = choice; show = false
                if (choice != Breaking.Mode.Off && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text("Done") }
        },
        dismissButton = { TextButton({ Breaking.mode = Breaking.Mode.Off; show = false }) { Text("Not now") } },
    )
}
