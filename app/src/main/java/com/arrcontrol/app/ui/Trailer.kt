package com.arrcontrol.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.arrcontrol.app.data.enc
import kotlinx.coroutines.launch

/** YouTube search for a title's trailer: the last resort when TMDB has no video. */
fun youTubeSearchUrl(title: String, year: Int): String =
    "https://www.youtube.com/results?search_query=" + enc(listOfNotNull(title, year.takeIf { it > 0 }?.toString(), "trailer").joinToString(" "))

/**
 * Opens the trailer on YouTube (the app, if installed). The video is looked up only on tap:
 * Seerr's TMDB data first (phone language, then English), then [youTubeId] (Radarr's own
 * field), then a YouTube search.
 */
@Composable
fun TrailerButton(vm: AppViewModel, tv: Boolean, tmdbId: Int, title: String, year: Int, youTubeId: String? = null, modifier: Modifier = Modifier.fillMaxWidth()) {
    val uri = LocalUriHandler.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    SecondaryButton(if (busy) "Finding the trailer…" else "Watch trailer", {
        if (!busy) {
            busy = true
            scope.launch {
                val seerr = vm.services.seerr
                val url = (if (seerr != null && tmdbId > 0) runCatching { seerr.trailer(tv, tmdbId) }.getOrNull() else null)
                    ?: youTubeId?.takeIf { it.isNotBlank() }?.let { "https://www.youtube.com/watch?v=$it" }
                    ?: youTubeSearchUrl(title, year)
                busy = false
                runCatching { uri.openUri(url) }.onFailure { toast("Couldn't open YouTube") }
            }
        }
    }, modifier, icon = Icons.Rounded.PlayArrow, height = 44.dp)
}
