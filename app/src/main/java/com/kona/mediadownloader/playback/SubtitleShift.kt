package com.kona.mediadownloader.playback

import java.util.Locale

/** Moves and stretches the times of an SRT or VTT subtitle file (subtitle synchronisation). */
object SubtitleShift {
    private val TIME = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})([,.])(\d{1,3})""")
    private val ASS = Regex("""^(Dialogue:\s*[^,]*,)(\d+:\d{2}:\d{2}\.\d{2}),(\d+:\d{2}:\d{2}\.\d{2}),""")

    /** [delayMs] > 0 shows the text later; [speed] is VLC's subtitle speed factor (1 = unchanged). */
    fun shift(text: String, delayMs: Long, speed: Float = 1f): String {
        val k = if (speed > 0f) speed else 1f
        fun move(ms: Long) = ((ms / k).toLong() + delayMs).coerceAtLeast(0L)
        return text.lineSequence().joinToString("\n") { line ->
            val ass = ASS.find(line)
            when {
                line.contains("-->") -> TIME.replace(line) { m ->
                    val (h, mi, s, sep, frac) = m.destructured
                    val ms = (h.ifEmpty { "0" }.toLong() * 3600 + mi.toLong() * 60 + s.toLong()) * 1000 + frac.padEnd(3, '0').toLong()
                    val n = move(ms)
                    String.format(Locale.US, "%02d:%02d:%02d%s%03d", n / 3_600_000, n / 60_000 % 60, n / 1000 % 60, sep, n % 1000)
                }
                ass != null -> {
                    fun t(v: String): String {
                        val (h, mi, rest) = v.split(":")
                        val ms = h.toLong() * 3_600_000 + mi.toLong() * 60_000 + (rest.toDouble() * 1000).toLong()
                        val n = move(ms)
                        return String.format(Locale.US, "%d:%02d:%02d.%02d", n / 3_600_000, n / 60_000 % 60, n / 1000 % 60, n % 1000 / 10)
                    }
                    ass.groupValues[1] + t(ass.groupValues[2]) + "," + t(ass.groupValues[3]) + "," + line.substring(ass.range.last + 1)
                }
                else -> line
            }
        }
    }
}
