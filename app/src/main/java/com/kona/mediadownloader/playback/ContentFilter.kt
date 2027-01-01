package com.kona.mediadownloader.playback

import java.util.Locale

/**
 * Keeps the station libraries in line with the owner's content policy: religious radio / TV channels
 * of other faiths (Christian, Jewish, Hindu, Buddhist, Sikh and similar) and Shia religious channels are
 * left out. General, news, music and Sunni Islamic (Quran, etc.) channels stay.
 *
 * Matching is on the station name and tags, by keyword. Short or ambiguous words are matched as whole
 * words only, so ordinary names that merely contain them are kept.
 */
object ContentFilter {
    /** Matched anywhere in the lower-cased text. */
    private val substrings = listOf(
        // Christian
        "christ", "jesus", "church", "gospel", "bible", "catholic", "evangel", "orthodox", "coptic", "copte",
        "pentecost", "baptist", "methodist", "lutheran", "adventist", "messiah", "maranatha", "hallelujah", "alleluia",
        "worship", "ewtn", "trinity broadcasting", "god tv", "godtv", "daystar", "3abn", "hillsong", "sat-7", "sat7",
        "noursat", "nour sat", "telelumiere", "télé lumière", "aghapy", "agapy", "ctv coptic", "alkarma", "al karma",
        "me sat", "miracle channel", "angel tv", "salvation army", "vatican", "pope", "radio maria", "radio vaticana",
        "cristo", "cristian", "cristã", "iglesia", "igreja", "evangél", "católic", "chrétien", "chretien", "eglise",
        "église", "kirche", "christlich", "jezus", "chiesa", "cattolic", "missionar", "apostol", "santo rosario",
        // Jewish
        "jewish", "judaism", "judaica", "torah", "kosher", "chabad", "yeshiva", "rabbi", "synagog", "hebrew bible",
        // Hindu / Sikh / Buddhist / other faiths
        "hindu", "bhakti", "bhajan", "krishna", "shiva", "iskcon", "aastha", "sanskar", "satsang", "vedic", "vedanta",
        "ramayan", "mahabharat", "sadhna", "shraddha", "ishwar", "devotional", "bhagwat", "bhagavad",
        "gurbani", "sikh", "simran", "buddh", "dharma", "dhamma", "sangha", "taois", "shinto",
        "scientolog", "jehovah", "mormon", "bahá'í", "bahai",
        // Shia religious channels
        "shia", "shiite", "shi'a", "ahlulbayt", "ahl ul bayt", "ahl-ul-bayt", "ahl al-bayt", "ahlebeyt", "kawthar",
        "karbala", "kerbala", "husseini", "hussaini", "husaini", "imam hussein", "imam hussain", "imam husain",
        "imam reza", "imam ali tv", "thaqalayn", "thaqlain", "fadak", "al-maaref", "almaaref", "al-manar", "almanar",
        "zahraa", "al-zahra", "alzahra", "najaf", "abbas tv", "al-abbas", "alabbas", "irib quran", "hadi tv",
        // Arabic
        "مسيح", "يسوع", "كنيس", "إنجيل", "انجيل", "الكتاب المقدس", "قبطي", "أقباط", "اقباط", "نورسات", "سات 7", "سات7",
        "أغابي", "اغابي", "الكرمة", "الكرازة", "يهود", "توراة", "شيع", "الكوثر", "كربلاء", "الحسيني",
        "الزهراء", "أهل البيت", "اهل البيت", "آل البيت", "المنار", "فدك", "الثقلين", "النجف",
        "الإمام علي", "الامام علي", "الإمام الحسين", "الامام الحسين",
    )

    /** Matched only as whole words. */
    private val words = listOf(
        "jain", "jainism", "hope channel", "praise", "tbn", "cbn", "logos tv", "shalom", "zion", "sri ram",
        "hussein", "husain", "hussain", "zahra", "ali tv",
    )

    private val wordRegex: Regex by lazy {
        Regex("(?<![\\p{L}\\p{N}])(" + words.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])")
    }

    /** True when a station with this name and tags should be left out. */
    fun blocked(name: String?, tags: String? = null): Boolean {
        val text = listOfNotNull(name, tags).joinToString(" ").lowercase(Locale.ROOT)
        if (text.isBlank()) return false
        if (substrings.any { text.contains(it) }) return true
        return wordRegex.containsMatchIn(text)
    }

    fun stations(list: List<Station>): List<Station> = list.filterNot { blocked(it.name, it.tags) }

    fun directory(list: List<DirectoryStation>): List<DirectoryStation> = list.filterNot { blocked(it.name, it.tags) }
}
