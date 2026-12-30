package space.wanderstories.ridgeline.domain

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import space.wanderstories.ridgeline.BuildConfig
import space.wanderstories.ridgeline.data.MapLayerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlin.math.pow

data class TileKey(
    val layer: MapLayerType,
    val z: Int,
    val x: Int,
    val y: Int
) {
    val cacheKey: String get() = "${layer.name}_${z}_${x}_${y}"
}

class TopoTileManager(context: Context) {

    private val cacheRoot = File(context.applicationContext.cacheDir, "topo_tiles").apply {
        mkdirs()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // In-memory LRU cache holding ~96 decoded 256x256 map tiles
    private val memoryCache = object : LruCache<String, ImageBitmap>(96) {}

    fun getFromMemory(key: TileKey): ImageBitmap? = memoryCache.get(key.cacheKey)

    fun tileUrl(key: TileKey): String? {
        return when (key.layer) {
            MapLayerType.OPEN_TOPO -> {
                val sub = when ((key.x + key.y) % 3) {
                    0 -> "a"
                    1 -> "b"
                    else -> "c"
                }
                "https://$sub.tile.opentopomap.org/${key.z}/${key.x}/${key.y}.png"
            }
            MapLayerType.USGS_TOPO -> {
                "https://basemap.nationalmap.gov/arcgis/rest/services/USGSTopo/MapServer/tile/${key.z}/${key.y}/${key.x}"
            }
            MapLayerType.OSM_STANDARD -> {
                "https://tile.openstreetmap.org/${key.z}/${key.x}/${key.y}.png"
            }
            MapLayerType.OFFLINE_CONTOUR -> null
        }
    }

    private fun tileFile(key: TileKey): File {
        val dir = File(cacheRoot, "${key.layer.name}/${key.z}")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${key.x}_${key.y}.tile")
    }

    suspend fun loadTile(key: TileKey): ImageBitmap? {
        if (key.layer == MapLayerType.OFFLINE_CONTOUR) return null
        memoryCache.get(key.cacheKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            val file = tileFile(key)
            if (file.exists() && file.length() > 100L) {
                val decoded = BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                if (decoded != null) {
                    memoryCache.put(key.cacheKey, decoded)
                    return@withContext decoded
                }
            }
            val url = tileUrl(key) ?: return@withContext null
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val bytes = response.body?.bytes() ?: return@withContext null
                    if (bytes.size < 100) return@withContext null
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                    runCatching { file.writeBytes(bytes) }
                    val img = bitmap.asImageBitmap()
                    memoryCache.put(key.cacheKey, img)
                    img
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Pre-downloads surrounding topographic tiles across zoom levels [minZoom..maxZoom]
     * around (centerLat, centerLon) so the region renders seamlessly offline.
     */
    suspend fun cacheOfflineRegion(
        layer: MapLayerType,
        centerLat: Double,
        centerLon: Double,
        minZoom: Int = 11,
        maxZoom: Int = 14,
        onProgress: (completed: Int, total: Int) -> Unit
    ): Int {
        if (!layer.allowsOfflineDownload) return 0
        val keys = mutableListOf<TileKey>()
        for (z in minZoom..maxZoom) {
            val maxTile = (2.0.pow(z).toInt() - 1).coerceAtLeast(0)
            val cx = floor(GeoMath.lonToTileX(centerLon, z.toDouble())).toInt()
            val cy = floor(GeoMath.latToTileY(centerLat, z.toDouble())).toInt()
            val radius = when (z) {
                minZoom -> 1
                maxZoom -> 2
                else -> 2
            }
            for (dx in -radius..radius) {
                for (dy in -radius..radius) {
                    val tx = (cx + dx).coerceIn(0, maxTile)
                    val ty = (cy + dy).coerceIn(0, maxTile)
                    keys.add(TileKey(layer, z, tx, ty))
                }
            }
        }
        val distinct = keys.distinct()
        var downloaded = 0
        distinct.forEachIndexed { idx, key ->
            val img = loadTile(key)
            if (img != null) downloaded++
            onProgress(idx + 1, distinct.size)
        }
        return downloaded
    }

    suspend fun getCacheStats(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var count = 0
        var bytes = 0L
        cacheRoot.walkTopDown().forEach { f ->
            if (f.isFile && f.name.endsWith(".tile")) {
                count++
                bytes += f.length()
            }
        }
        Pair(count, bytes)
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        cacheRoot.deleteRecursively()
        cacheRoot.mkdirs()
    }

    private companion object {
        // Tile providers block clients they cannot identify, so name the app and where to find us.
        const val USER_AGENT =
            "Ridgeline/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID}; +https://github.com/Luen/Ridgeline)"
    }
}
