package com.kona.mediadownloader.core

data class ByteRange(val start: Long, val end: Long?) {
    fun header(): String = if (end != null) "bytes=$start-$end" else "bytes=$start-"
}

object RangePlanner {
    /**
     * Next range to request. Returns null when everything has been downloaded.
     * [chunkSize] == null → one request covering the remainder.
     */
    fun nextRange(position: Long, total: Long?, chunkSize: Long?): ByteRange? {
        require(position >= 0) { "position must be >= 0" }
        if (total != null && position >= total) return null
        val lastByte = total?.minus(1)
        val end = when {
            chunkSize != null && lastByte != null -> minOf(position + chunkSize - 1, lastByte)
            chunkSize != null -> position + chunkSize - 1
            lastByte != null -> lastByte
            else -> null
        }
        return ByteRange(position, end)
    }

    /** Parses "bytes 0-0/12345" → 12345 (null when unknown or "*"). */
    fun totalFromContentRange(header: String?): Long? =
        header?.substringAfterLast('/')?.trim()?.toLongOrNull()
}
