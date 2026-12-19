package com.arrcontrol.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import com.arrcontrol.app.ui.AppIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.work.*
import com.arrcontrol.app.data.ConfigStore
import com.arrcontrol.app.data.Services
import com.arrcontrol.app.ui.AppViewModel
import com.arrcontrol.app.ui.ArrApp
import com.arrcontrol.app.ui.PrimaryButton
import com.arrcontrol.app.ui.theme.ArrTheme
import com.arrcontrol.app.ui.theme.C
import com.arrcontrol.app.ui.theme.T
import java.util.concurrent.TimeUnit

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var unlocked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        com.arrcontrol.app.data.LibraryCache.init(applicationContext)
        unlocked = savedInstanceState?.getBoolean("unlocked") ?: !vm.settings.biometric
        if (!unlocked) authenticate()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            ArrTheme {
                if (unlocked) ArrApp(vm)
                else LockScreen { authenticate() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Share-to-app text and launcher shortcut / notification routes. */
    private fun handleIntent(i: Intent?) {
        i ?: return
        if (i.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            val text = listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
                .distinct().joinToString("\n").trim()
            if (text.isNotBlank()) vm.pendingRoute = com.arrcontrol.app.ui.Routes.share(text)
        } else i.getStringExtra("route")?.let { vm.pendingRoute = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", unlocked)
    }

    private fun authenticate() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlocked = true; return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Couchtarr")
                .setSubtitle("Unlock to access your servers")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.Bg).padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(AppIcons.Fingerprint, null, tint = C.Accent, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text("Couchtarr is locked", style = T.h2)
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Unlock", onUnlock, Modifier.fillMaxWidth())
    }
}

// =========================================================================== notifications
object Notifier {
    private const val CHANNEL = "arr_events"
    private const val WORK = "arr_check"

    fun schedule(ctx: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun notify(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Server events", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true)
            .setColor(0xFF8AB4FF.toInt())
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }
}

class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        com.arrcontrol.app.data.LibraryCache.init(ctx)
        runCatching { Widgets.refresh(ctx) }
        val settings = ConfigStore(ctx).current
        if (!settings.notifications) return Result.success()
        val svc = Services(settings)
        val prefs = ctx.getSharedPreferences("arr_notify", Context.MODE_PRIVATE)
        val edit = prefs.edit()

        // completed downloads
        svc.qbit?.let { qb ->
            runCatching { qb.mainData() }.getOrNull()?.let { d ->
                val done = d.torrents.filter { it.progress >= 1f }
                val known = prefs.getStringSet("done", null)
                if (known != null) done.filter { it.hash !in known }.take(5).forEach {
                    Notifier.notify(ctx, it.hash.hashCode(), "Download complete", it.name)
                }
                edit.putStringSet("done", done.map { it.hash }.toSet())
            }
        }
        // offline services
        val statuses = svc.checkAll().filter { it.configured }
        val wasDown = prefs.getStringSet("down", emptySet())!!
        val down = statuses.filter { !it.ok }.map { it.type.name }.toSet()
        statuses.filter { !it.ok && it.type.name !in wasDown }.forEach {
            Notifier.notify(ctx, 2000 + it.type.ordinal, "${it.type.label} offline", it.error ?: "The service is not responding")
        }
        edit.putStringSet("down", down).apply()
        return Result.success()
    }
}
