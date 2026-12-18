package com.flightlog.aviation.data.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.domain.AviationGeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Opt-in disk-backed Web-Mercator tile cache supporting pre-flight corridor tile prefetching.
 * Never makes any network calls unless the user explicitly enables online tiles.
 * When offline (Airplane Mode), serves cached tiles seamlessly or lets the Natural Earth vector
 * planet map render crisply with zero errors.
 */
class MapTileCacheManager(context: Context) {
    private val cacheRoot = File(context.cacheDir, "flight_map_tiles").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val inFlightKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val failedUntilMs = ConcurrentHashMap<String, Long>()
    private val _cacheVersion = MutableStateFlow(0)
    val cacheVersion: StateFlow<Int> = _cacheVersion.asStateFlow()

    fun isFetchSuppressed(source: MapTileSource, z: Int, x: Int, y: Int): Boolean {
        val key = "${source.name}_${z}_${x}_${y}"
        if (inFlightKeys.contains(key)) return true
        val until = failedUntilMs[key] ?: return false
        return System.currentTimeMillis() < until
    }

    fun getCachedBitmap(source: MapTileSource, z: Int, x: Int, y: Int): Bitmap? {
        if (source == MapTileSource.OFFLINE_VECTOR) return null
        val key = "${source.name}_${z}_${x}_${y}"
        memoryCache.get(key)?.let { return it }
        val file = tileFile(source, z, x, y)
        if (!file.exists()) return null
        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath)?.also { bmp ->
                memoryCache.put(key, bmp)
            }
        }.getOrNull()
    }

    suspend fun fetchTileIfAllowed(
        source: MapTileSource,
        z: Int,
        x: Int,
        y: Int,
        allowNetwork: Boolean,
        forceRetry: Boolean = false
    ): Bitmap? {
        if (source == MapTileSource.OFFLINE_VECTOR) return null
        getCachedBitmap(source, z, x, y)?.let { return it }
        if (!allowNetwork) return null
        val template = source.tileUrlTemplate ?: return null
        val key = "${source.name}_${z}_${x}_${y}"
        val now = System.currentTimeMillis()
        if (forceRetry) {
            failedUntilMs.remove(key)
        } else if ((failedUntilMs[key] ?: 0L) > now) {
            return null
        }
        if (!inFlightKeys.add(key)) return null
        return withContext(Dispatchers.IO) {
            try {
                val bmp = runCatching {
                    val urlStr = template
                        .replace("{z}", z.toString())
                        .replace("{x}", x.toString())
                        .replace("{y}", y.toString())
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6_000
                        readTimeout = 8_000
                        setRequestProperty("User-Agent", "FlightLog-Android/1.1 (+https://github.com/viktors1982/FlightLog)")
                    }
                    try {
                        if (conn.responseCode == 200) {
                            val bytes = conn.inputStream.use { it.readBytes() }
                            val file = tileFile(source, z, x, y)
                            file.parentFile?.mkdirs()
                            file.writeBytes(bytes)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { decoded ->
                                memoryCache.put(key, decoded)
                            }
                        } else {
                            null
                        }
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
                if (bmp == null) {
                    // Back off failed/offline tile fetches for 45s to avoid network/battery storms
                    failedUntilMs[key] = System.currentTimeMillis() + 45_000L
                } else {
                    failedUntilMs.remove(key)
                }
                bmp
            } finally {
                inFlightKeys.remove(key)
            }
        }
    }

    /** Pre-flight corridor tile downloader: caches Z2..Z5 tiles strictly along the Great Circle route */
    suspend fun prefetchRouteCorridor(
        source: MapTileSource,
        origin: Airport,
        destination: Airport,
        onProgress: (downloaded: Int, total: Int) -> Unit = { _, _ -> }
    ): Int {
        if (source == MapTileSource.OFFLINE_VECTOR) return 0
        val arc = AviationGeoMath.sampleGreatCircleArc(origin.lat, origin.lon, destination.lat, destination.lon, 40)
        val targets = LinkedHashSet<Triple<Int, Int, Int>>()
        for (z in 2..5) {
            val n = 1 shl z
            for (pt in arc) {
                val (tx, ty) = latLonToTile(pt.lat, pt.lon, z)
                for (dx in -1..1) {
                    for (dy in -1..1) {
                        val nx = ((tx + dx) % n + n) % n
                        val ny = (ty + dy).coerceIn(0, n - 1)
                        targets.add(Triple(z, nx, ny))
                    }
                }
            }
        }
        val capped = targets.take(140)
        var done = 0
        var downloaded = 0
        for ((z, x, y) in capped) {
            if (fetchTileIfAllowed(source, z, x, y, allowNetwork = true, forceRetry = true) != null) {
                downloaded++
            }
            done++
            onProgress(done, capped.size)
        }
        if (downloaded > 0) {
            _cacheVersion.value++
        }
        return downloaded
    }

    fun getCacheSizeBytes(): Long = cacheRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clearCache() {
        memoryCache.evictAll()
        failedUntilMs.clear()
        cacheRoot.deleteRecursively()
        cacheRoot.mkdirs()
        _cacheVersion.value++
    }

    private fun tileFile(source: MapTileSource, z: Int, x: Int, y: Int): File =
        File(cacheRoot, "${source.name}/$z/$x/$y.png")

    companion object {
        fun latLonToTile(latDeg: Double, lonDeg: Double, zoom: Int): Pair<Int, Int> {
            val n = 2.0.pow(zoom)
            val latRad = AviationGeoMath.toRad(latDeg.coerceIn(-85.0511, 85.0511))
            val x = floor((lonDeg + 180.0) / 360.0 * n).toInt().coerceIn(0, n.toInt() - 1)
            val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, n.toInt() - 1)
            return x to y
        }
    }
}
