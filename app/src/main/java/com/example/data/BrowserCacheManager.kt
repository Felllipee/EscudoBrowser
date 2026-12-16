package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.WebView
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File
import java.util.Locale

object BrowserCacheManager {

    @Volatile
    private var initialized = false

    fun ensureImageCacheConfigured(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            val imageLoader = ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.25)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(appContext.cacheDir, "escudo_image_cache"))
                        .maxSizeBytes(150L * 1024 * 1024)
                        .build()
                }
                .respectCacheHeaders(false)
                .crossfade(true)
                .build()
            Coil.setImageLoader(imageLoader)
            initialized = true
        }
    }

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun calculateCacheSizeBytes(context: Context): Long {
        return directorySizeBytes(context.cacheDir)
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", mb)
            else -> String.format(Locale.forLanguageTag("pt-BR"), "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAllCaches(context: Context, activeWebView: WebView?) {
        try {
            activeWebView?.clearCache(true)
        } catch (_: Exception) {
        }
        try {
            val loader = Coil.imageLoader(context.applicationContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        } catch (_: Exception) {
        }
        try {
            val imageCacheDir = File(context.cacheDir, "escudo_image_cache")
            if (imageCacheDir.exists()) {
                imageCacheDir.deleteRecursively()
            }
            val webCacheDir = File(context.cacheDir, "WebView")
            if (webCacheDir.exists()) {
                webCacheDir.deleteRecursively()
            }
        } catch (_: Exception) {
        }
    }

    private fun directorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        val files = dir.listFiles() ?: return 0L
        for (file in files) {
            total += if (file.isDirectory) directorySizeBytes(file) else file.length()
        }
        return total
    }
}
