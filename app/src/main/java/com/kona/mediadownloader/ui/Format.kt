package com.kona.mediadownloader.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kona.mediadownloader.R
import com.kona.mediadownloader.core.ErrorCode
import java.util.Locale

fun formatBytes(b: Long): String {
    if (b < 0) return "?"
    val u = arrayOf("B", "KB", "MB", "GB")
    var v = b.toDouble(); var i = 0
    while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
    return if (i == 0) "${b} B" else String.format(Locale.US, "%.1f %s", v, u[i])
}

/** Keeps numbers + units (e.g. "115.5 MB • 1080p") in reading order inside Arabic text. */
fun ltr(s: String): String = "\u2066$s\u2069"

/** Remaining time ("3:12 left" style, numbers only) when size and speed are known. */
fun formatEta(total: Long, done: Long, bps: Long): String? {
    if (total <= 0 || bps <= 0 || done >= total) return null
    val sec = (total - done) / bps
    if (sec > 24 * 3600) return null
    return "~" + (formatDuration(sec.coerceAtLeast(1)) ?: return null)
}

/** Display name for a stored platform id ("YOUTUBE" -> "YouTube"). */
fun platformName(stored: String): String =
    runCatching { com.kona.mediadownloader.core.Platform.valueOf(stored).displayName }.getOrDefault(stored)

fun formatSpeed(bps: Long) = if (bps <= 0) "" else "${formatBytes(bps)}/s"

fun formatDuration(sec: Long?): String? {
    if (sec == null || sec <= 0) return null
    val h = sec / 3600; val m = sec % 3600 / 60; val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

/** Localized message resource for an error code (usable outside Compose, e.g. in notifications). */
fun errorRes(code: ErrorCode): Int = when (code) {
    ErrorCode.INVALID_URL -> R.string.err_invalid_url
    ErrorCode.UNSUPPORTED_PLATFORM -> R.string.err_unsupported_platform
    ErrorCode.PRIVATE_CONTENT -> R.string.err_private
    ErrorCode.AUTH_REQUIRED -> R.string.err_auth
    ErrorCode.REGION_RESTRICTED -> R.string.err_region
    ErrorCode.NETWORK -> R.string.err_network
    ErrorCode.HTTP_403 -> R.string.err_403
    ErrorCode.HTTP_404 -> R.string.err_404
    ErrorCode.HTTP_429 -> R.string.err_429
    ErrorCode.EXPIRED_URL -> R.string.err_expired
    ErrorCode.EXTRACTION_FAILED -> R.string.err_extraction
    ErrorCode.UNSUPPORTED_STREAM -> R.string.err_unsupported_stream
    ErrorCode.INTERRUPTED -> R.string.err_interrupted
    ErrorCode.VERIFICATION_FAILED -> R.string.err_verification
    ErrorCode.STORAGE -> R.string.err_storage
    ErrorCode.LOCAL_MEDIA -> R.string.err_local
    ErrorCode.UNKNOWN -> R.string.err_unknown
}

/** Short headline for an error screen, matching the actual cause. */
fun errorTitleRes(code: ErrorCode): Int = when (code) {
    ErrorCode.NETWORK, ErrorCode.INTERRUPTED -> R.string.err_title_network
    ErrorCode.HTTP_404, ErrorCode.PRIVATE_CONTENT, ErrorCode.AUTH_REQUIRED, ErrorCode.REGION_RESTRICTED -> R.string.err_title_unavailable
    ErrorCode.INVALID_URL, ErrorCode.UNSUPPORTED_PLATFORM -> R.string.err_title_link
    ErrorCode.UNSUPPORTED_STREAM -> R.string.err_title_format
    else -> R.string.err_title_generic
}

@Composable
fun errorText(code: ErrorCode, detail: String?): String {
    val base = stringResource(errorRes(code))
    val showDetail = code in setOf(
        ErrorCode.EXTRACTION_FAILED, ErrorCode.UNSUPPORTED_STREAM, ErrorCode.AUTH_REQUIRED,
        ErrorCode.STORAGE, ErrorCode.VERIFICATION_FAILED, ErrorCode.UNKNOWN, ErrorCode.HTTP_403,
    )
    return if (showDetail && !detail.isNullOrBlank()) base + "\n" + stringResource(R.string.err_details, detail.take(200)) else base
}
