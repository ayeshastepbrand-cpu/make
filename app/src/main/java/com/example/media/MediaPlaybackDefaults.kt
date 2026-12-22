package com.example.media

import android.content.Context
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.example.data.StreamQuality

/**
 * Shared Media3 / ExoPlayer tuning for Android TV and mobile playback:
 * - Adaptive bitrate switching via [DefaultTrackSelector] + [AdaptiveTrackSelection.Factory]
 *   backed by a real-time [DefaultBandwidthMeter].
 * - Metered-network data-saving caps (720p / 2.5 Mbps when quality is AUTO on metered networks)
 *   and physical viewport capping so streams never download wasted pixels.
 * - Tuned buffer settings (15s min, 30s max, 1.5s startup buffer, 3s rebuffer) for snappy
 *   startup and smooth playback with minimal over-fetching.
 * - Prefers hardware-accelerated H.265 (HEVC) when supported on the device, with H.264 (AVC)
 *   priority on older devices and automatic decoder fallback.
 */
object MediaPlaybackDefaults {
    const val MIN_BUFFER_MS = 10_000
    const val MAX_BUFFER_MS = 28_000
    const val BUFFER_FOR_PLAYBACK_MS = 450
    const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 1_200
    const val BACK_BUFFER_MS = 4_000

    const val METERED_AUTO_MAX_WIDTH = 1280
    const val METERED_AUTO_MAX_HEIGHT = 720
    const val METERED_AUTO_MAX_BITRATE = 1_800_000

    private val hevcHardwareSupported: Boolean by lazy {
        detectHardwareDecoder(MimeTypes.VIDEO_H265)
    }

    fun preferredVideoMimeTypes(): Array<String> =
        if (hevcHardwareSupported) {
            arrayOf(MimeTypes.VIDEO_H265, MimeTypes.VIDEO_H264)
        } else {
            arrayOf(MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265)
        }

    fun isNetworkMetered(context: Context): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        cm?.isActiveNetworkMetered == true
    } catch (_: Exception) {
        false
    }

    @OptIn(UnstableApi::class)
    fun createTunedLoadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(BACK_BUFFER_MS, false)
            .build()

    @OptIn(UnstableApi::class)
    fun createOptimizedExoPlayer(
        context: Context,
        mediaSourceFactory: MediaSource.Factory,
        loadControl: DefaultLoadControl = createTunedLoadControl(),
    ): ExoPlayer {
        val appContext = context.applicationContext
        val bandwidthMeter = DefaultBandwidthMeter.getSingletonInstance(appContext)
        // Upgrade smoothly, downgrade quickly on weak connections to prevent buffering stalls.
        val adaptiveTrackSelectionFactory = AdaptiveTrackSelection.Factory(
            /* minDurationForQualityIncreaseMs = */ 10_000,
            /* maxDurationForQualityDecreaseMs = */ 4_000,
            /* minDurationToRetainAfterDiscardMs = */ 8_000,
            /* bandwidthFraction = */ 0.70f,
        )
        val trackSelector = DefaultTrackSelector(appContext, adaptiveTrackSelectionFactory).apply {
            parameters = buildUponParameters()
                .setPreferredVideoMimeTypes(*preferredVideoMimeTypes())
                .setViewportSizeToPhysicalDisplaySize(appContext, true)
                .setForceHighestSupportedBitrate(false)
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .build()
        }
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        applyQualityAndNetworkConstraints(
            context = appContext,
            exoPlayer = player,
            streamQuality = StreamQuality.AUTO,
            isMeteredNetwork = isNetworkMetered(appContext),
        )
        return player
    }

    @OptIn(UnstableApi::class)
    fun applyQualityAndNetworkConstraints(
        context: Context,
        exoPlayer: ExoPlayer,
        streamQuality: StreamQuality,
        isMeteredNetwork: Boolean = isNetworkMetered(context),
    ) {
        val appContext = context.applicationContext
        val effectiveMaxWidth: Int
        val effectiveMaxHeight: Int
        val effectiveMaxBitrate: Int

        when {
            streamQuality == StreamQuality.DATA_SAVER -> {
                effectiveMaxWidth = streamQuality.maxWidth
                effectiveMaxHeight = streamQuality.maxHeight
                effectiveMaxBitrate = streamQuality.maxBitrate
            }
            streamQuality == StreamQuality.AUTO && isMeteredNetwork -> {
                // Save data automatically on cellular / metered connections while keeping crisp 720p.
                effectiveMaxWidth = METERED_AUTO_MAX_WIDTH
                effectiveMaxHeight = METERED_AUTO_MAX_HEIGHT
                effectiveMaxBitrate = METERED_AUTO_MAX_BITRATE
            }
            else -> {
                effectiveMaxWidth = streamQuality.maxWidth
                effectiveMaxHeight = streamQuality.maxHeight
                effectiveMaxBitrate = streamQuality.maxBitrate
            }
        }

        val selector = exoPlayer.trackSelector as? DefaultTrackSelector
        if (selector != null) {
            selector.parameters = selector.buildUponParameters()
                .setPreferredVideoMimeTypes(*preferredVideoMimeTypes())
                .setViewportSizeToPhysicalDisplaySize(appContext, true)
                .setMaxVideoSize(effectiveMaxWidth, effectiveMaxHeight)
                .setMaxVideoBitrate(effectiveMaxBitrate)
                .setForceHighestSupportedBitrate(false)
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .build()
        } else {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setPreferredVideoMimeTypes(*preferredVideoMimeTypes())
                .setViewportSizeToPhysicalDisplaySize(appContext, true)
                .setMaxVideoSize(effectiveMaxWidth, effectiveMaxHeight)
                .setMaxVideoBitrate(effectiveMaxBitrate)
                .build()
        }
    }

    private fun detectHardwareDecoder(mimeType: String): Boolean = try {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        list.codecInfos.any { info ->
            if (info.isEncoder) return@any false
            val supportsMime = info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
            if (!supportsMime) return@any false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
            } else {
                val lowerName = info.name.lowercase()
                !lowerName.startsWith("omx.google.") && !lowerName.startsWith("c2.android.")
            }
        }
    } catch (_: Exception) {
        false
    }
}

/**
 * Observes whether the device's active network is metered (cellular, hotspot, or data-capped Wi-Fi)
 * so players can adjust adaptive bitrate constraints immediately on network transitions.
 */
@Composable
fun rememberIsMeteredNetwork(): Boolean {
    val context = LocalContext.current
    var isMetered by remember(context) { mutableStateOf(MediaPlaybackDefaults.isNetworkMetered(context)) }

    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) return@DisposableEffect onDispose {}

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isMetered = MediaPlaybackDefaults.isNetworkMetered(context)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                isMetered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }

            override fun onLost(network: Network) {
                isMetered = MediaPlaybackDefaults.isNetworkMetered(context)
            }
        }

        val registered = try {
            cm.registerDefaultNetworkCallback(callback)
            true
        } catch (_: Exception) {
            false
        }

        onDispose {
            if (registered) {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                    // Ignore if already unregistered by the system.
                }
            }
        }
    }

    return isMetered
}
