package com.arrcontrol.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.arrcontrol.app.Notifier
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.*
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

private suspend fun scanHost(host: String): Map<ServiceType, String> = coroutineScope {
    val h = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/').substringBefore(':')
    val client = Http.base.newBuilder().connectTimeout(2, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build()
    ServiceType.entries.map { t ->
        async(Dispatchers.IO) {
            val url = "http://$h:${t.defaultPort}"
            runCatching {
                client.newCall(Request.Builder().url("$url/").build()).execute().use { it.code }
            }.getOrNull()?.let { t to url }
        }
    }.awaitAll().filterNotNull().toMap()
}

@Composable
fun SettingsScreen(vm: AppViewModel, nav: NavController) {
    val s = vm.settings
    val ctx = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<ServiceType?>(ServiceType.entries.firstOrNull { !s.of(it).configured }) }
    var showScan by remember { mutableStateOf(false) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.update { it.copy(notifications = granted) }
        Notifier.schedule(ctx, granted)
        toast(if (granted) "Notifications on (checked every 15 min)" else "Notification permission denied")
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.store.toJson(vm.settings).toByteArray()) }
        }.onSuccess { toast("Configuration exported") }.onFailure { toast("Export failed") }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val txt = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            val parsed = vm.store.fromJson(txt)
            vm.update { parsed }
            LibraryCache.clear()
        }.onSuccess { toast("Configuration imported") }.onFailure { toast("Invalid file") }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader("Settings", "Servers and connections", { nav.popBackStack() })
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(C.Surface).border(BorderStroke(1.dp, Color(0xFF343A48)), shape)
                        .clickable { showScan = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(C.InfoBg), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Wifi, null, tint = C.Accent, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Detect services on the network", style = T.bodyStrong)
                        Text("Tries the standard ports on a host (e.g. 192.168.1.50)", style = T.small)
                    }
                }
            }
        }
        items(ServiceType.entries, key = { it.name }) { t ->
            ServiceCard(vm, vm.settings.of(t), open == t, { open = if (open == t) null else t })
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("App", style = T.h3)
                Panel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Refresh interval", style = T.body.copy(fontSize = 13.sp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 5, 10, 30).forEach { sec ->
                                val sel = s.refreshSec == sec
                                Box(
                                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) C.Accent else C.Surface2)
                                        .clickable { vm.update { it.copy(refreshSec = sec) } },
                                    contentAlignment = Alignment.Center,
                                ) { Text("$sec s", color = if (sel) C.OnAccent else C.Text2, fontSize = 13.sp, style = T.bodyStrong) }
                            }
                        }
                    }
                    HorizontalDivider(color = C.Divider)
                    ToggleRow("Notifications", "Completed downloads, servers offline", s.notifications) { v ->
                        if (v && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else { vm.update { it.copy(notifications = v) }; Notifier.schedule(ctx, v) }
                    }
                    HorizontalDivider(color = C.Divider)
                    ToggleRow("Download progress notification", "Ongoing notification with a progress bar and pause button while qBittorrent is downloading", s.downloadNotification) { v ->
                        vm.update { it.copy(downloadNotification = v) }
                        if (v && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                        if (v) com.arrcontrol.app.DownloadMonitor.dismissed = false
                    }
                    HorizontalDivider(color = C.Divider)
                    ToggleRow("Add via Seerr", "New movies and series are searched and requested on Seerr instead of being added directly to Radarr/Sonarr", s.addViaSeerr) { v -> vm.update { it.copy(addViaSeerr = v) } }
                    HorizontalDivider(color = C.Divider)
                    ToggleRow("Fingerprint unlock", "Asks for your fingerprint when the app opens", s.biometric) { v -> vm.update { it.copy(biometric = v) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Export config", { exporter.launch("arrcontrol-config.json") }, Modifier.weight(1f), icon = AppIcons.Upload, height = 46.dp)
                    SecondaryButton("Import config", { importer.launch(arrayOf("application/json", "*/*")) }, Modifier.weight(1f), icon = AppIcons.FileOpen, height = 46.dp)
                }
                Text("Credentials are encrypted on the device (Android Keystore). The exported file contains the API keys in plain text: keep it safe.", style = T.tiny.copy(color = C.Dim))
            }
        }
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Couchtarr $version · MIT License", style = T.tiny.copy(color = C.Dim))
                Text("Movie and series data and images provided by TMDB via Seerr. This product uses the TMDB API but is not endorsed or certified by TMDB.", style = T.tiny.copy(color = C.Dim))
                Text("Unofficial app, not affiliated with Radarr, Sonarr, Prowlarr, qBittorrent, or Seerr.", style = T.tiny.copy(color = C.Dim))
            }
        }
    }

    if (showScan) {
        var host by remember { mutableStateOf("192.168.1.") }
        var scanning by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!scanning) showScan = false },
            containerColor = C.Surface,
            title = { Text("Detect services", style = T.h2) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("IP or hostname where the services run. Ports 7878, 8989, 9696, 8080 and 5055 will be tried.", style = T.small)
                    Field("Host", host, { host = it }, keyboard = KeyboardType.Uri)
                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Accent, trackColor = C.Track)
                }
            },
            confirmButton = {
                TextButton(enabled = !scanning, onClick = {
                    scanning = true
                    scope.launch {
                        val found = withContext(Dispatchers.IO) { scanHost(host) }
                        vm.update { st -> found.entries.fold(st) { acc, (t, url) -> acc.with(acc.of(t).copy(url = url)) } }
                        scanning = false; showScan = false
                        toast(if (found.isEmpty()) "No services found on $host" else "Found ${found.size} service${if (found.size == 1) "" else "s"}: ${found.keys.joinToString { it.label }}")
                        if (found.isNotEmpty()) open = found.keys.first()
                    }
                }) { Text("Search", color = C.Accent) }
            },
            dismissButton = { TextButton({ showScan = false }, enabled = !scanning) { Text("Cancel", color = C.Text) } },
        )
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body.copy(fontSize = 13.sp))
            Text(sub, style = T.tiny)
        }
        ArrSwitch(value, onChange)
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, secret: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier.fillMaxWidth()) {
    var reveal by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, modifier, label = { Text(label) }, singleLine = true,
        textStyle = T.body.copy(fontFamily = if (secret || keyboard == KeyboardType.Uri) androidx.compose.ui.text.font.FontFamily.Monospace else T.body.fontFamily),
        visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard, autoCorrectEnabled = false),
        trailingIcon = if (secret) ({
            IconButton({ reveal = !reveal }) { Icon(if (reveal) AppIcons.VisibilityOff else AppIcons.Visibility, "Show", tint = C.Muted) }
        }) else null,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = C.Field, unfocusedContainerColor = C.Field, focusedBorderColor = C.Accent, unfocusedBorderColor = C.Border2,
            focusedLabelColor = C.Accent, unfocusedLabelColor = C.Muted, cursorColor = C.Accent,
        ),
    )
}

@Composable
private fun ServiceCard(vm: AppViewModel, saved: ServiceConfig, expanded: Boolean, onToggle: () -> Unit) {
    val t = saved.type
    var draft by remember(saved) { mutableStateOf(saved) }
    var result by remember { mutableStateOf<ServiceStatus?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val dirty = draft != saved

    // Check the saved connection as soon as the card is shown (and again whenever it's saved),
    // so the dot reflects the real state instead of staying grey until a manual test.
    LaunchedEffect(saved) {
        result = if (saved.configured) vm.services.check(t, saved) else null
    }

    Panel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ServiceBadge(t, 36.dp)
            Column(Modifier.weight(1f)) {
                Text(t.label, style = T.bodyStrong)
                Text(when { saved.configured -> saved.base; saved.base.isNotBlank() -> "${saved.base} · API key missing"; else -> "Not set up" }, style = T.small, maxLines = 1)
            }
            Dot(when { result?.ok == true -> C.Ok; result != null -> C.Err; saved.configured -> C.Muted; else -> C.Border2 }, 9.dp)
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = C.Muted, modifier = Modifier.rotate(if (expanded) 180f else 0f))
        }
        if (expanded) {
            HorizontalDivider(color = C.Divider)
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("URL", draft.url, { draft = draft.copy(url = it.trim()) }, keyboard = KeyboardType.Uri)
                Text("E.g. http://192.168.1.50:${t.defaultPort} (add the path if you use a URL base, e.g. /${t.label.lowercase()})", style = T.tiny.copy(color = C.Dim))
                if (t.usesLogin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("Username", draft.user, { draft = draft.copy(user = it) }, modifier = Modifier.weight(1f))
                        Field("Password", draft.pass, { draft = draft.copy(pass = it) }, secret = true, modifier = Modifier.weight(1f))
                    }
                    Text("If you enabled 'Bypass authentication for clients on localhost/whitelisted subnets' you can leave them empty.", style = T.tiny.copy(color = C.Dim))
                } else {
                    Field("API key", draft.apiKey, { draft = draft.copy(apiKey = it.trim()) }, secret = true)
                    Text(t.keyHint, style = T.tiny.copy(color = C.Dim))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ignore self-signed certificate", style = T.body.copy(fontSize = 13.sp, color = C.Text2), modifier = Modifier.weight(1f))
                    ArrSwitch(draft.insecure) { draft = draft.copy(insecure = it) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(if (testing) "Checking…" else "Test and save", {
                        testing = true
                        scope.launch {
                            val r = vm.services.check(t, draft)
                            result = r
                            testing = false
                            if (r.ok && draft != saved) { vm.update { it.with(draft) }; toast("${t.label} connected and saved") }
                        }
                    }, Modifier.height(44.dp), enabled = !testing && draft.configured)
                    PrimaryButton("Save", {
                        vm.update { it.with(draft) }
                        toast("${t.label} saved")
                    }, Modifier.height(44.dp), enabled = dirty, color = C.Ok, fg = Color(0xFF06140D))
                    if (saved.configured) IconBtn(Icons.Rounded.Delete, "Remove", {
                        vm.update { it.with(ServiceConfig(t)) }; LibraryCache.clear(); result = null; toast("${t.label} removed")
                    }, bg = C.Surface2, tint = C.Err, shapeRadius = 12.dp)
                }
                result?.let { r ->
                    Text(
                        if (r.ok) "Connected · ${r.version} · ${r.pingMs} ms" else (r.error ?: "Error"),
                        color = if (r.ok) C.Ok else C.Err, fontSize = 12.sp, style = T.bodyStrong,
                    )
                }
            }
        }
    }
}
