package com.example

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Custom Application configuring Coil's global ImageLoader for snappy native performance
 * without stalling the first Compose frame / SurfaceSyncGroup on startup:
 * - Lazy OkHttpClient lambda so TLS setup never runs on the main thread during launch
 * - Requests modern WebP/AVIF formats from remote CDNs for high quality and smaller downloads
 * - Hardware bitmaps on physical devices/TVs; software RGB_565/ARGB_8888 on emulators to avoid
 *   AHardwareBuffer / SurfaceSyncGroup frame-commit timeouts
 */
class MakeMyTVApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val useHardwareBitmaps = !isEmulator()
        return ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
                    .addInterceptor { chain ->
                        val request = chain.request().newBuilder()
                            .header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
                            .build()
                        chain.proceed(request)
                    }
                    .build()
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowHardware(useHardwareBitmaps)
            .allowRgb565(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }

    private fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val product = Build.PRODUCT.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return fingerprint.startsWith("generic") ||
            fingerprint.contains("vbox") ||
            fingerprint.contains("test-keys") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            product.contains("sdk") ||
            manufacturer.contains("genymotion")
    }
}
