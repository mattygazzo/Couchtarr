@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.*
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.Grotesk
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private val SonarrBlue = Color(0xFF35C5F4)

private fun statusLabel(s: String) = when (s) {
    "continuing" -> "Continuing"
    "ended" -> "Ended"
    "upcoming" -> "Upcoming"
    else -> s.replaceFirstChar { it.uppercase() }
}

@Composable
fun SeriesScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.sonarr ?: return NotConfiguredScreen("TV Series", ServiceType.SONARR, nav)
    var force by remember { mutableStateOf(false) }
    val series = rememberLoader(api, cached = { api.series.stale() }) { api.series.fresh(if (force) 0 else 60_000).also { force = false } }
    var term by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    val all = series.data.orEmpty()
    fun matches(s: Series, f: String) = when (f) {
        "missing" -> s.count > s.have
        "airing" -> s.status == "continuing"
        "complete" -> s.count > 0 && s.have >= s.count
        else -> true
    }
    val list = all.filter { term.isBlank() || it.title.contains(term.trim(), true) }.filter { matches(it, filter) }

    PullToRefreshBox(isRefreshing = series.loading && series.data != null, onRefresh = { force = true; series.refresh() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.statusBarsPadding().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ScreenTitle("TV Series", "Sonarr · ${all.size} series", SonarrBlue)
                    SearchField(term, { term = it }, "Search series or add…", onSearch = { if (term.isNotBlank()) nav.navigate(Routes.add("series", term)) })
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("all" to "All", "missing" to "With missing", "airing" to "Continuing", "complete" to "Complete").forEach { (k, l) ->
                            Chip("$l · ${all.count { matches(it, k) }}", filter == k) { filter = k }
                        }
                    }
                    SecondaryButton(if (term.isBlank()) "Add a series" else "Add “${term.trim()}” from TVDB", { nav.navigate(Routes.add("series", term)) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, height = 44.dp)
                    series.error?.let { ErrorBox(it) { series.refresh() } }
                    if (series.data == null && series.loading) LoadingBox()
                }
            }
            items(list, key = { it.id }) { s ->
                val pct = if (s.count > 0) s.have.toFloat() / s.count else 0f
                Panel(Modifier.fillMaxWidth(), onClick = { nav.navigate(Routes.show(s.id)) }, padding = PaddingValues(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.height(96.dp)) {
                        Poster(s.poster, s.title, Modifier.width(64.dp).fillMaxHeight(), radius = 12.dp, titleSize = 10)
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row {
                                Text(s.title, style = T.bodyStrong.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(statusLabel(s.status), color = if (s.status == "ended") C.Muted else SonarrBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(listOf(s.network.ifBlank { null }, "${s.seasons.size} seasons", Fmt.bytes(s.sizeOnDisk)).filterNotNull().joinToString(" · "), style = T.small, maxLines = 1)
                            Spacer(Modifier.weight(1f))
                            Bar(pct, if (s.have >= s.count && s.count > 0) C.Ok else SonarrBlue)
                            Row {
                                Text("${s.have}/${s.count} episodes", style = T.tiny, modifier = Modifier.weight(1f))
                                Text(s.nextAiring?.let { "Next: " + Fmt.day(it) } ?: "", style = T.tiny)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class EpState(val label: String, val fg: Color, val bg: Color, val info: String)

@Composable
fun SeriesDetailScreen(vm: AppViewModel, nav: NavController, id: Int) {
    val api = vm.services.sonarr ?: return NotConfiguredScreen("TV Series", ServiceType.SONARR, nav)
    val series = rememberLoader(api, id) { api.seriesById(id) }
    val eps = rememberLoader(api, id) {
        coroutineScope {
            val e = async { api.episodes(id) }
            val f = async { api.episodeFiles(id).associateBy { it.id } }
            e.await() to f.await()
        }
    }
    val queue = rememberLoader(api, id, intervalMs = vm.refreshMs.coerceAtLeast(5000)) { api.queue().filter { it.seriesId == id } }
    val act = rememberAction()
    var sheetEp by remember { mutableStateOf<Episode?>(null) }

    val s = series.data
    if (s == null) {
        Column(Modifier.statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BackHeader("Series", null, { nav.popBackStack() })
            series.error?.let { ErrorBox(it) { series.refresh() } } ?: LoadingBox()
        }
        return
    }
    var season by rememberSaveable(s.id) { mutableIntStateOf(s.seasons.lastOrNull { it.count > 0 }?.number ?: s.seasons.lastOrNull()?.number ?: 1) }
    val (episodes, files) = eps.data ?: (emptyList<Episode>() to emptyMap())
    val qByEp = queue.data.orEmpty().filter { it.episodeId != null }.associateBy { it.episodeId!! }
    val seasonEps = episodes.filter { it.season == season }.sortedBy { it.number }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Hero(s.fanart ?: s.poster, s.title, 260.dp, { nav.popBackStack() }) {
                Text(listOf(s.network, statusLabel(s.status), if (s.year > 0) s.year.toString() else "").filter { it.isNotBlank() }.joinToString(" · ").uppercase(), style = T.label.copy(color = C.Text2))
                Text(s.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 34.sp, color = C.Text)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Episodes", "${s.have}/${s.count}", Modifier.weight(1f))
                    StatTile("On disk", Fmt.bytes(s.sizeOnDisk), Modifier.weight(1f))
                    StatTile("Seasons", "${s.seasons.size}", Modifier.weight(1f))
                }
                if (s.overview.isNotBlank()) Text(s.overview, style = T.body.copy(color = C.Text2, lineHeight = 21.sp), maxLines = 5, overflow = TextOverflow.Ellipsis)
                TrailerButton(vm, true, s.tmdbId, s.title, s.year)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Search season", { act({ api.searchSeason(s.id, season) }, "Season $season search started", null) }, Modifier.weight(1f), icon = Icons.Rounded.Search)
                    SecondaryButton("Interactive", { nav.navigate(Routes.releasesSeason(s.id, season)) }, Modifier.weight(1f), icon = Icons.AutoMirrored.Rounded.List)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.seasons.forEach { si -> Chip("Season ${si.number} · ${si.have}/${si.count}", si.number == season) { season = si.number } }
                }
                Panel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                    if (eps.data == null) { eps.error?.let { Box(Modifier.padding(12.dp)) { ErrorBox(it) { eps.refresh() } } } ?: LoadingBox() }
                    else if (seasonEps.isEmpty()) Text("No episodes", style = T.small, modifier = Modifier.padding(16.dp))
                    seasonEps.forEach { e ->
                        val q = qByEp[e.id]
                        val f = files[e.fileId]
                        val stt = when {
                            q != null -> EpState("${(q.progress * 100).toInt()}%", C.Info, C.InfoBg, "downloading")
                            e.hasFile -> EpState(f?.quality ?: "OK", C.Ok, C.OkBg, Fmt.bytes(f?.size))
                            Fmt.isFuture(e.airDateUtc) -> EpState("Not aired", C.Muted, C.Surface2, "upcoming")
                            !e.monitored -> EpState("Ignored", C.Dim, C.Surface2, "unmonitored")
                            else -> EpState("Missing", C.Warn, C.WarnBg, "not found")
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable { sheetEp = e }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("${e.number}", fontFamily = Grotesk, fontWeight = FontWeight.Bold, color = C.Dim, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title.ifBlank { "Episode ${e.number}" }, style = T.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${Fmt.date(e.airDateUtc)} · ${stt.info}", style = T.tiny)
                            }
                            Pill(stt.label, stt.fg, stt.bg)
                        }
                        HorizontalDivider(color = C.Divider)
                    }
                }
                var mon by remember(s.monitored) { mutableStateOf(s.monitored) }
                Panel(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Series monitored", style = T.body, modifier = Modifier.weight(1f))
                        ArrSwitch(mon) { v -> mon = v; act({ api.setMonitored(s, v) }, if (v) "Series monitored" else "Monitoring turned off") { series.refresh() } }
                    }
                }
                SecondaryButton("Search all missing episodes", { act({ api.searchSeries(s.id) }, "Series search started", null) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Search)
            }
        }
    }

    val e = sheetEp
    if (e != null) {
        ModalBottomSheet(onDismissRequest = { sheetEp = null }, containerColor = C.Surface) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("S%02dE%02d".format(e.season, e.number), style = T.label)
                Text(e.title.ifBlank { "Episode ${e.number}" }, style = T.h2)
                Text("Airs: ${Fmt.dateTime(e.airDateUtc)}", style = T.small)
                PrimaryButton("Automatic search", { act({ api.searchEpisodes(listOf(e.id)) }, "Episode search started") { sheetEp = null } }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Search)
                SecondaryButton("Interactive search", { sheetEp = null; nav.navigate(Routes.releasesEpisode(e.id)) }, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Rounded.List)
            }
        }
    }
}
