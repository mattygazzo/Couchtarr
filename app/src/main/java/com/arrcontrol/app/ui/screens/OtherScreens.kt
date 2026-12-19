@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.*
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.launch

private val QbBlue = Color(0xFF4E9BFF)

private data class TState(val label: String, val color: Color)

private fun tState(t: Torrent): TState = when {
    t.errored -> TState("Error", C.Err)
    t.paused && t.progress >= 1f -> TState("Completed", C.Ok)
    t.paused -> TState("Paused", C.Warn)
    t.state == "stalledDL" -> TState("Stalled", C.Warn)
    t.state == "metaDL" || t.state == "forcedMetaDL" -> TState("Metadata…", C.Info)
    t.state == "queuedDL" -> TState("Queued", C.Muted)
    t.state.startsWith("checking") -> TState("Checking…", C.Muted)
    t.seeding -> TState("Seeding", C.Ok)
    t.downloading -> TState("Downloading", C.Info)
    else -> TState(t.state, C.Muted)
}

// ======================================================================= qBittorrent
@Composable
fun DownloadsScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.qbit ?: return NotConfiguredScreen("Downloads", ServiceType.QBIT, nav)
    val data = rememberLoader(api, vm.refreshMs, intervalMs = vm.refreshMs) { api.mainData() }
    val version = rememberLoader(api) { api.version() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(data.data) {
        data.data?.let { d -> com.arrcontrol.app.DownloadMonitor.ensure(ctx, vm.settings, d.torrents.count { it.downloading && !it.paused }) }
    }
    var filter by rememberSaveable { mutableStateOf("all") }
    var toDelete by remember { mutableStateOf<Torrent?>(null) }
    val act = rememberAction()
    val d = data.data
    val all = d?.torrents.orEmpty()
    fun matches(t: Torrent, f: String) = when (f) {
        "active" -> t.downloading && !t.paused
        "seed" -> t.seeding
        "paused" -> t.paused
        "done" -> t.progress >= 1f
        else -> true
    }
    val list = all.filter { matches(it, filter) }
    val anyRunning = all.any { !it.paused }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.statusBarsPadding().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScreenTitle("Downloads", "qBittorrent ${version.data ?: ""}", QbBlue) {
                    if (all.isNotEmpty()) SecondaryButton(if (anyRunning) "Pause all" else "Resume all", {
                        act({ if (anyRunning) api.pause("all") else api.resume("all") }, if (anyRunning) "All paused" else "All resumed") { data.refresh() }
                    }, height = 44.dp)
                }
                if (d != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("↓ Download", Fmt.speed(d.dl), Modifier.weight(1f), C.Accent)
                        StatTile("↑ Upload", Fmt.speed(d.up), Modifier.weight(1f))
                        StatTile("Global ratio", d.ratio?.let { "%.2f".format(it) } ?: "—", Modifier.weight(1f))
                    }
                    Panel(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.Speed, null, tint = C.Muted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Alternative speed limits", style = T.body.copy(fontSize = 13.sp))
                                Text("Free space: ${Fmt.bytes(d.freeSpace)}", style = T.tiny)
                            }
                            ArrSwitch(d.altSpeed) { act({ api.toggleAltSpeed() }, if (it) "Alternative limits on" else "Alternative limits off") { data.refresh() } }
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "active" to "Active", "seed" to "Seeding", "paused" to "Paused", "done" to "Completed").forEach { (k, l) ->
                        Chip("$l · ${all.count { matches(it, k) }}", filter == k) { filter = k }
                    }
                }
                if (d == null) data.error?.let { ErrorBox(it) { data.refresh() } } ?: LoadingBox()
                else if (data.error != null) Text("⚠ ${data.error}", style = T.tiny.copy(color = C.Warn))
                if (d != null && list.isEmpty()) Text("No torrents", style = T.small, modifier = Modifier.padding(vertical = 16.dp))
                if (list.isNotEmpty()) Text("Long-press a torrent to delete it", style = T.tiny.copy(color = C.Dim))
            }
        }
        items(list, key = { it.hash }) { t ->
            val s = tState(t)
            val radarr = t.category.contains("radarr", true) || t.category.contains("movie", true) || t.category.contains("film", true)
            val sonarr = t.category.contains("sonarr", true) || t.category.contains("tv", true)
            Panel(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).combinedClickable(onClick = {}, onLongClick = { toDelete = t }),
                radius = 18.dp, padding = PaddingValues(14.dp), gap = 10.dp,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t.name, style = T.bodyStrong.copy(fontSize = 13.sp, lineHeight = 17.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (t.category.isNotBlank()) Pill(t.category, if (radarr) C.Gold else if (sonarr) Color(0xFF35C5F4) else C.Text2, if (radarr) C.WarnBg else if (sonarr) Color(0xFF0F2A33) else C.Surface2)
                            Text(s.label, color = s.color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(Fmt.bytes(t.size), style = T.tiny)
                        }
                    }
                    IconBtn(
                        if (t.paused) Icons.Rounded.PlayArrow else AppIcons.Pause, if (t.paused) "Resume" else "Pause",
                        { act({ if (t.paused) api.resume(t.hash) else api.pause(t.hash) }, if (t.paused) "Resumed" else "Paused") { data.refresh() } },
                        bg = C.Surface2, shapeRadius = 12.dp,
                    )
                }
                Bar(t.progress, when { t.errored -> C.Err; t.progress >= 1f -> C.Ok; t.paused -> C.Warn; else -> C.Accent })
                Row {
                    val speed = if (t.progress >= 1f) "↑ ${Fmt.speed(t.upSpeed)}" else "↓ ${Fmt.speed(t.dlSpeed)}"
                    Text("${"%.1f".format(t.progress * 100)}% · $speed", style = T.tiny, modifier = Modifier.weight(1f))
                    Text(if (t.progress >= 1f) "ratio ${"%.2f".format(t.ratio)}" else "${t.seeds} seed · ${t.leechs} peer", style = T.tiny, modifier = Modifier.weight(1f))
                    Text(if (t.progress >= 1f) "" else Fmt.eta(t.eta), style = T.tiny)
                }
            }
        }
    }

    val del = toDelete
    if (del != null) {
        var files by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = C.Surface,
            title = { Text("Delete torrent?", style = T.h2) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(del.name, style = T.small, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(files, { files = it }, colors = CheckboxDefaults.colors(checkedColor = C.Err))
                        Text("Also delete files from disk", style = T.body)
                    }
                }
            },
            confirmButton = {
                TextButton({ act({ api.delete(del.hash, files) }, "Torrent deleted") { data.refresh() }; toDelete = null }) {
                    Text("Delete", color = C.Err, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancel", color = C.Text) } },
        )
    }
}

// ======================================================================= Prowlarr: free search
/**
 * Searches every indexer by free text. Useful when Radarr/Sonarr search with the
 * original title but the release is published under the localized one.
 */
@Composable
fun IndexerSearchScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.prowlarr ?: return NotConfiguredScreen("Indexer search", ServiceType.PROWLARR, nav)
    var term by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val results = rememberLoader(api, query) { if (query.isBlank()) null else api.search(query) }
    val grabbed = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader("Indexer search", "Prowlarr · all indexers", { nav.popBackStack() }, Color(0xFFFF9A52))
                SearchField(term, { term = it }, "Title, release, …", onSearch = { query = term.trim() })
                Text("Tip: search with the title the release uses (e.g. the Italian one), then send it to qBittorrent.", style = T.tiny.copy(color = C.Dim))
                if (query.isNotBlank() && results.data == null) results.error?.let { ErrorBox(it) { results.refresh() } } ?: LoadingBox("Searching…")
                if (query.isNotBlank() && results.data?.isEmpty() == true) Text("No results for \"$query\".", style = T.small)
            }
        }
        items(results.data.orEmpty(), key = { it.guid + it.indexerId }) { r ->
            Panel(Modifier.fillMaxWidth(), radius = 18.dp, padding = PaddingValues(14.dp), gap = 8.dp) {
                Text(r.title, style = T.mono)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${r.indexer} · ${Fmt.bytes(r.size)} · ${Fmt.ago(r.publishDate)}", style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            r.seeders?.let { Text("▲ $it", style = T.small.copy(color = C.Ok)) }
                            if (r.categories.isNotBlank()) Text(r.categories, style = T.tiny, maxLines = 1)
                        }
                    }
                    if (r.guid in grabbed) Icon(Icons.Rounded.CheckCircle, "Sent", tint = C.Ok, modifier = Modifier.size(28.dp))
                    else IconBtn(AppIcons.Download, "Download", {
                        scope.launch {
                            runCatching { api.grab(r) }.onSuccess { grabbed.add(r.guid); toast("Sent to the download client") }.onFailure { toast(friendlyError(it)) }
                        }
                    }, bg = C.Accent, tint = C.OnAccent, shapeRadius = 12.dp)
                }
            }
        }
    }
}
