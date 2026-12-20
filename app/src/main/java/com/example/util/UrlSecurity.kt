package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

private const val TAG = "UrlSecurity"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object UrlSecurity {

    private val blockedHosts = setOf(
        "localhost",
        "localhost.localdomain",
        "metadata.google.internal",
        "metadata",
        "169.254.169.254",
        "100.100.100.200",
        "0.0.0.0",
        "::1",
    )

    fun normalizeHttpUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (!trimmed.contains("://") && trimmed.contains(".")) {
            "https://$trimmed"
        } else {
            trimmed
        }
    }

    fun isSyntacticallySafeHttpUrl(raw: String, maxLen: Int = 2000): Boolean {
        val url = raw.trim()
        if (url.length !in 8..maxLen) return false
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
            if (host.isEmpty() || host.contains(" ")) return false
            if (host in blockedHosts || host.endsWith(".local") || host.endsWith(".internal")) {
                return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isHttpsUrl(raw: String): Boolean {
        val url = raw.trim().lowercase(Locale.US)
        return url.startsWith("https://") && isSyntacticallySafeHttpUrl(raw)
    }

    fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }
        val bytes = address.address
        if (address is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 100.64.0.0/10 (CGNAT / carrier internal)
            if (b0 == 100 && b1 in 64..127) return false
            // 0.0.0.0/8, 127.0.0.0/8, 169.254.0.0/16, 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
            if (b0 == 0 || b0 == 127 || b0 == 10) return false
            if (b0 == 169 && b1 == 254) return false
            if (b0 == 172 && b1 in 16..31) return false
            if (b0 == 192 && b1 == 168) return false
            // 240.0.0.0/4 reserved
            if (b0 >= 240) return false
        } else if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // fc00::/7 Unique local IPv6
            if ((b0 and 0xFE) == 0xFC) return false
        }
        return true
    }

    suspend fun isPublicResolvableUrl(raw: String): Boolean = withContext(Dispatchers.IO) {
        if (!isSyntacticallySafeHttpUrl(raw)) return@withContext false
        try {
            val host = URI(raw.trim()).host ?: return@withContext false
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.all { isPublicAddress(it) }
        } catch (e: Exception) {
            Log.w(TAG, "DNS resolution rejected for host: ${e.message}")
            false
        }
    }

    fun resolveRelativeUrl(baseUrl: String, candidate: String): String? {
        val cleaned = candidate.trim()
        if (cleaned.isEmpty()) return null
        return try {
            val resolved = if (cleaned.startsWith("//")) {
                "https:$cleaned"
            } else {
                URI(baseUrl).resolve(cleaned).toString()
            }
            if (isSyntacticallySafeHttpUrl(resolved)) resolved else null
        } catch (_: Exception) {
            null
        }
    }

    fun platformCompatibilityLabel(streamUrl: String): String {
        val lower = streamUrl.lowercase(Locale.US).substringBefore('?')
        return when {
            lower.endsWith(".m3u8") || lower.contains(".m3u8") -> "HLS • Android, iOS & Web"
            lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov") -> "MP4 • Android, iOS & Web"
            lower.endsWith(".mpd") -> "DASH • Android & Web"
            lower.endsWith(".webm") -> "WebM • Android & Web"
            else -> "Web Link • Opens on All"
        }
    }

    fun isDirectPlayableStream(streamUrl: String): Boolean {
        val lower = streamUrl.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return lower.endsWith(".m3u8") ||
            lower.endsWith(".mp4") ||
            lower.endsWith(".m4v") ||
            lower.endsWith(".mov") ||
            lower.endsWith(".webm") ||
            lower.endsWith(".mpd") ||
            lower.endsWith(".mkv") ||
            lower.endsWith(".ts")
    }

    fun openExternalUrl(context: Context, rawUrl: String) {
        if (!isSyntacticallySafeHttpUrl(rawUrl)) {
            Toast.makeText(context, "Invalid link address", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open URL", e)
            Toast.makeText(context, "No browser app found to open this link", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(context: Context, subject: String, text: String) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, "Share via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open share sheet", e)
        }
    }

    fun shareToWhatsApp(context: Context, text: String) {
        val packages = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in packages) {
            try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage(pkg)
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try next WhatsApp package or web fallback
            } catch (e: Exception) {
                Log.w(TAG, "WhatsApp share failed for $pkg", e)
            }
        }
        val webUrl = "https://wa.me/?text=${Uri.encode(text)}"
        openExternalUrl(context, webUrl)
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "Link copied to clipboard", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to copy to clipboard", e)
        }
    }
}
