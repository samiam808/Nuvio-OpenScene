package com.nuvio.app.features.player.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.net.Proxy
import java.util.Base64
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal val openSceneLibraryId = System.getenv("OPENSCENE_LIBRARY_ID")
    ?.takeIf { it.matches(Regex("[1-9][0-9]{0,9}")) }

/** Only resolve the exact local catalog item selected by the launcher. */
internal fun openSceneSource(url: String, id: String? = openSceneLibraryId,
                             path: String? = System.getenv("OPENSCENE_LIBRARY_FILE")): String {
    if (id == null || path == null || url != "http://127.0.0.1:8765/nuvio/$id/local.mkv") return url
    val file = File(path)
    return if (file.isAbsolute) file.toURI().toASCIIString() else url
}

private val sceneClient by lazy {
    OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
        .callTimeout(2, TimeUnit.SECONDS).build()
}

internal fun openSceneId(raw: String): String? = when {
    raw.matches(Regex("tt[0-9]{7,12}")) -> raw
    raw.matches(Regex("imdb:tt[0-9]{7,12}")) -> raw.substringAfter(':')
    raw.matches(Regex("tmdb:(movie:)?[1-9][0-9]{0,9}")) -> raw.substringAfterLast(':')
    else -> null
}

/** Optional local troubleshooting. Never record titles, IDs, account data or URLs. */
internal fun openSceneStatus(code: String, runtimeMs: Long) {
    if (System.getenv("OPENSCENE_DIAGNOSTICS") == "1") {
        runCatching { File("player-status.txt").writeText("$code runtimeMs=$runtimeMs") }
    }
}

internal fun fetchOpenScene(raw: String, runtimeMs: Long): String? = runCatching {
    openSceneStatus("INVALID_ID", runtimeMs)
    val id = openSceneId(raw) ?: return null
    if (runtimeMs <= 0) return null
    val runtime = runtimeMs / 1000.0
    val url = "http://127.0.0.1:8765/v1/movies/$id/timeline?duration=$runtime"
    val request = Request.Builder().url(url).build()
    openSceneStatus("REQUEST", runtimeMs)
    sceneClient.newCall(request).execute().use { response ->
        openSceneStatus("HTTP_${response.code}", runtimeMs)
        if (response.code != 200) return null
        val bytes = response.body?.byteStream()?.readNBytes(2_097_153) ?: return null
        if (!validOpenScene(bytes, id, runtime)) return null
        openSceneStatus("MATCH", runtimeMs)
        Base64.getEncoder().encodeToString(bytes)
    }
}.onFailure { openSceneStatus("UNAVAILABLE", runtimeMs) }.getOrNull()

internal fun validOpenScene(bytes: ByteArray, id: String, runtime: Double): Boolean = runCatching {
    if (bytes.size > 2_097_152) return false
    val doc = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
    val field = if (id.startsWith("tt")) "imdb" else "tmdb"
    val duration = doc["duration"]?.jsonPrimitive?.doubleOrNull ?: return false
    doc[field]?.jsonPrimitive?.content == id && doc["version"]?.jsonPrimitive?.longOrNull == 1L &&
        doc["offset"]?.jsonPrimitive?.doubleOrNull == 0.0 &&
        doc["source_duration"]?.jsonPrimitive?.doubleOrNull == duration &&
        duration > 0 && kotlin.math.abs(duration - runtime) < (if (duration >= 3600) 3 else 2) &&
        listOf("scenes", "songs", "people").all { doc[it] is kotlinx.serialization.json.JsonArray }
}.getOrDefault(false)

/** An explicit mapping keeps the library outside the media folder. Otherwise use a sibling sidecar. */
internal fun openSceneMetadata(
    source: String,
    mappedVideo: String? = System.getenv("OPENSCENE_VIDEO"),
    mappedJson: String? = System.getenv("OPENSCENE_JSON"),
): ByteArray? = runCatching {
    if (source.startsWith("//") || source.startsWith("\\\\")) return null
    val movie = File(source)
    if (!movie.isAbsolute) return null
    val sidecar = if (!mappedJson.isNullOrBlank() && !mappedVideo.isNullOrBlank() &&
        movie.toPath().normalize() == File(mappedVideo).toPath().normalize()
    ) File(mappedJson) else File(source + ".openscene.json")
    if (!Files.isRegularFile(sidecar.toPath(), LinkOption.NOFOLLOW_LINKS)) return null
    val maxBytes = 8 * 1024 * 1024
    val bytes = sidecar.inputStream().use { it.readNBytes(maxBytes + 1) }
    if (bytes.size > maxBytes) return null
    val doc = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
    if (doc["version"]?.jsonPrimitive?.longOrNull != 1L) return null
    val size = doc["source_bytes"]?.jsonPrimitive?.longOrNull
    if (size != null && size != movie.length()) return null
    bytes
}.getOrNull()
