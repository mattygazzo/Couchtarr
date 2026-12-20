package com.arrcontrol.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

enum class ServiceType(
    val label: String,
    val defaultPort: Int,
    val usesLogin: Boolean,
    val color: Long,
    val tint: Long,
    val letter: String,
    val keyHint: String,
) {
    RADARR("Radarr", 7878, false, 0xFFFFC230, 0xFF2B2410, "R", "Radarr › Settings › General › API Key"),
    SONARR("Sonarr", 8989, false, 0xFF35C5F4, 0xFF0F2A33, "S", "Sonarr › Settings › General › API Key"),
    PROWLARR("Prowlarr", 9696, false, 0xFFFF9A52, 0xFF2E1C10, "P", "Prowlarr › Settings › General › API Key"),
    QBIT("qBittorrent", 8080, true, 0xFF4E9BFF, 0xFF112238, "qB", "Tools › Options › Web UI"),
    SEERR("Seerr", 5055, false, 0xFFC59BFF, 0xFF241A33, "Se", "Seerr › Settings › General › API Key"),
}

@Serializable
data class ServiceConfig(
    val type: ServiceType,
    val url: String = "",
    val apiKey: String = "",
    val user: String = "",
    val pass: String = "",
    val insecure: Boolean = false,
) {
    val base: String get() = url.trim().trimEnd('/')
    val configured: Boolean
        get() = base.startsWith("http") && (type.usesLogin || apiKey.isNotBlank())
}

@Serializable
data class AppSettings(
    val services: List<ServiceConfig> = ServiceType.entries.map { ServiceConfig(it) },
    val refreshSec: Int = 5,
    val notifications: Boolean = false,
    val biometric: Boolean = false,
    /** Search & add movies/series through Seerr requests instead of Radarr/Sonarr directly. */
    val addViaSeerr: Boolean = true,
    /** Ongoing notification with live progress while qBittorrent is downloading. */
    val downloadNotification: Boolean = true,
    /** TMDB provider ids shown in Discover, in order; null = the default set. */
    val discoverPlatforms: List<Int>? = null,
    /** Discover sections, in order, with visibility; null = follow Seerr's own Discover layout. */
    val discoverRows: List<DiscoverRowPref>? = null,
) {
    fun of(t: ServiceType): ServiceConfig = services.firstOrNull { it.type == t } ?: ServiceConfig(t)
    fun with(c: ServiceConfig): AppSettings =
        copy(services = ServiceType.entries.map { if (it == c.type) c else of(it) })
}

@Serializable
data class DiscoverRowPref(val id: String, val enabled: Boolean = true)

class ConfigStore(context: Context) {
    private val prefs: SharedPreferences = try {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "arr_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        context.getSharedPreferences("arr_plain", Context.MODE_PRIVATE)
    }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    private fun load(): AppSettings = prefs.getString("settings", null)?.let {
        runCatching { fromJson(it) }.getOrNull()
    } ?: AppSettings()

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_state.value)
        _state.value = n
        prefs.edit().putString("settings", toJson(n)).apply()
    }

    fun toJson(s: AppSettings): String = JsonFmt.encodeToString(s)
    fun fromJson(s: String): AppSettings {
        val parsed = JsonFmt.decodeFromString<AppSettings>(s)
        // make sure every service is present
        return ServiceType.entries.fold(parsed) { acc, t ->
            acc.with(parsed.services.firstOrNull { it.type == t } ?: ServiceConfig(t))
        }
    }
}
