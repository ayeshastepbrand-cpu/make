package com.example.player

import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.media3.common.AdOverlayInfo
import androidx.media3.common.AdViewProvider
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ima.ImaAdsLoader
import com.example.data.VideoAdConfig
import com.example.util.UrlSecurity
import com.google.ads.interactivemedia.v3.api.ImaSdkFactory
import java.util.Locale

private const val TAG = "VideoAdSupport"
const val MAX_AD_TAG_URL_LENGTH = 4000
const val MIN_MID_ROLL_INTERVAL_SEC = 30L
const val MAX_MID_ROLL_INTERVAL_SEC = 7200L
private const val MAX_SYNTHETIC_MID_ROLL_BREAKS = 6

/**
 * Official Google IMA public sample ad tags for admin verification only.
 */
object VideoAdSampleTags {
    const val VMAP_PRE_MID_POST =
        "https://pubads.g.doubleclick.net/gampad/ads?iu=/21775744923/external/vmap_ad_samples&sz=640x480&cust_params=sample_ar%3Dpremidpost&ciu_szs=300x250&gdfp_req=1&ad_rule=1&output=vmap&unviewed_position_start=1&env=vp&impl=s&cmsid=496&vid=short_onecue&correlator="

    const val PRE_ROLL_SKIPPABLE =
        "https://pubads.g.doubleclick.net/gampad/ads?iu=/21775744923/external/single_preroll_skippable&sz=640x480&ciu_szs=728x90%2C300x250&gdfp_req=1&output=vast&unviewed_position_start=1&env=vp&impl=s&correlator="
}

object VideoAdSupport {

    fun normalizeAdTagUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return UrlSecurity.normalizeHttpUrl(trimmed)
    }

    /**
     * Validates a VAST/VPAID/VMAP ad tag URL while tolerating standard ad-server
     * macro brackets (e.g. [CACHEBUSTING], [TIMESTAMP]) in the query string.
     */
    fun isValidAdTagUrl(raw: String?): Boolean {
        val normalized = normalizeAdTagUrl(raw) ?: return false
        if (normalized.length !in 8..MAX_AD_TAG_URL_LENGTH) return false
        if (normalized.contains("]]>")) return false
        if (normalized.any { it.isWhitespace() || it.isISOControl() }) return false
        val escapedForUri = normalized
            .replace("[", "%5B")
            .replace("]", "%5D")
            .replace("{", "%7B")
            .replace("}", "%7D")
            .replace("|", "%7C")
        return UrlSecurity.isSyntacticallySafeHttpUrl(escapedForUri, maxLen = MAX_AD_TAG_URL_LENGTH + 512)
    }

    /**
     * Resolves the effective ad tag URI for a playback session.
     * Always returns null when ads are disabled (Enable Ads = No) so ads are skipped cleanly.
     */
    fun buildAdTagUri(
        config: VideoAdConfig,
        isLive: Boolean,
    ): Uri? {
        if (!config.enabled || !config.hasAnyAdTag) return null
        if (isLive && !config.livePreRollEnabled) return null

        val vmap = normalizeAdTagUrl(config.vmapTagUrl)?.takeIf(::isValidAdTagUrl)
        val preRoll = normalizeAdTagUrl(config.preRollTagUrl)?.takeIf(::isValidAdTagUrl)

        if (isLive) {
            val liveTag = preRoll ?: vmap ?: return null
            return Uri.parse(liveTag)
        }

        if (vmap != null) {
            return Uri.parse(vmap)
        }

        val midRoll = normalizeAdTagUrl(config.midRollTagUrl)?.takeIf(::isValidAdTagUrl)
        val postRoll = normalizeAdTagUrl(config.postRollTagUrl)?.takeIf(::isValidAdTagUrl)

        if (preRoll == null && midRoll == null && postRoll == null) return null

        // Single pre-roll VAST tag needs no VMAP wrapper.
        if (preRoll != null && midRoll == null && postRoll == null) {
            return Uri.parse(preRoll)
        }

        val intervalSec = config.midRollIntervalSec.coerceIn(MIN_MID_ROLL_INTERVAL_SEC, MAX_MID_ROLL_INTERVAL_SEC)
        val vmapXml = buildVmapXml(
            preRollUrl = preRoll,
            midRollUrl = midRoll,
            postRollUrl = postRoll,
            midRollIntervalSec = intervalSec,
        )
        return encodeVmapDataUri(vmapXml)
    }

    @OptIn(UnstableApi::class)
    private fun encodeVmapDataUri(vmapXml: String): Uri =
        Util.getDataUriForString("application/xml", vmapXml)

    internal fun buildVmapXml(
        preRollUrl: String?,
        midRollUrl: String?,
        postRollUrl: String?,
        midRollIntervalSec: Long,
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.append("""<vmap:VMAP xmlns:vmap="http://www.iab.net/videosuite/vmap" version="1.0">""")

        if (preRollUrl != null) {
            sb.appendAdBreak(timeOffset = "start", breakId = "preroll", tagUrl = preRollUrl)
        }
        if (midRollUrl != null) {
            val interval = midRollIntervalSec.coerceIn(MIN_MID_ROLL_INTERVAL_SEC, MAX_MID_ROLL_INTERVAL_SEC)
            for (index in 1..MAX_SYNTHETIC_MID_ROLL_BREAKS) {
                val offset = formatTimeOffset(interval * index)
                sb.appendAdBreak(timeOffset = offset, breakId = "midroll-$index", tagUrl = midRollUrl)
            }
        }
        if (postRollUrl != null) {
            sb.appendAdBreak(timeOffset = "end", breakId = "postroll", tagUrl = postRollUrl)
        }

        sb.append("</vmap:VMAP>")
        return sb.toString()
    }

    private fun StringBuilder.appendAdBreak(timeOffset: String, breakId: String, tagUrl: String) {
        val safeUrl = tagUrl.replace("]]>", "%5D%5D%3E")
        append("""<vmap:AdBreak timeOffset="$timeOffset" breakType="linear" breakId="$breakId">""")
        append("""<vmap:AdSource id="$breakId-source" allowMultipleAds="true" followRedirects="true">""")
        append("""<vmap:AdTagURI templateType="vast3"><![CDATA[$safeUrl]]></vmap:AdTagURI>""")
        append("</vmap:AdSource>")
        append("</vmap:AdBreak>")
    }

    private fun formatTimeOffset(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun buildMediaItem(
        streamUrl: String,
        adsId: String,
        adTagUri: Uri?,
        mimeTypeHint: String? = null,
    ): ExoMediaItem {
        val builder = ExoMediaItem.Builder().setUri(streamUrl)
        if (!mimeTypeHint.isNullOrBlank()) {
            builder.setMimeType(mimeTypeHint)
        }
        if (adTagUri != null) {
            builder.setAdsConfiguration(
                ExoMediaItem.AdsConfiguration.Builder(adTagUri)
                    .setAdsId(adsId)
                    .build()
            )
        }
        return builder.build()
    }
}

/**
 * Lazily instantiates Google IMA's [ImaAdsLoader] only when an ad-enabled media item is prepared.
 * When ads are disabled, zero IMA SDK resources are initialized or requested.
 * Note: Google IMA SDK 3.35+ on Android supports VAST 2/3/4, VMAP, and SIMID creatives
 * (legacy JS VPAID was removed from the Android IMA SDK).
 */
@OptIn(UnstableApi::class)
class ManagedImaAdsLoader(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var loader: ImaAdsLoader? = null
    private var configuredInteractiveEnabled: Boolean? = null

    fun ensureReady(player: Player, interactiveAdsEnabled: Boolean): ImaAdsLoader {
        val existing = loader
        if (existing != null && configuredInteractiveEnabled == interactiveAdsEnabled) {
            existing.setPlayer(player)
            return existing
        }
        existing?.setPlayer(null)
        existing?.release()

        val settings = ImaSdkFactory.getInstance().createImaSdkSettings().apply {
            setAutoPlayAdBreaks(true)
            setPlayerType("MakeMyTV")
        }
        val builder = ImaAdsLoader.Builder(appContext)
            .setImaSdkSettings(settings)
            .setAdErrorListener { event ->
                Log.w(TAG, "IMA ad error (continuing playback): ${event.error?.message}")
            }
            .setAdEventListener { event ->
                Log.d(TAG, "IMA ad event: ${event.type}")
            }
        if (!interactiveAdsEnabled) {
            builder.setAdMediaMimeTypes(
                listOf(
                    MimeTypes.VIDEO_MP4,
                    MimeTypes.APPLICATION_M3U8,
                    MimeTypes.APPLICATION_MPD,
                    MimeTypes.VIDEO_WEBM,
                )
            )
        }
        val created = builder.build()
        created.setPlayer(player)
        loader = created
        configuredInteractiveEnabled = interactiveAdsEnabled
        return created
    }

    fun current(): ImaAdsLoader? = loader

    fun detachPlayer() {
        loader?.setPlayer(null)
    }

    fun release() {
        loader?.setPlayer(null)
        loader?.release()
        loader = null
        configuredInteractiveEnabled = null
    }
}

/**
 * Forwards [AdViewProvider] calls to whichever [androidx.media3.ui.PlayerView] is currently
 * active inside a pager, falling back to an attached [ViewGroup] so IMA never sees null.
 */
@OptIn(UnstableApi::class)
class DelegatingAdViewProvider(
    private val fallbackGroup: ViewGroup,
) : AdViewProvider {
    @Volatile
    var delegate: AdViewProvider? = null

    override fun getAdViewGroup(): ViewGroup = delegate?.adViewGroup ?: fallbackGroup

    override fun getAdOverlayInfos(): MutableList<AdOverlayInfo> =
        delegate?.adOverlayInfos?.toMutableList() ?: mutableListOf()
}
