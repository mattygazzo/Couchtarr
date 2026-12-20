package com.arrcontrol.app.ui

import android.app.Application
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.arrcontrol.app.data.AppSettings
import com.arrcontrol.app.data.ConfigStore
import com.arrcontrol.app.data.Services
import com.arrcontrol.app.ui.screens.*
import com.arrcontrol.app.ui.theme.C
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = ConfigStore(app)
    var settings by mutableStateOf(store.current); private set
    var services by mutableStateOf(Services(store.current)); private set

    init {
        viewModelScope.launch {
            store.state.collect { settings = it; services = Services(it) }
        }
    }

    fun update(f: (AppSettings) -> AppSettings) = store.update(f)
    /** Route requested from outside (share intent, launcher shortcut, notification). */
    var pendingRoute by mutableStateOf<String?>(null)
    val refreshMs: Long get() = settings.refreshSec * 1000L
}

object Routes {
    const val HOME = "home"; const val MOVIES = "movies"; const val SERIES = "series"
    const val DOWNLOADS = "downloads"; const val SETTINGS = "settings"
    const val INDEXERS = "indexers"; const val DISCOVER = "discover"; const val DISCOVER_SETTINGS = "dsettings"
    const val SHARE_PATTERN = "share?text={text}"
    fun share(text: String) = "share?text=${android.net.Uri.encode(text)}"
    fun discoverSearch(q: String) = "dsearch?q=${android.net.Uri.encode(q)}"
    fun movie(id: Int) = "movie/$id"
    fun show(id: Int) = "show/$id"
    fun releasesMovie(id: Int) = "rel/movie/$id/0"
    fun releasesEpisode(id: Int) = "rel/episode/$id/0"
    fun releasesSeason(seriesId: Int, season: Int) = "rel/season/$seriesId/$season"
    fun discoverList(key: String) = "dlist/${android.net.Uri.encode(key)}"
    fun discoverItem(tv: Boolean, id: Int) = "ditem/${if (tv) "tv" else "movie"}/$id"
    fun add(kind: String, term: String) = "add/$kind?term=${android.net.Uri.encode(term)}"
}

/**
 * Opens a bottom-bar section the same way the bar does, from anywhere (Home tiles, shortcuts).
 * A plain navigate() would stack the section on top of Home: tapping Home then restored that
 * saved stack and showed the section again, so Home seemed to do nothing.
 */
fun NavController.openTab(route: String) {
    if (route == Routes.HOME) {
        popBackStack(Routes.HOME, inclusive = false, saveState = true)
        return
    }
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private val TAB_ROUTES = setOf(Routes.HOME, Routes.DISCOVER, Routes.MOVIES, Routes.SERIES, Routes.DOWNLOADS)

private data class Tab(val route: String, val label: String, val icon: ImageVector, val matches: Set<String>)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Rounded.Home, setOf("home", "settings", "indexers")),
    Tab(Routes.DISCOVER, "Discover", AppIcons.Explore, setOf("discover", "dsettings", "dlist/{key}", "ditem/{type}/{id}", "dsearch?q={q}", Routes.SHARE_PATTERN)),
    Tab(Routes.MOVIES, "Movies", AppIcons.Movie, setOf("movies", "movie/{id}", "add/{kind}?term={term}")),
    Tab(Routes.SERIES, "Series", AppIcons.Tv, setOf("series", "show/{id}")),
    Tab(Routes.DOWNLOADS, "Downloads", AppIcons.Download, setOf("downloads")),
)

@Composable
fun ArrApp(vm: AppViewModel) {
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = { msg -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msg) } }

    LaunchedEffect(vm.pendingRoute) {
        vm.pendingRoute?.let { r -> vm.pendingRoute = null; runCatching { if (r in TAB_ROUTES) nav.openTab(r) else nav.navigate(r) { launchSingleTop = true } } }
    }

    CompositionLocalProvider(LocalToast provides toast) {
        Scaffold(
            containerColor = C.Bg,
            bottomBar = { BottomBar(nav) },
            snackbarHost = {
                SnackbarHost(snack) { d ->
                    Snackbar(containerColor = C.Text, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(d.visuals.message, color = C.OnAccent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { pad ->
            Box(Modifier.fillMaxSize()) {
            NavHost(
                nav, startDestination = Routes.HOME, modifier = Modifier.padding(pad).fillMaxSize().background(C.Bg),
                // no animation between bottom-bar sections, a short fade for detail screens
                enterTransition = { if (isTabSwitch(initialState.destination.route, targetState.destination.route)) EnterTransition.None else fadeIn(tween(FADE_MS)) },
                exitTransition = { if (isTabSwitch(initialState.destination.route, targetState.destination.route)) ExitTransition.None else fadeOut(tween(FADE_MS)) },
                popEnterTransition = { if (isTabSwitch(initialState.destination.route, targetState.destination.route)) EnterTransition.None else fadeIn(tween(FADE_MS)) },
                popExitTransition = { if (isTabSwitch(initialState.destination.route, targetState.destination.route)) ExitTransition.None else fadeOut(tween(FADE_MS)) },
            ) {
                composable(Routes.HOME) { HomeScreen(vm, nav) }
                composable(Routes.DISCOVER) { DiscoverScreen(vm, nav) }
                composable(Routes.DISCOVER_SETTINGS) { DiscoverSettingsScreen(vm, nav) }
                composable("dlist/{key}", listOf(navArgument("key") { type = NavType.StringType })) {
                    DiscoverListScreen(vm, nav, it.arguments!!.getString("key")!!)
                }
                composable(
                    "ditem/{type}/{id}",
                    listOf(navArgument("type") { type = NavType.StringType }, navArgument("id") { type = NavType.IntType }),
                ) {
                    DiscoverDetailScreen(vm, nav, it.arguments!!.getString("type") == "tv", it.arguments!!.getInt("id"))
                }
                composable("dsearch?q={q}", listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) {
                    DiscoverSearchScreen(vm, nav, it.arguments!!.getString("q").orEmpty())
                }
                composable(Routes.SHARE_PATTERN, listOf(navArgument("text") { type = NavType.StringType; defaultValue = "" })) {
                    ShareScreen(vm, nav, it.arguments!!.getString("text").orEmpty())
                }
                composable(Routes.MOVIES) { MoviesScreen(vm, nav) }
                composable("movie/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    MovieDetailScreen(vm, nav, it.arguments!!.getInt("id"))
                }
                composable(
                    "rel/{kind}/{id}/{season}",
                    listOf(navArgument("kind") { type = NavType.StringType }, navArgument("id") { type = NavType.IntType }, navArgument("season") { type = NavType.IntType }),
                ) {
                    val a = it.arguments!!
                    ReleasesScreen(vm, nav, a.getString("kind")!!, a.getInt("id"), a.getInt("season"))
                }
                composable(Routes.SERIES) { SeriesScreen(vm, nav) }
                composable("show/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    SeriesDetailScreen(vm, nav, it.arguments!!.getInt("id"))
                }
                composable(Routes.DOWNLOADS) { DownloadsScreen(vm, nav) }
                composable(Routes.INDEXERS) { IndexerSearchScreen(vm, nav) }
                composable(Routes.SETTINGS) { SettingsScreen(vm, nav) }
                composable(
                    "add/{kind}?term={term}",
                    listOf(navArgument("kind") { type = NavType.StringType }, navArgument("term") { type = NavType.StringType; defaultValue = "" }),
                ) {
                    AddScreen(vm, nav, it.arguments!!.getString("kind")!!, it.arguments!!.getString("term").orEmpty())
                }
            }
            Box(
                Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(C.Bg.copy(alpha = 0.92f), C.Bg.copy(alpha = 0.6f))))
            )
            }
        }
    }
}

private const val FADE_MS = 180

private fun isTabSwitch(from: String?, to: String?): Boolean {
    val roots = tabs.map { it.route }
    return from in roots && to in roots
}

@Composable
private fun BottomBar(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val current = tabs.firstOrNull { route in it.matches || route == it.route }
        ?: if (route?.startsWith("rel/") == true) tabs.first { it.route == Routes.MOVIES } else tabs[0]
    Column(Modifier.background(C.Nav)) {
        HorizontalDivider(color = C.Divider)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp).padding(horizontal = 6.dp)) {
            tabs.forEach { t ->
                val sel = t == current
                val color = if (sel) C.Accent else C.Dim
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable {
                        if (sel) nav.popBackStack(t.route, inclusive = false)
                        else nav.openTab(t.route)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) Color(0xFF16202F) else Color.Transparent).padding(horizontal = 16.dp, vertical = 3.dp),
                    ) { Icon(t.icon, null, tint = color, modifier = Modifier.size(24.dp)) }
                    Spacer(Modifier.height(3.dp))
                    Text(t.label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
