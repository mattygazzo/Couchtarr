@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.arrcontrol.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.*
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.Grotesk
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

// ======================================================================= platforms & sources
/** A streaming platform: one or more TMDB watch-provider ids, looked up in Seerr's region. */
data class Platform(val id: Int, val name: String, val providers: String, val color: Long)

/** Services TMDB lists more than once (plans with ads, old ids): queried together, offered once. */
private val PROVIDER_GROUPS = mapOf(8 to "8|1796", 119 to "119|9|2100")
private val GROUPED_IDS = setOf(1796, 9, 2100)
private val PROVIDER_COLORS = mapOf(8 to 0xFFE50914, 119 to 0xFF1A98FF, 337 to 0xFF1B3FD6, 350 to 0xFF8E8E93, 39 to 0xFF00B39B, 531 to 0xFF0064FF)
private val KNOWN_NAMES = mapOf(8 to "Netflix", 119 to "Prime Video", 337 to "Disney+", 350 to "Apple TV", 39 to "NOW", 531 to "Paramount+")
val DEFAULT_PLATFORMS = listOf(8, 119, 337, 350, 39, 531)

fun platformOf(id: Int, name: String? = null) =
    Platform(id, KNOWN_NAMES[id] ?: name ?: "#$id", PROVIDER_GROUPS[id] ?: "$id", PROVIDER_COLORS[id] ?: 0xFF5B4B8A)

/** Services that can be picked: everything in the region but the duplicate entries. */
fun pickableServices(all: List<WatchProvider>) = all.filter { it.id !in GROUPED_IDS }

/**
 * Platforms shown in Discover: the user's choice, or the default set. Ids the region doesn't have are
 * dropped once the region's list is known; with the default set and none of it available (another
 * country), the region's first six services.
 */
fun selectedPlatforms(settings: AppSettings, services: List<WatchProvider>?): List<Platform> {
    val byId = services?.associateBy { it.id }
    val ids = settings.discoverPlatforms ?: DEFAULT_PLATFORMS
    val list = ids.filter { byId == null || it in byId }.map { platformOf(it, byId?.get(it)?.name) }
    if (list.isEmpty() && settings.discoverPlatforms == null && services != null)
        return pickableServices(services).take(6).map { platformOf(it.id, it.name) }
    return list
}

/** A list to show: [path] is a Seerr endpoint (`{region}` is filled in by [SeerrApi.discover]) or [RECENT]. */
private data class Source(val title: String, val path: String, val tv: Boolean?)
private const val RECENT = "@recent"

private suspend fun SeerrApi.page(src: Source, page: Int): DiscoverPage =
    if (src.path == RECENT) recentlyAdded(page) else discover(src.path, src.tv, page)

private fun q(v: String) = enc(v).replace("+", "%20")

private fun providerPath(tv: Boolean, providers: String, recent: Boolean): String {
    val base = "/discover/${if (tv) "tv" else "movies"}?watchRegion={region}&watchProviders=${providers.replace("|", "%7C")}"
    if (!recent) return base
    val today = LocalDate.now()
    val from = today.minusDays(if (tv) 90 else 150)
    return if (tv) "$base&firstAirDateGte=$from&firstAirDateLte=$today&sortBy=popularity.desc"
    else "$base&primaryReleaseDateGte=$from&primaryReleaseDateLte=$today&sortBy=popularity.desc"
}

/** Endpoint of one of Seerr's custom sliders (same mapping as Seerr's web Discover page). */
private fun customSource(s: SeerrSlider): Source? {
    val d = s.data ?: return null
    val title = s.title ?: "Custom"
    return when (s.type) {
        13 -> Source(title, "/discover/movies?keywords=${q(d)}", false)
        14 -> Source(title, "/discover/movies?genre=${q(d)}", false)
        15 -> Source(title, "/discover/tv?keywords=${q(d)}", true)
        16 -> Source(title, "/discover/tv?genre=${q(d)}", true)
        17 -> Source(title, "/search?query=${q(d)}", null)
        18 -> Source(title, "/discover/movies/studio/${q(d)}", false)
        19 -> Source(title, "/discover/tv/network/${q(d)}", true)
        20, 21 -> {
            val region = d.substringBefore(',').ifBlank { "{region}" }
            val prov = d.substringAfter(',', "").replace("|", "%7C")
            if (prov.isBlank()) null
            else Source(title, "/discover/${if (s.type == 21) "tv" else "movies"}?watchRegion=$region&watchProviders=$prov", s.type == 21)
        }
        else -> null
    }
}

/**
 * Route key → list. Keys: trending, movies, tv, movies_up, tv_up, recent, s:<Seerr slider id>,
 * p:<provider id>:<tv|movie>[:new], new:<tv|movie>, rec:<tv|movie>:<tmdbId>.
 * Null while what the key needs (Seerr's sliders) isn't known.
 */
private fun sourceFor(key: String, platforms: List<Platform>, sliders: List<SeerrSlider>?): Source? {
    val parts = key.split(":")
    return when (parts[0]) {
        "movies" -> Source("Popular movies", "/discover/movies", false)
        "tv" -> Source("Popular series", "/discover/tv", true)
        "movies_up" -> Source("Coming soon to theaters", "/discover/movies/upcoming", false)
        "tv_up" -> Source("Upcoming series", "/discover/tv/upcoming", true)
        "recent" -> Source("Recently added", RECENT, null)
        "s" -> sliders?.firstOrNull { it.id == parts.getOrNull(1)?.toIntOrNull() }?.let(::customSource)
        "p" -> {
            val id = parts.getOrNull(1)?.toIntOrNull() ?: return null
            val p = platforms.firstOrNull { it.id == id } ?: platformOf(id)
            val tv = parts.getOrNull(2) == "tv"
            val recent = parts.getOrNull(3) == "new"
            Source(if (recent) "New on ${p.name}" else p.name, providerPath(tv, p.providers, recent), tv)
        }
        "new" -> {
            val tv = parts[1] == "tv"
            Source(if (tv) "Series just added to streaming" else "Movies just added to streaming",
                providerPath(tv, platforms.joinToString("|") { it.providers }, true), tv)
        }
        "rec" -> {
            val tv = parts[1] == "tv"
            Source("You might also like", "/${if (tv) "tv" else "movie"}/${parts[2]}/recommendations", tv)
        }
        else -> Source("Trending", "/discover/trending", null)
    }
}

// ======================================================================= sections (rows)
/** A Discover section. For Seerr's lists [id] is also the route key. */
data class RowDef(val id: String, val label: String, val enabledByDefault: Boolean)

const val ROW_FEATURED = "featured"
const val ROW_PLATFORMS = "platforms"
const val ROW_STREAMING = "streaming"

/** Seerr's default layout, used when its settings can't be read. */
private val FALLBACK_SLIDERS = listOf(1, 4, 5, 7, 9, 11).mapIndexed { i, t -> SeerrSlider(-(i + 1), t, true, null, null) }

private fun builtinRow(type: Int): Pair<String, String>? = when (type) {
    1 -> "recent" to "Recently added"
    4 -> "trending" to "Trending"
    5 -> "movies" to "Popular movies"
    7 -> "movies_up" to "Coming soon to theaters"
    9 -> "tv" to "Popular series"
    11 -> "tv_up" to "Upcoming series"
    else -> null  // requests, watchlist and the genre/studio/network grids aren't shown in the app
}

/**
 * All sections in their default order: the featured carousel and the platform logos on top, then
 * Seerr's sliders as configured in Seerr › Settings › Discover, then what's new on streaming.
 */
fun rowDefs(sliders: List<SeerrSlider>): List<RowDef> {
    val seerr = sliders.ifEmpty { FALLBACK_SLIDERS }.mapNotNull { s ->
        builtinRow(s.type)?.let { (id, label) -> RowDef(id, label, s.enabled) }
            ?: customSource(s)?.let { RowDef("s:${s.id}", it.title, s.enabled) }
    }.distinctBy { it.id }
    return listOf(RowDef(ROW_FEATURED, "Featured", true), RowDef(ROW_PLATFORMS, "Streaming platforms", true)) +
        seerr + RowDef(ROW_STREAMING, "Just added to streaming", true)
}

/** Sections in the user's order with their visibility; sections they haven't seen yet go last. */
fun arrangeRows(defs: List<RowDef>, prefs: List<DiscoverRowPref>?): List<Pair<RowDef, Boolean>> {
    if (prefs == null) return defs.map { it to it.enabledByDefault }
    val byId = defs.associateBy { it.id }
    val seen = prefs.map { it.id }.toSet()
    return prefs.mapNotNull { p -> byId[p.id]?.let { it to p.enabled } } +
        defs.filter { it.id !in seen }.map { it to it.enabledByDefault }
}

fun seerrStatusStyle(status: Int?): Triple<String, Color, Color>? = when (status) {
    2 -> Triple("Requested · pending", C.Warn, C.WarnBg)
    3 -> Triple("Requested · processing", C.Info, C.InfoBg)
    4 -> Triple("Partially available", C.Ok, C.OkBg)
    5 -> Triple("Available", C.Ok, C.OkBg)
    6 -> Triple("Blacklisted", C.Err, C.ErrBg)
    else -> null
}

private fun statusIcon(status: Int?): Pair<ImageVector, Color>? = when (status) {
    2 -> AppIcons.Schedule to C.Warn
    3 -> AppIcons.Download to C.Info
    4 -> Icons.Rounded.Check to C.Warn
    5 -> Icons.Rounded.Check to C.Ok
    6 -> AppIcons.Block to C.Err
    else -> null
}

private fun itemKey(i: DiscoverItem) = "${if (i.tv) "tv" else "mv"}/${i.tmdbId}"

private fun NavController.openItem(i: DiscoverItem) = navigate(Routes.discoverItem(i.tv, i.tmdbId))

// ======================================================================= Discover (home)
@Composable
fun DiscoverScreen(vm: AppViewModel, nav: NavController) {
    val api = vm.services.seerr ?: return NotConfiguredScreen("Discover", ServiceType.SEERR, nav)
    var platTv by rememberSaveable { mutableStateOf(true) }
    val services = rememberLoader(api.cacheKey) { api.streamingServices() }
    val sliders = rememberLoader(api.cacheKey) { api.sliders() }
    val platforms = selectedPlatforms(vm.settings, services.data)
    val logos = services.data.orEmpty().mapNotNull { p -> p.logo?.let { p.id to it } }.toMap()
    val rows = sliders.data?.let { sl -> arrangeRows(rowDefs(sl), vm.settings.discoverRows).filter { it.second }.map { it.first } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp).padding(top = 12.dp)) {
                ScreenTitle("Discover", "Seerr · new releases, trends and platforms", C.Purple) {
                    IconBtn(Icons.Rounded.Edit, "Customize Discover", { nav.navigate(Routes.DISCOVER_SETTINGS) })
                    Spacer(Modifier.width(8.dp))
                    IconBtn(Icons.Rounded.Search, "Search", { nav.navigate(Routes.discoverSearch("")) })
                }
            }
        }
        if (rows == null) {
            item { FeaturedRow(api, nav) }
            items(3) { RowSkeleton() }
        } else rows.forEach { r ->
            when (r.id) {
                ROW_FEATURED -> item(key = r.id) { FeaturedRow(api, nav) }
                ROW_PLATFORMS -> if (platforms.isNotEmpty()) item(key = r.id) {
                    PlatformStrip(platforms, logos) { p -> nav.navigate(Routes.discoverList("p:${p.id}:${if (platTv) "tv" else "movie"}")) }
                }
                ROW_STREAMING -> if (platforms.isNotEmpty()) {
                    item(key = "${r.id}-head") {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("On streaming", style = T.h2.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Chip("TV series", platTv) { platTv = true }
                                Chip("Movies", !platTv) { platTv = false }
                            }
                        }
                    }
                    item(key = "${r.id}-$platTv") {
                        val key = "new:${if (platTv) "tv" else "movie"}"
                        sourceFor(key, platforms, sliders.data)?.let { DiscoverRow(api, nav, key, it) }
                    }
                }
                else -> item(key = r.id) { sourceFor(r.id, platforms, sliders.data)?.let { DiscoverRow(api, nav, r.id, it) } }
            }
        }
    }
}

@Composable
private fun FeaturedRow(api: SeerrApi, nav: NavController) {
    val data = rememberLoader(api.cacheKey, "featured") { api.discover("/discover/trending", null) }
    val list = data.data?.items.orEmpty().filter { it.backdrop != null }.take(10)
    if (data.data == null) {
        Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(180.dp).clip(RoundedCornerShape(20.dp)).shimmer())
        return
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { itemKey(it) }) { it ->
            Box(
                Modifier.width(310.dp).height(180.dp).clip(RoundedCornerShape(20.dp)).background(C.Surface)
                    .clickable { nav.openItem(it) },
            ) {
                Poster(it.backdrop, it.title, Modifier.fillMaxSize(), radius = 0.dp)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x0007080B), 0.45f to Color(0x3307080B), 1f to Color(0xEE07080B))))
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(if (it.tv) "SERIES" else "MOVIE", C.Text, Color(0x99000000))
                        it.rating?.let { r -> Pill("★ ${"%.1f".format(r)}", C.Gold, Color(0x99000000)) }
                        seerrStatusStyle(it.status)?.let { (t, fg, bg) -> Pill(t, fg, bg) }
                    }
                    Text(it.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 24.sp, color = C.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun PlatformLogo(p: Platform, logo: String?, size: Int) {
    val shape = RoundedCornerShape((size / 4).dp)
    Box(
        Modifier.size(size.dp).clip(shape).background(Color(p.color)).border(1.dp, C.Border, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(p.name.take(1), color = Color.White, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = (size / 2).sp)
        if (logo != null) AsyncImage(logo, p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun PlatformStrip(platforms: List<Platform>, logos: Map<Int, String>, onClick: (Platform) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(platforms, key = { it.id }) { p ->
            Column(
                Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).clickable { onClick(p) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlatformLogo(p, logos[p.id], 64)
                Text(p.name, style = T.tiny.copy(color = C.Text2, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RowSkeleton() {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(116.dp).height(174.dp).clip(RoundedCornerShape(12.dp)).shimmer())
                Box(Modifier.width(90.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).shimmer())
            }
        }
    }
}

@Composable
private fun DiscoverRow(api: SeerrApi, nav: NavController, key: String, src: Source, platform: Platform? = null, logo: String? = null, titleOverride: String? = null) {
    val data = rememberLoader(api.cacheKey, key, src.path) { api.page(src, 1) }
    if (data.data?.items?.isEmpty() == true) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { nav.navigate(Routes.discoverList(key)) }.padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (platform != null) PlatformLogo(platform, logo, 28)
            Text(titleOverride ?: src.title, style = T.h3.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("See all", color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Accent, modifier = Modifier.size(11.dp))
        }
        val items = data.data?.items
        when {
            items == null && data.error != null ->
                Text(data.error!!, style = T.small, modifier = Modifier.padding(horizontal = 16.dp).clickable { data.refresh() })
            items == null -> RowSkeleton()
            else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { itemKey(it) }) { it ->
                    PosterCard(it, Modifier.width(116.dp), showType = src.tv == null) { nav.openItem(it) }
                }
            }
        }
    }
}

@Composable
private fun PosterCard(it: DiscoverItem, modifier: Modifier, showType: Boolean, onClick: () -> Unit) {
    // no clip on the whole card: the rounded corner would cut the first character of the year line
    Column(modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            Poster(it.poster, it.title, Modifier.fillMaxSize(), radius = 12.dp, titleSize = 11)
            if (showType) Pill(if (it.tv) "SERIES" else "MOVIE", C.Text, Color(0xAA000000), Modifier.align(Alignment.TopStart).padding(6.dp))
            statusIcon(it.status)?.let { (icon, color) ->
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Color(0xCC000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = color, modifier = Modifier.size(15.dp)) }
            }
        }
        Text(it.title, style = T.small.copy(color = C.Text, fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
        Text(
            listOfNotNull(it.year.takeIf { y -> y > 0 }?.toString(), it.rating?.let { r -> "★ ${"%.1f".format(r)}" }).joinToString(" · ").ifBlank { " " },
            style = T.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

// ======================================================================= full list (infinite grid)
@Composable
fun DiscoverListScreen(vm: AppViewModel, nav: NavController, initialKey: String) {
    val api = vm.services.seerr ?: return NotConfiguredScreen("Discover", ServiceType.SEERR, nav)
    var key by rememberSaveable { mutableStateOf(initialKey) }
    val parts = key.split(":")
    val services = rememberLoader(api.cacheKey) { api.streamingServices() }
    val sliders = rememberLoader(api.cacheKey) { api.sliders() }
    val platforms = selectedPlatforms(vm.settings, services.data)
    val platform = if (parts[0] == "p") parts.getOrNull(1)?.toIntOrNull()?.let { id ->
        platformOf(id, services.data?.firstOrNull { it.id == id }?.name)
    } else null
    val src = sourceFor(key, platforms, sliders.data)
    val logos = services.data.orEmpty().mapNotNull { p -> p.logo?.let { p.id to it } }.toMap()

    val items = remember(key) { mutableStateListOf<DiscoverItem>() }
    var page by remember(key) { mutableIntStateOf(0) }
    var total by remember(key) { mutableIntStateOf(1) }
    var loading by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val grid = remember(key) { LazyGridState() }

    fun loadMore() {
        val source = src ?: return
        if (loading || page >= total) return
        loading = true
        scope.launch {
            runCatching { api.page(source, page + 1) }
                .onSuccess { p ->
                    val seen = items.map { itemKey(it) }.toHashSet()
                    items.addAll(p.items.filter { itemKey(it) !in seen })
                    page++
                    total = p.totalPages.coerceAtMost(100)
                    error = null
                }
                .onFailure { error = friendlyError(it) }
            loading = false
        }
    }
    LaunchedEffect(key, src?.path) { if (page == 0) loadMore() }
    val nearEnd by remember(grid) {
        derivedStateOf { val l = grid.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 10 }
    }
    LaunchedEffect(nearEnd, page) { if (nearEnd && page > 0 && error == null) loadMore() }

    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), state = grid,
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader(src?.title ?: "Discover", if (platform != null || parts[0] == "new") "Available in your country" else "Discover · Seerr", { nav.popBackStack() }, C.Purple) {
                    if (platform != null) PlatformLogo(platform, logos[platform.id], 40)
                }
                if (platform != null) {
                    val recent = parts.getOrNull(3) == "new"
                    val suffix = if (recent) ":new" else ""
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("TV series", parts[2] == "tv") { key = "p:${parts[1]}:tv$suffix" }
                        Chip("Movies", parts[2] != "tv") { key = "p:${parts[1]}:movie$suffix" }
                        Spacer(Modifier.width(6.dp))
                        Chip("Popular", !recent) { key = "p:${parts[1]}:${parts[2]}" }
                        Chip("New", recent) { key = "p:${parts[1]}:${parts[2]}:new" }
                    }
                }
            }
        }
        items(items, key = { itemKey(it) }) { it ->
            PosterCard(it, Modifier.fillMaxWidth(), showType = src?.tv == null) { nav.openItem(it) }
        }
        if (loading && items.isEmpty()) items(9) { Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).shimmer()) }
        else if (loading) item(span = { GridItemSpan(maxLineSpan) }) { LoadingBox() }
        error?.let { e -> item(span = { GridItemSpan(maxLineSpan) }) { ErrorBox(e) { error = null; loadMore() } } }
        if (!loading && error == null && page > 0 && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No titles found.", style = T.small, modifier = Modifier.padding(vertical = 24.dp))
        }
    }
}

// ======================================================================= shared bits
@Composable
private fun LoadingPage(title: String, nav: NavController, error: String?, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackHeader(title, "Discover", { nav.popBackStack() }, C.Purple)
        if (error != null) ErrorBox(error, retry)
        else {
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)).shimmer())
            repeat(3) { Box(Modifier.fillMaxWidth(if (it == 2) 0.6f else 1f).height(14.dp).clip(RoundedCornerShape(6.dp)).shimmer()) }
        }
    }
}

@Composable
private fun PersonBubble(name: String, photo: String?, sub: String?) {
    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(76.dp).clip(CircleShape).background(C.Surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Person, null, tint = C.Dim, modifier = Modifier.size(32.dp))
            if (photo != null) AsyncImage(photo, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(name, style = T.tiny.copy(color = C.Text, fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        sub?.let { r -> Text(r, style = T.tiny.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ======================================================================= detail
@Composable
fun DiscoverDetailScreen(vm: AppViewModel, nav: NavController, tv: Boolean, tmdbId: Int) {
    val api = vm.services.seerr ?: return NotConfiguredScreen("Discover", ServiceType.SEERR, nav)
    val d = rememberLoader(api, tv, tmdbId) { api.details(tv, tmdbId) }
    val uri = LocalUriHandler.current
    var showReq by remember { mutableStateOf(false) }
    var seasonsOpen by remember { mutableStateOf(false) }
    val x = d.data ?: return LoadingPage(if (tv) "Series" else "Movies", nav, d.error) { d.refresh() }
    val it = x.item
    val accent = C.Purple
    val onAccent = C.OnAccent
    val canOpen = it.arrId != null && it.status in 3..5 && (if (tv) vm.services.sonarr != null else vm.services.radarr != null)
    val canRequest = it.status == null || (tv && it.status == 4)
    val available = it.status == 4 || it.status == 5
    val openLib = { nav.navigate(if (tv) Routes.show(it.arrId!!) else Routes.movie(it.arrId!!)) }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(390.dp)) {
                    Poster(it.backdrop ?: it.poster, "", Modifier.fillMaxWidth().height(290.dp), radius = 0.dp)
                    Box(Modifier.fillMaxWidth().height(291.dp).background(Brush.verticalGradient(0f to Color(0x8807080B), 0.4f to Color(0x2207080B), 1f to C.Bg)))
                    Box(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { nav.popBackStack() }, bg = Color(0x88000000))
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Poster(it.poster, it.title, Modifier.width(116.dp).height(174.dp), radius = 14.dp)
                        Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                listOfNotNull(if (tv) "Series" else "Movies", it.year.takeIf { y -> y > 0 }?.toString()).joinToString(" · ").uppercase(),
                                style = T.label.copy(color = accent),
                            )
                            Text(it.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 28.sp, color = C.Text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            if (x.genres.isNotEmpty()) Text(x.genres.take(3).joinToString(" · "), style = T.small.copy(color = C.Text2), maxLines = 1)
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        seerrStatusStyle(it.status)?.let { (t, fg, bg) -> Pill("● $t", fg, bg) }
                        it.rating?.let { r -> Pill("★ ${"%.1f".format(r)}", C.Gold, C.Surface) }
                        if (tv) x.seasons?.let { s -> Pill(if (s == 1) "1 season" else "$s seasons", C.Text, C.Surface) }
                        x.runtime?.takeIf { r -> r > 0 }?.let { r -> Pill(if (tv) "~$r min/ep" else Fmt.runtime(r), C.Text, C.Surface) }
                        x.network?.let { n -> Pill(n, C.Text2, C.Surface) }
                        x.releaseDate?.let { r -> Pill(Fmt.date(r), C.Text2, C.Surface) }
                    }
                    // main actions
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        when {
                            canRequest -> PrimaryButton(if (it.status == 4) "Request the rest" else "Request", { showReq = true }, Modifier.weight(1f), icon = Icons.Rounded.Add, color = accent, fg = onAccent)
                            canOpen -> PrimaryButton("Open in library", openLib, Modifier.weight(1f), icon = AppIcons.FolderOpen, color = accent, fg = onAccent)
                            else -> PrimaryButton(seerrStatusStyle(it.status)?.first ?: "Requested", {}, Modifier.weight(1f), enabled = false)
                        }
                        SecondaryButton("Trailer", { runCatching { uri.openUri(x.trailer ?: youTubeSearchUrl(it.title, it.year)) } }, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
                    }
                    if (available) x.mediaUrl?.let { u -> SecondaryButton("Watch now", { runCatching { uri.openUri(u) } }, Modifier.fillMaxWidth(), icon = AppIcons.PlayCircle) }
                    if (canRequest && canOpen) SecondaryButton("Open in library", openLib, Modifier.fillMaxWidth(), icon = AppIcons.FolderOpen)
                    x.tagline?.let { t -> Text("“$t”", style = T.body.copy(color = C.Text, fontStyle = FontStyle.Italic)) }
                    if (it.overview.isNotBlank()) Text(it.overview, style = T.body.copy(color = C.Text2, lineHeight = 21.sp))
                    if (x.directors.isNotEmpty()) Text((if (tv) "Created by " else "Directed by ") + x.directors.joinToString(", ") { p -> p.name }, style = T.small)
                    if (x.providers.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Where to stream", style = T.h3)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            x.providers.forEach { p ->
                                Row(
                                    Modifier.clip(RoundedCornerShape(12.dp)).background(C.Surface).border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(6.dp).padding(end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(C.Surface2)) {
                                        if (p.logo != null) AsyncImage(p.logo, p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    }
                                    Text(p.name, style = T.small.copy(color = C.Text, fontWeight = FontWeight.SemiBold))
                                }
                            }
                        }
                    }
                    if (tv && x.seasonList.isNotEmpty()) Panel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                        Row(Modifier.fillMaxWidth().clickable { seasonsOpen = !seasonsOpen }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Seasons", style = T.bodyStrong, modifier = Modifier.weight(1f))
                            Text("${x.seasonList.count { s -> s.status == 5 }}/${x.seasonList.size} available", style = T.small)
                            Icon(if (seasonsOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = C.Muted)
                        }
                        if (seasonsOpen) x.seasonList.forEach { s ->
                            HorizontalDivider(color = C.Divider)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = T.body.copy(fontSize = 13.sp))
                                    Text(listOfNotNull("${s.episodes} episodes", s.year).joinToString(" · "), style = T.tiny)
                                }
                                seerrStatusStyle(s.status)?.let { (t, fg, bg) -> Pill(t.substringBefore(" ·"), fg, bg) }
                            }
                        }
                    }
                }
            }
            if (x.cast.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cast", style = T.h3, modifier = Modifier.padding(horizontal = 16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(x.cast) { c -> PersonBubble(c.name, c.photo, c.role) }
                    }
                }
            }
            item {
                val key = "rec:${if (tv) "tv" else "movie"}:$tmdbId"
                sourceFor(key, emptyList(), null)?.let { DiscoverRow(api, nav, key, it) }
            }
        }
    }

    if (showReq) SeerrRequestSheet(api, tv, it.tmdbId, it.title, it.year, onDismiss = { showReq = false }) { showReq = false; d.refresh() }
}

// ======================================================================= unified search
@Composable
fun DiscoverSearchScreen(vm: AppViewModel, nav: NavController, initial: String) {
    val api = vm.services.seerr ?: return NotConfiguredScreen("Search", ServiceType.SEERR, nav)
    var term by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf(initial.trim()) }
    LaunchedEffect(term) { delay(450); query = term.trim() }
    val res = rememberLoader(api, query) { if (query.length < 2) null else api.searchAll(query) }

    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader("Search", "Movies and series · Seerr", { nav.popBackStack() }, C.Purple)
                SearchField(term, { term = it }, "Title…", onSearch = { query = term.trim() })
            }
        }
        val r = res.data
        if (r == null && res.loading && query.length >= 2) items(6) { Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).shimmer()) }
        res.error?.let { e -> item(span = { GridItemSpan(maxLineSpan) }) { ErrorBox(e) { res.refresh() } } }
        items(r.orEmpty(), key = { itemKey(it) }) { it ->
            PosterCard(it, Modifier.fillMaxWidth(), showType = true) { nav.openItem(it) }
        }
        if (r != null && r.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No results for \"$query\".", style = T.small, modifier = Modifier.padding(vertical = 24.dp))
        }
    }
}

// ======================================================================= share → title
private val NOISE = listOf(
    "official trailer", "trailer ufficiale", "trailer italiano", "official teaser", "teaser trailer", "final trailer",
    "trailer", "teaser", "official", "ufficiale", "sub ita", "ita", "hd", "4k", "on letterboxd", "letterboxd", "check out", "watch",
)

private fun cleanShare(raw: String): String {
    var t = raw.replace(Regex("""https?://\S+"""), " ").substringBefore("|")
    t = t.replace(Regex("""\[[^\]]*]|\([^)]*\)"""), " ")
    NOISE.forEach { n -> t = t.replace(Regex("""(?i)(?<![\p{L}\d])${Regex.escape(n)}(?![\p{L}\d])"""), " ") }
    return t.replace(Regex("""\s+"""), " ").trim().trim(':', '-', '–', '—', '·', ',', '.', ' ')
}

private suspend fun resolveShare(svc: Services, text: String): String {
    val api = svc.seerr
    Regex("""themoviedb\.org/(movie|tv)/(\d+)""").find(text)?.let { m ->
        return if (api != null) Routes.discoverItem(m.groupValues[1] == "tv", m.groupValues[2].toInt()) else Routes.add("movie", cleanShare(text))
    }
    Regex("""\b(tt\d{6,9})\b""").find(text)?.let { m ->
        val id = m.groupValues[1]
        api?.let { a -> runCatching { a.findImdb(id) }.getOrNull()?.let { return Routes.discoverItem(it.tv, it.tmdbId) } }
        runCatching { svc.radarr?.lookup("imdb:$id")?.firstOrNull()?.raw?.i("tmdbId") }.getOrNull()?.takeIf { it > 0 }?.let {
            return if (api != null) Routes.discoverItem(false, it) else Routes.add("movie", "tmdb:$it")
        }
        runCatching { svc.sonarr?.lookup("imdb:$id")?.firstOrNull()?.raw?.i("tmdbId") }.getOrNull()?.takeIf { it > 0 }?.let {
            if (api != null) return Routes.discoverItem(true, it)
        }
    }
    var q = cleanShare(text)
    // Letterboxd: the title is in the url slug (boxd.it short links redirect there)
    val lb = Regex("""https?://(boxd\.it|(?:www\.)?letterboxd\.com)/\S+""").find(text)?.value
    if (lb != null && (q.isBlank() || "letterboxd" in text.lowercase())) {
        val finalUrl = if ("boxd.it" in lb) runCatching {
            withContext(Dispatchers.IO) { Http.base.newCall(okhttp3.Request.Builder().url(lb).head().build()).execute().use { it.request.url.toString() } }
        }.getOrNull() else lb
        Regex("""/film/([^/?#]+)""").find(finalUrl.orEmpty())?.groupValues?.get(1)?.let { slug ->
            q = slug.replace(Regex("""-\d{4}$"""), "").replace('-', ' ')
        }
    }
    return if (api != null) Routes.discoverSearch(q) else Routes.add("movie", q)
}

@Composable
fun ShareScreen(vm: AppViewModel, nav: NavController, text: String) {
    LaunchedEffect(text) {
        val target = runCatching { resolveShare(vm.services, text) }.getOrElse { Routes.discoverSearch(cleanShare(text)) }
        nav.navigate(target) { popUpTo(Routes.SHARE_PATTERN) { inclusive = true } }
    }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = C.Purple, strokeWidth = 3.dp)
        Spacer(Modifier.height(16.dp))
        Text("Looking up the shared title…", style = T.h3)
        Text(text.take(140), style = T.small, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

// ======================================================================= request sheet (shared)
@Composable
fun SeerrRequestSheet(api: SeerrApi, tv: Boolean, tmdbId: Int, title: String, year: Int, onDismiss: () -> Unit, onDone: () -> Unit) {
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val target = rememberLoader(api, tv) { runCatching { api.target(tv) }.getOrNull() }
    val seasons = rememberLoader(api, "req-seasons", tv, tmdbId) { if (tv) runCatching { api.details(true, tmdbId).seasonList }.getOrDefault(emptyList()) else emptyList() }
    val chosen = remember { mutableStateListOf<Int>() }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(seasons.data) {
        val l = seasons.data ?: return@LaunchedEffect
        if (!initialized) { chosen.addAll(l.filter { it.status == null }.map { it.number }); initialized = true }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Surface) {
        val tg = target.data
        var profile by remember(tg) { mutableStateOf(tg?.profiles?.firstOrNull { it.id == tg.defProfile } ?: tg?.profiles?.firstOrNull()) }
        var root by remember(tg) { mutableStateOf(tg?.roots?.firstOrNull { it.path == tg.defRoot } ?: tg?.roots?.firstOrNull()) }
        var sending by remember { mutableStateOf(false) }
        val seasonList = seasons.data.orEmpty()
        val requestable = seasonList.filter { it.status == null }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title + if (year > 0) " ($year)" else "", style = T.h2)
            if (tv && seasonList.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Seasons", style = T.small, modifier = Modifier.weight(1f))
                    val all = requestable.isNotEmpty() && chosen.size == requestable.size
                    Text(if (all) "None" else "All", color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { chosen.clear(); if (!all) chosen.addAll(requestable.map { it.number }) })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    seasonList.forEach { s ->
                        val st = seerrStatusStyle(s.status)
                        if (st != null) Pill("S${s.number} · ${st.first.substringBefore(" ·")}", st.second, st.third, Modifier.height(36.dp).wrapContentHeight())
                        else Chip("S${s.number}" + if (s.number in chosen) " ✓" else "", s.number in chosen) {
                            if (s.number in chosen) chosen.remove(s.number) else chosen.add(s.number)
                        }
                    }
                }
            } else if (tv && seasons.loading) {
                Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(18.dp)).shimmer())
            }
            if (tg != null) {
                Text("Quality profile · ${tg.serverName}", style = T.small)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tg.profiles.forEach { p -> Chip(p.name, profile?.id == p.id) { profile = p } }
                }
                Text("Folder", style = T.small)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tg.roots.forEach { r -> Chip(r.path + (r.free?.let { " · ${Fmt.bytes(it)} free" } ?: ""), root?.path == r.path) { root = r } }
                }
            } else if (!target.loading) {
                Text("Seerr's default profile and folder will be used.", style = T.small)
            }
            val seasonsOk = !tv || seasonList.isEmpty() || chosen.isNotEmpty()
            PrimaryButton(if (sending) "Sending…" else if (tv && chosen.isNotEmpty()) "Request ${chosen.size} season${if (chosen.size == 1) "" else "s"}" else "Request on Seerr", {
                sending = true
                scope.launch {
                    runCatching {
                        api.request(tmdbId, tv = tv, target = tg, profileId = profile?.id, root = root?.path,
                            seasons = if (tv && seasonList.isNotEmpty()) chosen.sorted() else null)
                    }.onSuccess { st ->
                        toast(if (st == 2) "$title requested and approved" else "$title requested · awaiting approval")
                        onDone()
                    }.onFailure { toast(friendlyError(it)) }
                    sending = false
                }
            }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, color = C.Purple, enabled = !sending && tmdbId > 0 && seasonsOk)
        }
    }
}
