package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import java.time.LocalDate
import java.time.LocalTime

private data class Counts(
    val movies: Int?, val moviesMissing: Int?, val series: Int?, val epMissing: Int?,
    val indexers: Int?, val indexersFailing: Int?,
)

private data class HomeLib(val counts: Counts, val disk: DiskInfo?, val upcoming: List<CalendarItem>)

/**
 * Library summary for Home. [fresh] = false reads only the local cache (instant, no network);
 * true asks the servers, but reuses anything fetched in the last minute.
 */
private suspend fun loadHome(svc: Services, fresh: Boolean): HomeLib? = coroutineScope {
    // a server that doesn't answer keeps showing its last known data
    suspend fun <T : Any> KeyedApi.Cached<T>.read(): T? =
        (if (fresh) runCatching { fresh(60_000) }.getOrNull() else null) ?: runCatching { stale() }.getOrNull()
    val start = LocalDate.now().toString(); val end = LocalDate.now().plusDays(8).toString()
    val m = async { svc.radarr?.movies?.read()?.size }
    val mm = async { svc.radarr?.missing?.read() }
    val s = async { svc.sonarr?.series?.read()?.size }
    val sm = async { svc.sonarr?.missing?.read() }
    val p = async { if (fresh) runCatching { svc.prowlarr?.health() }.getOrNull() else null }
    val d = async { (svc.radarr?.disks?.read() ?: svc.sonarr?.disks?.read())?.maxByOrNull { it.total } }
    val ua = async { svc.sonarr?.calendar(start, end)?.read().orEmpty() }
    val ub = async { svc.radarr?.calendar(start, end)?.read().orEmpty() }
    val ph = p.await()
    val counts = Counts(m.await(), mm.await(), s.await(), sm.await(), ph?.enabled, ph?.failing)
    val up = (ua.await() + ub.await()).sortedBy { it.dateUtc ?: "9" }.take(20)
    val disk = d.await()
    if (!fresh && counts.movies == null && counts.series == null && disk == null && up.isEmpty()) null
    else HomeLib(counts, disk, up)
}

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val svc = vm.services
    val anyConfigured = ServiceType.entries.any { vm.settings.of(it).configured }
    val statuses = rememberLoader(svc, intervalMs = 60_000) { svc.checkAll() }
    val qb = rememberLoader(svc, vm.refreshMs, intervalMs = vm.refreshMs) { svc.qbit?.mainData() }
    val speedHistory = remember(svc) { mutableStateListOf<Long>() }
    LaunchedEffect(qb.data) {
        qb.data?.let { speedHistory.add(it.dl); if (speedHistory.size > 40) speedHistory.removeAt(0) }
    }
    // one load when Home is shown: cached data first, then the servers
    val lib = rememberLoader(svc, cached = { loadHome(svc, fresh = false) }) { loadHome(svc, fresh = true) }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(qb.data) {
        qb.data?.let { d ->
            com.arrcontrol.app.DownloadMonitor.ensure(ctx, vm.settings, d.torrents.count { it.downloading && !it.paused })
            com.arrcontrol.app.Widgets.push(ctx, d, null)
        }
    }
    LaunchedEffect(lib.data) { lib.data?.let { com.arrcontrol.app.Widgets.push(ctx, null, it.upcoming) } }

    val st = statuses.data.orEmpty()
    val configured = st.count { it.configured }
    val online = st.count { it.ok }
    val hour = LocalTime.now().hour
    val greeting = when (hour) { in 5..12 -> "Good morning"; in 13..17 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, style = T.small.copy(fontSize = 13.sp))
                    Text("Couchtarr", style = T.h1)
                }
                if (configured > 0) {
                    val ok = online == configured
                    Row(
                        Modifier.clip(CircleShape).background(if (ok) C.OkBg else C.WarnBg).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Dot(if (ok) C.Ok else C.Warn)
                        Text("$online/$configured online", color = if (ok) C.Ok else C.Warn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconBtn(Icons.Rounded.Settings, "Settings", { nav.navigate(Routes.SETTINGS) })
            }
        }

        if (!anyConfigured) {
            item {
                Panel(Modifier.fillMaxWidth(), gap = 12.dp) {
                    Text("Welcome!", style = T.h2)
                    Text("Connect your Radarr, Sonarr, Prowlarr, qBittorrent and Seerr servers to get started. You can also detect them automatically on your network.", style = T.small.copy(fontSize = 13.sp))
                    PrimaryButton("Set up servers", { nav.navigate(Routes.SETTINGS) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Settings)
                }
            }
        }

        val q = qb.data
        if (q != null) {
            item {
                Panel(Modifier.fillMaxWidth(), onClick = { nav.openTab(Routes.DOWNLOADS) }, radius = 24.dp, padding = PaddingValues(18.dp), gap = 14.dp) {
                    val active = q.torrents.filter { it.downloading && !it.paused }
                    Row(Modifier.fillMaxWidth()) {
                        Text("QBITTORRENT · LIVE", style = T.label, modifier = Modifier.weight(1f))
                        Text("${active.size} active", style = T.small)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column {
                            Text("Download", style = T.small)
                            SpeedText(q.dl, 34, C.Accent)
                        }
                        Column {
                            Text("Upload", style = T.small)
                            SpeedText(q.up, 22, C.Text)
                        }
                        Spacer(Modifier.weight(1f))
                        Sparkline(speedHistory, Modifier.width(100.dp).height(40.dp))
                    }
                    active.take(3).forEach { t ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text(t.name, style = T.body.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("  ${(t.progress * 100).toInt()}%", style = T.small.copy(fontSize = 13.sp))
                            }
                            Bar(t.progress, C.Accent)
                        }
                    }
                }
            }
        } else if (qb.error != null && vm.settings.of(ServiceType.QBIT).configured) {
            item { ErrorBox(qb.error!!) { qb.refresh() } }
        }

        if (configured > 0) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Services", style = T.h2)
                val c = lib.data?.counts
                val d = lib.data?.disk
                val tiles: List<@Composable (Modifier) -> Unit> =
                    st.filter { it.configured }.map { s ->
                        @Composable { m: Modifier -> ServiceTile(s, detail(s.type, c, q), m) { routeFor(s.type).let { r -> if (r == Routes.INDEXERS) nav.navigate(r) else nav.openTab(r) } } }
                    } + listOfNotNull(d?.let { info -> @Composable { m: Modifier -> DiskTile(info, m) } })
                tiles.chunked(2).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        val up = lib.data?.upcoming.orEmpty()
        if (up.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Coming up", style = T.h2)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(up) { u ->
                        Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Poster(u.poster, u.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f), titleSize = 12)
                            Column {
                                Text(u.sub, style = T.bodyStrong.copy(fontSize = 12.sp), maxLines = 1)
                                Text(u.title, style = T.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fmt.day(u.dateUtc), style = T.tiny.copy(color = C.Dim))
                            }
                        }
                    }
                }
            }
        }

    }
}

private fun routeFor(t: ServiceType) = when (t) {
    ServiceType.RADARR -> Routes.MOVIES
    ServiceType.SONARR -> Routes.SERIES
    ServiceType.PROWLARR -> Routes.INDEXERS
    ServiceType.QBIT -> Routes.DOWNLOADS
    ServiceType.SEERR -> Routes.DISCOVER
}

private fun detail(t: ServiceType, c: Counts?, q: QbitData?): String = when (t) {
    ServiceType.RADARR -> c?.movies?.let { "$it movies · ${c.moviesMissing ?: 0} missing" } ?: "—"
    ServiceType.SONARR -> c?.series?.let { "$it series · ${c.epMissing ?: 0} ep. missing" } ?: "—"
    ServiceType.PROWLARR -> c?.indexers?.let { "$it indexer${if (it == 1) "" else "s"}" + if ((c.indexersFailing ?: 0) > 0) " · ${c.indexersFailing} failing" else " · all ok" } ?: "—"
    ServiceType.QBIT -> q?.let { d -> "${d.torrents.count { it.downloading && !it.paused }} active · ${d.torrents.count { it.seeding }} seeding" } ?: "—"
    ServiceType.SEERR -> "Discover and request"
}

@Composable
private fun ServiceTile(s: ServiceStatus, detail: String, modifier: Modifier, onClick: () -> Unit) {
    Panel(modifier, onClick = onClick, padding = PaddingValues(14.dp), gap = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ServiceBadge(s.type)
            Spacer(Modifier.weight(1f))
            val col = if (s.ok) C.Ok else C.Err
            Dot(col, 7.dp); Spacer(Modifier.width(5.dp))
            Text(if (s.ok) "Online" else "Offline", color = col, fontSize = 11.sp)
        }
        Column {
            Text(s.type.label, style = T.bodyStrong.copy(fontSize = 15.sp))
            Text(if (s.ok) detail else (s.error ?: "Error"), style = T.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth()) {
            Text(s.version ?: "—", style = T.tiny.copy(color = C.Dim), modifier = Modifier.weight(1f))
            Text(s.pingMs?.let { "$it ms" } ?: "", style = T.tiny.copy(color = C.Dim))
        }
    }
}

@Composable
private fun DiskTile(d: DiskInfo, modifier: Modifier) {
    Panel(modifier, padding = PaddingValues(14.dp), gap = 8.dp) {
        Text("Disk space", style = T.small)
        val used = d.total - d.free
        Text(
            buildAnnotatedString {
                append(Fmt.bytes(used).substringBefore(' '))
                withStyle(SpanStyle(fontSize = 13.sp, color = C.Muted, fontWeight = FontWeight.Medium)) { append(" / ${Fmt.bytes(d.total)}") }
            },
            style = T.num.copy(fontSize = 22.sp),
        )
        val frac = if (d.total > 0) used.toFloat() / d.total else 0f
        Bar(frac, if (frac > 0.9f) C.Err else if (frac > 0.75f) C.Warn else C.Ok)
        Text("${d.path} · ${Fmt.bytes(d.free)} free", style = T.tiny.copy(color = C.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SpeedText(bytes: Long, size: Int, color: Color) {
    val (n, u) = Fmt.speedParts(bytes)
    Text(
        buildAnnotatedString {
            append(n)
            withStyle(SpanStyle(fontSize = (size * 0.45f).sp, color = C.Muted, fontWeight = FontWeight.Medium)) { append(" $u") }
        },
        fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = size.sp, color = color, letterSpacing = (-0.5).sp,
    )
}

@Composable
private fun Sparkline(values: List<Long>, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * stepX, size.height - (v / max) * (size.height - 4f) - 2f)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, C.Accent, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
    }
}
