package com.arrcontrol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.SubcomposeAsyncImage
import com.arrcontrol.app.data.ServiceType
import com.arrcontrol.app.data.friendlyError
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.Grotesk
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- loader
class Loader<T> {
    var data by mutableStateOf<T?>(null)
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(true)
    var tick by mutableIntStateOf(0)
    fun refresh() { tick++ }
}

/**
 * Loads (and optionally polls while the app is visible) some data.
 * [cached], if given, supplies the last known value to show while the real load runs.
 */
@Composable
fun <T> rememberLoader(vararg keys: Any?, intervalMs: Long? = null, cached: (suspend () -> T?)? = null, load: suspend () -> T): Loader<T> {
    val loader = remember(*keys) { Loader<T>() }
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(load)
    LaunchedEffect(loader) {
        if (cached != null && loader.data == null) {
            try { cached()?.let { if (loader.data == null) loader.data = it } } catch (c: CancellationException) { throw c } catch (_: Exception) {}
        }
    }
    LaunchedEffect(loader, loader.tick, intervalMs) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                loader.loading = true
                try {
                    loader.data = current()
                    loader.error = null
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    loader.error = friendlyError(e)
                }
                loader.loading = false
                if (intervalMs == null) break
                delay(intervalMs)
            }
        }
    }
    return loader
}

val LocalToast = staticCompositionLocalOf<(String) -> Unit> { {} }

// ---------------------------------------------------------------- building blocks
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    radius: Dp = 20.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    gap: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .clip(shape)
            .background(C.Surface)
            .border(1.dp, C.Border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

@Composable
fun Pill(text: String, fg: Color = C.Text, bg: Color = C.Surface2, modifier: Modifier = Modifier, bold: Boolean = true) {
    Text(
        text, color = fg, fontSize = 11.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, track: Color = C.Track) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(CircleShape).background(color))
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, color: Color = C.Text) {
    Panel(modifier, radius = 16.dp, padding = PaddingValues(12.dp)) {
        Text(label, style = T.tiny, maxLines = 1)
        Text(value, style = T.num, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val posterColors = listOf(
    0xFF6E1F1A, 0xFF1F2A36, 0xFF2F6E7A, 0xFF3B4A2A, 0xFF8C1C24, 0xFF2E2B26, 0xFF4A4636, 0xFF1E3A4A, 0xFF3A1410, 0xFF2A2D5A,
)

@Composable
fun Poster(url: String?, title: String, modifier: Modifier = Modifier, radius: Dp = 14.dp, titleSize: Int = 13) {
    val bg = Color(posterColors[(title.hashCode() and 0x7fffffff) % posterColors.size])
    val shape = RoundedCornerShape(radius)
    val fallback: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(bg).padding(8.dp), contentAlignment = Alignment.BottomStart) {
            Text(title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = titleSize.sp, lineHeight = (titleSize + 2).sp, color = Color(0xFFF2EFE8), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
    Box(modifier.clip(shape).background(bg)) {
        if (url == null) fallback() else SubcomposeAsyncImage(
            model = url, contentDescription = title, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(), loading = { fallback() }, error = { fallback() },
        )
    }
}

@Composable
fun Hero(url: String?, title: String, height: Dp, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(height)) {
        Poster(url, "", Modifier.fillMaxSize(), radius = 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x6607080B), 0.45f to Color(0x2207080B), 1f to C.Bg)))
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, bg = Color(0x88000000))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, bg: Color = C.Surface, tint: Color = C.Text, size: Dp = 44.dp, shapeRadius: Dp? = null) {
    val shape = if (shapeRadius == null) CircleShape else RoundedCornerShape(shapeRadius)
    Box(
        Modifier.size(size).clip(shape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp)) }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = C.Accent, fg: Color = C.OnAccent) {
    Row(
        modifier.height(50.dp).clip(RoundedCornerShape(16.dp)).background(if (enabled) color else C.Surface2)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (enabled) fg else C.Muted, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) fg else C.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 50.dp) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.height(height).clip(shape).background(C.Surface2).border(1.dp, C.Border2, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = C.Text, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = CircleShape
    Text(
        label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (selected) C.OnAccent else C.Text2,
        modifier = Modifier.height(36.dp).clip(shape).background(if (selected) C.Accent else C.Surface)
            .border(1.dp, if (selected) C.Accent else C.Border, shape).clickable(onClick = onClick)
            .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 14.dp),
    )
}

@Composable
fun ScreenTitle(title: String, sub: String? = null, subColor: Color = C.Muted, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.h1)
            if (sub != null) Text(sub, color = subColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        trailing()
    }
}

@Composable
fun BackHeader(title: String, sub: String?, onBack: () -> Unit, subColor: Color = C.Muted, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
        Column(Modifier.weight(1f)) {
            if (sub != null) Text(sub, color = subColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(title, style = T.h2.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(shape).background(C.Surface).border(1.dp, C.Border, shape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = C.Muted, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = C.Muted, fontSize = 14.sp, maxLines = 1)
            BasicTextField(
                value, onChange, singleLine = true, textStyle = T.body, cursorBrush = SolidColor(C.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = C.Muted, modifier = Modifier.size(18.dp).clickable { onChange("") })
    }
}

@Composable
fun ErrorBox(msg: String, onRetry: (() -> Unit)? = null) {
    Panel(Modifier.fillMaxWidth(), gap = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(C.Err); Text("Connection error", style = T.bodyStrong)
        }
        Text(msg, style = T.small)
        if (onRetry != null) SecondaryButton("Retry", onRetry, height = 40.dp)
    }
}

@Composable
fun NotConfigured(type: ServiceType, onSettings: () -> Unit) {
    Panel(Modifier.fillMaxWidth(), gap = 12.dp) {
        Text("${type.label} not set up", style = T.h3)
        Text("Enter the ${type.label} URL and credentials in Settings to see this section.", style = T.small)
        PrimaryButton("Open Settings", onSettings, icon = Icons.Rounded.Settings)
    }
}

@Composable
fun LoadingBox(text: String = "Loading…") {
    Row(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = C.Accent, strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = T.small)
    }
}

@Composable
fun ServiceBadge(type: ServiceType, size: Dp = 34.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Color(type.tint)), contentAlignment = Alignment.Center) {
        Text(type.letter, color = Color(type.color), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun InfoRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(k, style = T.small.copy(fontSize = 13.sp))
        Text(v, style = T.body.copy(fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
    HorizontalDivider(color = C.Divider)
}

@Composable
fun ArrSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked, onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = C.Accent, checkedBorderColor = C.Accent,
            uncheckedThumbColor = Color.White, uncheckedTrackColor = C.Border2, uncheckedBorderColor = C.Border2,
        ),
    )
}
