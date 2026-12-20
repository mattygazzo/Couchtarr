package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.*
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.T

private fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (to !in indices || from !in indices) this else toMutableList().apply { add(to, removeAt(from)) }

/** Sections of Discover (order, visibility) and the streaming platforms it shows. */
@Composable
fun DiscoverSettingsScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.seerr ?: return NotConfiguredScreen("Discover", ServiceType.SEERR, nav)
    val toast = LocalToast.current
    var reload by remember { mutableIntStateOf(0) }
    val services = rememberLoader(api.cacheKey, reload) { api.streamingServices() }
    val sliders = rememberLoader(api.cacheKey, reload) { api.sliders() }
    val region = rememberLoader(api.cacheKey, reload) { api.region() }
    val s = vm.settings

    val rows = sliders.data?.let { arrangeRows(rowDefs(it), s.discoverRows) }
    fun saveRows(list: List<Pair<RowDef, Boolean>>) =
        vm.update { it.copy(discoverRows = list.map { (r, on) -> DiscoverRowPref(r.id, on) }) }

    val selected = selectedPlatforms(s, services.data)
    fun savePlatforms(ids: List<Int>) = vm.update { it.copy(discoverPlatforms = ids) }
    val logos = services.data.orEmpty().mapNotNull { p -> p.logo?.let { p.id to it } }.toMap()
    val others = services.data?.let { all -> pickableServices(all).filter { p -> selected.none { it.id == p.id } } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader("Customize Discover", region.data?.let { "Seerr · region $it" } ?: "Seerr", { nav.popBackStack() }, C.Purple) {
                    IconBtn(Icons.Rounded.Refresh, "Reload from Seerr", {
                        api.clearDiscoverCache(); reload++; toast("Reloaded from Seerr")
                    })
                }
            }
        }

        // ------------------------------------------------------------ sections
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sections", style = T.h3)
                Text(
                    if (s.discoverRows == null) "Following Seerr › Settings › Discover. Changing anything here gives the app its own layout."
                    else "Your own layout. Sliders added in Seerr later appear at the end.",
                    style = T.small,
                )
            }
        }
        item {
            Panel(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
                when {
                    rows != null -> rows.forEachIndexed { i, (r, on) ->
                        if (i > 0) HorizontalDivider(color = C.Divider)
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(r.label, style = T.body.copy(fontSize = 13.sp, color = if (on) C.Text else C.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            IconBtn(Icons.Rounded.KeyboardArrowUp, "Move up", { saveRows(rows.moved(i, i - 1)) }, size = 34.dp, tint = if (i > 0) C.Text2 else C.Dim)
                            IconBtn(Icons.Rounded.KeyboardArrowDown, "Move down", { saveRows(rows.moved(i, i + 1)) }, size = 34.dp, tint = if (i < rows.lastIndex) C.Text2 else C.Dim)
                            Spacer(Modifier.width(6.dp))
                            ArrSwitch(on) { v -> saveRows(rows.mapIndexed { j, p -> if (j == i) p.first to v else p }) }
                        }
                    }
                    sliders.error != null -> Box(Modifier.padding(12.dp)) { ErrorBox(sliders.error!!) { sliders.refresh() } }
                    else -> LoadingBox()
                }
            }
        }
        item {
            Text("Requests, watchlist and the genre, studio and network grids from Seerr aren't shown in the app.", style = T.tiny)
        }
        if (s.discoverRows != null) item {
            SecondaryButton("Use Seerr's layout again", { vm.update { it.copy(discoverRows = null) } }, Modifier.fillMaxWidth(), height = 44.dp)
        }

        // ------------------------------------------------------------ platforms
        item {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Streaming platforms", style = T.h3)
                Text("Shown as logos in Discover and used for “Just added to streaming”.", style = T.small)
            }
        }
        item {
            Panel(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
                if (selected.isEmpty()) Text("None selected", style = T.small, modifier = Modifier.padding(14.dp))
                selected.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = C.Divider)
                    val ids = selected.map { it.id }
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlatformLogo(p, logos[p.id], 32)
                        Text(p.name, style = T.body.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconBtn(Icons.Rounded.KeyboardArrowUp, "Move up", { savePlatforms(ids.moved(i, i - 1)) }, size = 34.dp, tint = if (i > 0) C.Text2 else C.Dim)
                        IconBtn(Icons.Rounded.KeyboardArrowDown, "Move down", { savePlatforms(ids.moved(i, i + 1)) }, size = 34.dp, tint = if (i < ids.lastIndex) C.Text2 else C.Dim)
                        ArrSwitch(true) { savePlatforms(ids - p.id) }
                    }
                }
            }
        }
        item {
            Text(region.data?.let { "Also available in $it" } ?: "Also available", style = T.bodyStrong, modifier = Modifier.padding(top = 4.dp))
        }
        when {
            others != null -> items(others, key = { it.id }) { p ->
                val pl = platformOf(p.id, p.name)
                Panel(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlatformLogo(pl, p.logo, 32)
                        Text(p.name, style = T.body.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        ArrSwitch(false) { savePlatforms(selected.map { it.id } + p.id) }
                    }
                }
            }
            services.error != null -> item { ErrorBox(services.error!!) { services.refresh() } }
            else -> item { LoadingBox() }
        }
        if (s.discoverPlatforms != null) item {
            SecondaryButton("Back to the default platforms", { vm.update { it.copy(discoverPlatforms = null) } }, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }
}
