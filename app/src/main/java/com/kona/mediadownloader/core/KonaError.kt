package com.kona.mediadownloader.core

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class ErrorCode {
    INVALID_URL, UNSUPPORTED_PLATFORM, PRIVATE_CONTENT, AUTH_REQUIRED, REGION_RESTRICTED,
    NETWORK, HTTP_403, HTTP_404, HTTP_429, EXPIRED_URL, EXTRACTION_FAILED, UNSUPPORTED_STREAM,
    INTERRUPTED, VERIFICATION_FAILED, STORAGE, LOCAL_MEDIA, UNKNOWN
}

/** Typed failure used everywhere in the app. [code] is mapped to a localized message in the UI. */
open class KonaError(val code: ErrorCode, message: String, cause: Throwable? = null) :
    Exception(message, cause) {
    /** True when re-extracting the media (fresh stream URLs) may fix the problem. */
    val isExpiredLike: Boolean get() = code == ErrorCode.EXPIRED_URL || code == ErrorCode.HTTP_403
}

object ErrorMapper {
    fun fromHttp(status: Int, url: String? = null): KonaError = when (status) {
        401 -> KonaError(ErrorCode.AUTH_REQUIRED, "HTTP 401 for ${redact(url)}")
        403 -> KonaError(ErrorCode.HTTP_403, "HTTP 403 for ${redact(url)}")
        404 -> KonaError(ErrorCode.HTTP_404, "HTTP 404 for ${redact(url)}")
        410 -> KonaError(ErrorCode.EXPIRED_URL, "HTTP 410 for ${redact(url)}")
        429 -> KonaError(ErrorCode.HTTP_429, "HTTP 429 for ${redact(url)}")
        451 -> KonaError(ErrorCode.REGION_RESTRICTED, "HTTP 451 for ${redact(url)}")
        else -> KonaError(ErrorCode.NETWORK, "HTTP $status for ${redact(url)}")
    }

    /** Strips the query string so signed URLs / tokens never reach logs or the UI. */
    fun redact(url: String?): String = url?.substringBefore('?')?.take(120) ?: "?"

    fun fromThrowable(t: Throwable): KonaError {
        if (t is KonaError) return t
        val name = t.javaClass.simpleName
        val msg = t.message ?: name
        return when {
            name == "AgeRestrictedContentException" || name == "SignInConfirmNotBotException" ||
                name == "PaidContentException" || name == "YoutubeMusicPremiumContentException" ||
                name == "SoundCloudGoPlusContentException" ->
                KonaError(ErrorCode.AUTH_REQUIRED, msg, t)
            name == "PrivateContentException" || name == "AccountTerminatedException" ->
                KonaError(ErrorCode.PRIVATE_CONTENT, msg, t)
            name == "GeographicRestrictionException" || name == "UnsupportedContentInCountryException" ->
                KonaError(ErrorCode.REGION_RESTRICTED, msg, t)
            name == "ReCaptchaException" -> KonaError(ErrorCode.HTTP_429, msg, t)
            name == "ContentNotSupportedException" -> KonaError(ErrorCode.UNSUPPORTED_STREAM, msg, t)
            name == "HttpResponseException" -> {
                val code = runCatching { t.javaClass.getMethod("getResponseCode").invoke(t) as Int }.getOrNull()
                if (code != null) fromHttp(code) else KonaError(ErrorCode.NETWORK, msg, t)
            }
            t is IOException && (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space left", ignoreCase = true)) ->
                KonaError(ErrorCode.STORAGE, "Device storage full: $msg", t)
            t is UnknownHostException || t is SocketTimeoutException || t is IOException ->
                KonaError(ErrorCode.NETWORK, msg, t)
            else -> KonaError(ErrorCode.EXTRACTION_FAILED, msg, t)
        }
    }
}
