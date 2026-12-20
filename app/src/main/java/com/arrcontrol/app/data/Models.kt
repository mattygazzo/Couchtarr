package com.arrcontrol.app.data

import kotlinx.serialization.json.JsonObject

data class Movie(
    val id: Int, val title: String, val year: Int, val runtime: Int, val overview: String,
    val genres: List<String>, val hasFile: Boolean, val monitored: Boolean, val sizeOnDisk: Long,
    val path: String, val poster: String?, val fanart: String?, val rating: Double?,
    val quality: String?, val videoCodec: String?, val dynamicRange: String?, val audio: String?,
    val audioLangs: String?, val subs: String?, val fileName: String?, val added: String?,
    val isAvailable: Boolean, val status: String, val qualityProfileId: Int, val tmdbId: Int,
    val raw: JsonObject,
)

data class QueueItem(
    val movieId: Int?, val seriesId: Int?, val episodeId: Int?, val title: String,
    val size: Long, val sizeLeft: Long, val status: String, val timeLeft: String?, val trackedState: String?,
) {
    val progress: Float get() = if (size > 0) ((size - sizeLeft).toFloat() / size).coerceIn(0f, 1f) else 0f
}

data class Release(
    val guid: String, val title: String, val size: Long, val indexer: String, val indexerId: Int,
    val seeders: Int?, val leechers: Int?, val ageHours: Double?, val quality: String,
    val languages: String, val score: Int, val rejected: Boolean, val rejections: List<String>,
    val protocol: String, val qualityWeight: Int,
)

data class SeasonInfo(val number: Int, val monitored: Boolean, val have: Int, val count: Int, val total: Int)

data class Series(
    val id: Int, val title: String, val year: Int, val network: String, val status: String,
    val overview: String, val poster: String?, val fanart: String?, val seasons: List<SeasonInfo>,
    val have: Int, val count: Int, val total: Int, val sizeOnDisk: Long, val nextAiring: String?,
    val monitored: Boolean, val rating: Double?, val raw: JsonObject,
    val tmdbId: Int = 0,
)

data class Episode(
    val id: Int, val season: Int, val number: Int, val title: String, val airDateUtc: String?,
    val hasFile: Boolean, val monitored: Boolean, val fileId: Int,
)

data class EpisodeFile(val id: Int, val quality: String, val size: Long)

data class CalendarItem(val title: String, val sub: String, val dateUtc: String?, val poster: String?, val isMovie: Boolean)

data class DiskInfo(val path: String, val free: Long, val total: Long)

data class HistoryItem(val event: String, val date: String?, val source: String, val indexer: String?)

data class LookupResult(
    val title: String, val year: Int, val overview: String, val poster: String?,
    val inLibrary: Boolean, val libraryId: Int?, val raw: JsonObject,
    val tmdbId: Int = 0,
    /** Seerr media status: 2 pending, 3 processing, 4 partially available, 5 available, 6 blacklisted. */
    val seerrStatus: Int? = null,
)

/** A movie or series card from Seerr's discover/TMDB endpoints. */
data class DiscoverItem(
    val tmdbId: Int, val tv: Boolean, val title: String, val year: Int, val poster: String?, val backdrop: String?,
    val rating: Double?, val overview: String,
    /** Seerr media status (2 pending … 6 blacklisted), null = not requested. */
    val status: Int?,
    /** Radarr/Sonarr id, when Seerr knows it. */
    val arrId: Int?,
)

data class DiscoverPage(val items: List<DiscoverItem>, val totalPages: Int)
data class WatchProvider(val id: Int, val name: String, val logo: String?)

/** A Discover slider as configured in Seerr (Settings › Discover). [type] follows Seerr's DiscoverSliderType. */
data class SeerrSlider(val id: Int, val type: Int, val enabled: Boolean, val title: String?, val data: String?)
data class CastMember(val id: Int, val name: String, val role: String?, val photo: String?)
data class SeasonEntry(val number: Int, val name: String, val episodes: Int, val year: String?, val status: Int?)

data class SeerrDetail(
    val item: DiscoverItem, val tagline: String?, val genres: List<String>, val runtime: Int?, val seasons: Int?,
    val network: String?, val releaseDate: String?, val cast: List<CastMember>, val trailer: String?,
    val providers: List<WatchProvider>,
    val directors: List<CastMember> = emptyList(),
    val seasonList: List<SeasonEntry> = emptyList(),
    /** Plex / Jellyfin link of the available title. */
    val mediaUrl: String? = null,
)

/** Default Radarr/Sonarr server configured in Seerr, with its profiles and folders. */
data class SeerrTarget(
    val serverId: Int, val serverName: String, val profiles: List<Profile>, val roots: List<RootFolder>,
    val defProfile: Int?, val defRoot: String?,
)

data class Profile(val id: Int, val name: String)
data class RootFolder(val path: String, val free: Long?)

data class Torrent(
    val hash: String, val name: String, val size: Long, val progress: Float, val dlSpeed: Long,
    val upSpeed: Long, val eta: Long, val state: String, val seeds: Int, val seedsTotal: Int,
    val leechs: Int, val leechsTotal: Int, val ratio: Double, val category: String, val addedOn: Long,
    val savePath: String,
) {
    val paused get() = state.startsWith("paused") || state.startsWith("stopped")
    val seeding get() = state in setOf("uploading", "stalledUP", "queuedUP", "forcedUP", "checkingUP")
    val downloading get() = state in setOf("downloading", "forcedDL", "metaDL", "forcedMetaDL", "stalledDL", "checkingDL", "queuedDL", "allocating")
    val errored get() = state == "error" || state == "missingFiles"
}

data class QbitData(
    val dl: Long, val up: Long, val ratio: Double?, val freeSpace: Long?, val altSpeed: Boolean,
    val torrents: List<Torrent>,
)

data class IndexerHealth(val enabled: Int, val failing: Int)

data class SearchResult(
    val guid: String, val title: String, val size: Long, val indexer: String, val indexerId: Int,
    val seeders: Int?, val leechers: Int?, val publishDate: String?, val categories: String,
)

data class ServiceStatus(
    val type: ServiceType, val configured: Boolean, val ok: Boolean, val version: String?,
    val pingMs: Long?, val error: String?,
)
