package com.kona.mediadownloader.core

enum class Platform(val displayName: String, val hosts: List<String>) {
    YOUTUBE("YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com")),
    SOUNDCLOUD("SoundCloud", listOf("soundcloud.com", "snd.sc")),
    TWITTER("X (Twitter)", listOf("x.com", "twitter.com", "t.co")),
    FACEBOOK("Facebook", listOf("facebook.com", "fb.watch", "fb.com")),
    TIKTOK("TikTok", listOf("tiktok.com")),
    INSTAGRAM("Instagram", listOf("instagram.com", "instagr.am")),
    DIRECT("Web", emptyList());

    companion object {
        fun detect(host: String): Platform {
            val h = host.lowercase().removePrefix("www.")
            return entries.firstOrNull { p -> p.hosts.any { h == it || h.endsWith(".$it") } } ?: DIRECT
        }
    }
}
