@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.arrcontrol.app.ui.theme.Grotesk
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.launch

/** Runs an action showing a toast with the outcome. */
@Composable
fun rememberAction(): (suspend () -> Unit, String, (() -> Unit)?) -> Unit {
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    return { block, ok, after ->
        scope.launch {
            runCatching { block() }
                .onSuccess { toast(ok); after?.invoke() }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}

@Composable
fun NotConfiguredScreen(title: String, type: ServiceType, nav: NavController) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle(title)
        NotConfigured(type) { nav.navigate(Routes.SETTINGS) }
    }
}

private data class MStatus(val label: String, val color: Color)

private fun movieStatus(m: Movie, q: QueueItem?): MStatus = when {
    q != null -> MStatus("Downloading ${(q.progress * 100).toInt()}%", C.Info)
    m.hasFile -> MStatus("Downloaded", C.Ok)
    !m.monitored -> MStatus("Unmonitored", C.Dim)
    !m.isAvailable -> MStatus("Not released yet", C.Muted)
    else -> MStatus("Missing", C.Warn)
}

// ======================================================================= list
@Composable
fun MoviesScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.radarr ?: return NotConfiguredScreen("Movies", ServiceType.RADARR, nav)
    // last known list right away; reuse a copy fetched in the last minute (e.g. by Home)
    var force by remember { mutableStateOf(false) }
    val movies = rememberLoader(api, cached = { api.movies.stale() }) { api.movies.fresh(if (force) 0 else 60_000).also { force = false } }
    val queue = rememberLoader(api, intervalMs = vm.refreshMs.coerceAtLeast(5000)) { api.queue() }
    var filter by rememberSaveable { mutableStateOf("all") }
    var term by rememberSaveable { mutableStateOf("") }
    val qmap = queue.data.orEmpty().filter { it.movieId != null }.associateBy { it.movieId!! }
    val all = movies.data.orEmpty()
    fun matches(m: Movie, f: String) = when (f) {
        "ok" -> m.hasFile
        "miss" -> !m.hasFile && m.monitored && m.id !in qmap
        "dl" -> m.id in qmap
        else -> true
    }
    val list = all.filter { term.isBlank() || it.title.contains(term.trim(), ignoreCase = true) }.filter { matches(it, filter) }

    PullToRefreshBox(isRefreshing = movies.loading && movies.data != null, onRefresh = { force = true; movies.refresh(); queue.refresh() }) {
        LazyVerticalGrid(
            GridCells.Fixed(3), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.statusBarsPadding().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ScreenTitle("Movies", "Radarr · ${all.size} titles", C.Gold)
                    SearchField(term, { term = it }, "Search the library or add…", onSearch = {
                        if (term.isNotBlank()) nav.navigate(Routes.add("movie", term))
                    })
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("all" to "All", "ok" to "Downloaded", "miss" to "Missing", "dl" to "Downloading").forEach { (k, l) ->
                            Chip("$l · ${all.count { matches(it, k) }}", filter == k) { filter = k }
                        }
                    }
                    if (term.isNotBlank()) SecondaryButton("Add “${term.trim()}” from TMDB", { nav.navigate(Routes.add("movie", term)) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, height = 44.dp)
                    else SecondaryButton("Add a movie", { nav.navigate(Routes.add("movie", "")) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, height = 44.dp)
                    movies.error?.let { ErrorBox(it) { movies.refresh() } }
                    if (movies.data == null && movies.loading) LoadingBox()
                }
            }
            items(list, key = { it.id }) { m ->
                val q = qmap[m.id]
                val st = movieStatus(m, q)
                Column(Modifier.clickable { nav.navigate(Routes.movie(m.id)) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                        Poster(m.poster, m.title, Modifier.fillMaxSize())
                        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(12.dp).clip(CircleShape).background(C.Bg).padding(2.dp).clip(CircleShape).background(st.color))
                    }
                    if (q != null) Bar(q.progress, C.Info, height = 4.dp)
                    Text("${m.year} · ${st.label}", style = T.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ======================================================================= detail
private fun historyLabel(h: HistoryItem): Pair<String, Color> = when (h.event) {
    "grabbed" -> "Release grabbed${h.indexer?.let { " from $it" } ?: ""}" to Color(0xFFFF9A52)
    "downloadFolderImported" -> "Imported to library" to C.Ok
    "downloadFailed" -> "Download failed" to C.Err
    "movieFileDeleted", "episodeFileDeleted" -> "File deleted" to C.Err
    "movieFileRenamed", "episodeFileRenamed" -> "File renamed" to C.Muted
    "downloadIgnored" -> "Download ignored" to C.Muted
    else -> h.event to C.Muted
}

@Composable
fun MovieDetailScreen(vm: AppViewModel, nav: NavController, id: Int) {
    val api = vm.services.radarr ?: return NotConfiguredScreen("Movies", ServiceType.RADARR, nav)
    val movie = rememberLoader(api, id) { api.movie(id) }
    val queue = rememberLoader(api, id, intervalMs = 5000) { api.queue().firstOrNull { it.movieId == id } }
    val history = rememberLoader(api, id) { api.history(id) }
    val profiles = rememberLoader(api) { api.profiles() }
    val act = rememberAction()

    val m = movie.data
    if (m == null) {
        Column(Modifier.statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BackHeader("Movies", null, { nav.popBackStack() })
            movie.error?.let { ErrorBox(it) { movie.refresh() } } ?: LoadingBox()
        }
        return
    }
    val q = queue.data
    val st = movieStatus(m, q)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Hero(m.fanart ?: m.poster, m.title, 320.dp, { nav.popBackStack() }) {
                Text(listOfNotNull(m.genres.take(2).joinToString(", ").ifBlank { null }, m.year.toString(), Fmt.runtime(m.runtime)).joinToString(" · ").uppercase(), style = T.label.copy(color = C.Text2))
                Text(m.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 34.sp, color = C.Text)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("● ${st.label}", st.color, C.Surface)
                    m.rating?.let { Pill("★ ${"%.1f".format(it)}", C.Text, C.Surface) }
                    m.quality?.let { Pill(it, C.Text, C.Surface) }
                    profiles.data?.firstOrNull { it.id == m.qualityProfileId }?.let { Pill("Profile: ${it.name}", C.Text2, C.Surface) }
                }
                if (m.overview.isNotBlank()) Text(m.overview, style = T.body.copy(color = C.Text2, lineHeight = 21.sp))
                TrailerButton(vm, false, m.tmdbId, m.title, m.year, m.raw.s("youTubeTrailerId"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Auto search", { act({ api.autoSearch(m.id) }, "Automatic search started", null) }, Modifier.weight(1f), icon = Icons.Rounded.Search)
                    SecondaryButton("Interactive", { nav.navigate(Routes.releasesMovie(m.id)) }, Modifier.weight(1f), icon = Icons.AutoMirrored.Rounded.List)
                }
                if (q != null) {
                    Panel(Modifier.fillMaxWidth(), gap = 8.dp) {
                        Row { Text("Downloading", style = T.bodyStrong, modifier = Modifier.weight(1f)); Text("${(q.progress * 100).toInt()}%", style = T.bodyStrong.copy(color = C.Info)) }
                        Bar(q.progress, C.Accent)
                        Text("${Fmt.bytes(q.size - q.sizeLeft)} of ${Fmt.bytes(q.size)}${q.timeLeft?.let { " · $it left" } ?: ""}", style = T.small)
                    }
                }
                Panel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                    InfoRow("File", m.fileName ?: "—")
                    InfoRow("Size", Fmt.bytes(m.sizeOnDisk))
                    InfoRow("Path", m.path)
                    InfoRow("Video", listOfNotNull(m.videoCodec, m.dynamicRange).joinToString(" · ").ifBlank { "—" })
                    InfoRow("Audio", m.audio ?: "—")
                    InfoRow("Audio languages", m.audioLangs ?: "—")
                    InfoRow("Subtitles", m.subs?.ifBlank { null } ?: "—")
                    InfoRow("Added", Fmt.date(m.added))
                    var mon by remember(m.monitored) { mutableStateOf(m.monitored) }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Monitored", style = T.small.copy(fontSize = 13.sp), modifier = Modifier.weight(1f))
                        ArrSwitch(mon) { v -> mon = v; act({ api.setMonitored(m, v) }, if (v) "Movie monitored" else "Monitoring turned off") { movie.refresh() } }
                    }
                }
                val h = history.data.orEmpty()
                if (h.isNotEmpty()) {
                    Text("History", style = T.h3)
                    h.take(8).forEach { item ->
                        val (label, color) = historyLabel(item)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.padding(top = 6.dp)) { Dot(color) }
                            Column {
                                Text(label, style = T.body.copy(fontSize = 13.sp))
                                Text(item.source, style = T.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fmt.dateTime(item.date), style = T.tiny.copy(color = C.Dim))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================= interactive search
@Composable
fun ReleasesScreen(vm: AppViewModel, nav: NavController, kind: String, id: Int, season: Int) {
    val svc = vm.services
    val radarr = svc.radarr
    val sonarr = svc.sonarr
    if (kind == "movie" && radarr == null) return NotConfiguredScreen("Search", ServiceType.RADARR, nav)
    if (kind != "movie" && sonarr == null) return NotConfiguredScreen("Search", ServiceType.SONARR, nav)

    val title = rememberLoader(svc, kind, id, season) {
        when (kind) {
            "movie" -> radarr!!.movie(id).let { "${it.title} (${it.year})" }
            "season" -> sonarr!!.seriesById(id).title + " · Season $season"
            else -> sonarr!!.episodeLabel(id)
        }
    }
    val releases = rememberLoader(svc, kind, id, season) {
        when (kind) {
            "movie" -> radarr!!.releases(id)
            "season" -> sonarr!!.releasesSeason(id, season).filter { r -> true }
            else -> sonarr!!.releasesEpisode(id)
        }
    }
    var sort by rememberSaveable { mutableStateOf("best") }
    var hideRejected by rememberSaveable { mutableStateOf(false) }
    val grabbed = remember { mutableStateListOf<String>() }
    val grabbing = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current

    val raw = releases.data.orEmpty()
    val list = raw.filter { !hideRejected || !it.rejected }.let { l ->
        when (sort) {
            "size" -> l.sortedByDescending { it.size }
            "seed" -> l.sortedByDescending { it.seeders ?: -1 }
            "age" -> l.sortedBy { it.ageHours ?: Double.MAX_VALUE }
            else -> l.sortedBy { it.rejected } // keep server ranking, rejected last
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader(title.data ?: "…", "Interactive search", { nav.popBackStack() })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("best" to "Best", "seed" to "Seeders", "size" to "Size", "age" to "Newest").forEach { (k, l) -> Chip(l, sort == k) { sort = k } }
                    Chip("Hide rejected", hideRejected) { hideRejected = !hideRejected }
                }
                if (releases.data != null) Text("${list.size} results · ${raw.count { it.rejected }} rejected by filters", style = T.small)
            }
        }
        if (releases.data == null) item {
            releases.error?.let { ErrorBox(it) { releases.refresh() } } ?: LoadingBox("Searching indexers… this can take up to a minute")
        }
        items(list, key = { it.guid + it.indexerId }) { r ->
            Panel(Modifier.fillMaxWidth().alpha(if (r.rejected) 0.6f else 1f), radius = 18.dp, padding = PaddingValues(14.dp), gap = 10.dp) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val hi = r.quality.contains("2160")
                    Pill(r.quality, if (hi) C.Gold else C.Accent, if (hi) C.WarnBg else C.InfoBg)
                    if (r.languages.isNotBlank()) Pill(r.languages, C.Text2, C.Surface2, bold = false)
                    if (r.score != 0) Pill("Score ${r.score}", if (r.score > 0) C.Ok else C.Err, C.Surface2, bold = false)
                    if (r.protocol == "usenet") Pill("Usenet", C.Purple, C.PurpleBg)
                }
                Text(r.title, style = T.mono)
                if (r.rejected && r.rejections.isNotEmpty()) Text("⚠ " + r.rejections.first(), style = T.tiny.copy(color = C.Warn), maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(r.indexer, style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(Fmt.bytes(r.size), style = T.small)
                            r.seeders?.let { Text("▲ $it", style = T.small.copy(color = C.Ok)) }
                            Text(Fmt.ageHours(r.ageHours), style = T.small)
                        }
                    }
                    when {
                        r.guid in grabbed -> Row(
                            Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(C.OkBg).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Icon(Icons.Rounded.Check, null, tint = C.Ok, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Sent", color = C.Ok, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                        r.guid in grabbing -> Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp) }
                        else -> IconBtn(AppIcons.Download, "Download", {
                            grabbing.add(r.guid)
                            scope.launch {
                                runCatching { if (kind == "movie") radarr!!.grab(r) else sonarr!!.grab(r) }
                                    .onSuccess { grabbed.add(r.guid); toast("Sent to the download client") }
                                    .onFailure { toast(friendlyError(it)) }
                                grabbing.remove(r.guid)
                            }
                        }, bg = C.Accent, tint = C.OnAccent, shapeRadius = 12.dp)
                    }
                }
            }
        }
    }
}

// ======================================================================= add from TMDB/TVDB (or Seerr)
@Composable
fun AddScreen(vm: AppViewModel, nav: NavController, kind: String, initial: String) {
    val isMovie = kind == "movie"
    val radarr = vm.services.radarr
    val sonarr = vm.services.sonarr
    val seerr = vm.services.seerr
    val viaSeerr = vm.settings.addViaSeerr && seerr != null
    if (!viaSeerr && isMovie && radarr == null) return NotConfiguredScreen("Add", ServiceType.RADARR, nav)
    if (!viaSeerr && !isMovie && sonarr == null) return NotConfiguredScreen("Add", ServiceType.SONARR, nav)

    var term by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf(initial) }
    val results = rememberLoader(query, viaSeerr) {
        when {
            query.isBlank() -> emptyList()
            viaSeerr -> seerr!!.search(query, tv = !isMovie)
            isMovie -> radarr!!.lookup(query)
            else -> sonarr!!.lookup(query)
        }
    }
    val profiles = rememberLoader(kind, viaSeerr) {
        if (viaSeerr) emptyList() else if (isMovie) radarr!!.profiles() else sonarr!!.profiles()
    }
    val roots = rememberLoader(kind, viaSeerr) {
        if (viaSeerr) emptyList() else if (isMovie) radarr!!.rootFolders() else sonarr!!.rootFolders()
    }
    var selected by remember { mutableStateOf<LookupResult?>(null) }
    val act = rememberAction()
    val toast = LocalToast.current
    val canOpenLibrary = if (isMovie) radarr != null else sonarr != null

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader(
                    if (isMovie) "Add movie" else "Add series",
                    if (viaSeerr) "Request via Seerr" else if (isMovie) "Radarr · TMDB" else "Sonarr · TVDB",
                    { nav.popBackStack() },
                    if (viaSeerr) C.Purple else if (isMovie) C.Gold else Color(0xFF35C5F4),
                )
                SearchField(term, { term = it }, "Title to search for…", onSearch = { query = term.trim() })
                PrimaryButton("Search", { query = term.trim() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Search, enabled = term.isNotBlank())
            }
        }
        if (query.isNotBlank() && results.loading && results.data.isNullOrEmpty()) item { LoadingBox("Searching…") }
        results.error?.let { item { ErrorBox(it) { results.refresh() } } }
        items(results.data.orEmpty()) { r ->
            Panel(Modifier.fillMaxWidth(), onClick = {
                when {
                    r.inLibrary && r.libraryId != null && canOpenLibrary ->
                        nav.navigate(if (isMovie) Routes.movie(r.libraryId) else Routes.show(r.libraryId))
                    viaSeerr && r.seerrStatus == 2 -> toast("Already requested, awaiting approval on Seerr")
                    viaSeerr && r.seerrStatus == 6 -> toast("Title is blacklisted on Seerr")
                    viaSeerr && r.seerrStatus in 3..5 -> toast("Already requested on Seerr")
                    r.inLibrary -> toast("Already in library")
                    else -> selected = r
                }
            }, padding = PaddingValues(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Poster(r.poster, r.title, Modifier.width(64.dp).height(96.dp), radius = 12.dp, titleSize = 10)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(r.title, style = T.bodyStrong.copy(fontSize = 15.sp))
                        Text(if (r.year > 0) r.year.toString() else "—", style = T.small)
                        Text(r.overview, style = T.tiny, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (viaSeerr) seerrStatusStyle(r.seerrStatus)?.let { (t, fg, bg) -> Pill(t, fg, bg) }
                        else if (r.inLibrary) Pill("Already in library", C.Ok, C.OkBg)
                    }
                }
            }
        }
    }

    val sel = selected
    if (sel != null && viaSeerr) {
        SeerrRequestSheet(seerr!!, !isMovie, sel.tmdbId, sel.title, sel.year, onDismiss = { selected = null }) { selected = null; results.refresh() }
    } else if (sel != null) {
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = C.Surface) {
            var profile by remember { mutableStateOf(profiles.data?.firstOrNull()) }
            var root by remember { mutableStateOf(roots.data?.firstOrNull()) }
            var search by remember { mutableStateOf(true) }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(sel.title + if (sel.year > 0) " (${sel.year})" else "", style = T.h2)
                Text("Quality profile", style = T.small)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.data.orEmpty().forEach { p -> Chip(p.name, profile?.id == p.id) { profile = p } }
                }
                Text("Folder", style = T.small)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    roots.data.orEmpty().forEach { r -> Chip(r.path + (r.free?.let { " · ${Fmt.bytes(it)} free" } ?: ""), root?.path == r.path) { root = r } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isMovie) "Search for the movie now" else "Search for missing episodes now", style = T.body, modifier = Modifier.weight(1f))
                    ArrSwitch(search) { search = it }
                }
                PrimaryButton("Add", {
                    val p = profile; val rf = root
                    if (p != null && rf != null) act({
                        if (isMovie) radarr!!.add(sel, p.id, rf.path, search) else sonarr!!.add(sel, p.id, rf.path, search)
                    }, "${sel.title} added") { selected = null; results.refresh() }
                }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, enabled = profile != null && root != null)
            }
        }
    }
}
