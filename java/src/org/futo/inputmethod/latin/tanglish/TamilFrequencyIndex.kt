package org.futo.inputmethod.latin.tanglish

/**
 * Bundled offline Tamil word frequency index with forgiving phonetic-skeleton lookup.
 */
object TamilFrequencyIndex {
    data class Entry(
        val word: String,
        val frequency: Int,
        val fullSkeleton: String,
        val consonantSkeleton: String
    )

    private val entriesByWord = HashMap<String, Entry>(512)
    private val byFullSkeleton = HashMap<String, MutableList<Entry>>(512)
    private val byConsonantSkeleton = HashMap<String, MutableList<Entry>>(512)

    init {
        val rawEntries: List<Pair<String, Int>> = listOf(
            // Greetings & common conversational Tanglish/Tamil words
            "வணக்கம்" to 980,
            "நன்றி" to 960,
            "தமிழ்" to 950,
            "எப்படி" to 940,
            "இருக்கீங்க" to 920,
            "இருக்கிங்க" to 860,
            "நல்லா" to 930,
            "நல்ல" to 910,
            "ரொம்ப" to 925,
            "சரி" to 915,
            "இல்லை" to 910,
            "இல்ல" to 900,
            "ஆமா" to 905,
            "ஆமாம்" to 870,
            "என்ன" to 955,
            "வாங்க" to 890,
            "போங்க" to 880,
            "சொல்லுங்க" to 875,
            "சொல்லு" to 865,
            "பண்ணுங்க" to 850,
            "பண்ணுற" to 840,
            "பண்றேன்" to 835,
            "தெரியும்" to 885,
            "தெரியல" to 880,
            "தெரியாது" to 860,
            "வேணும்" to 895,
            "வேண்டும்" to 870,
            "வேண்டாம்" to 885,
            "கண்டிப்பா" to 875,
            "காலை" to 890,
            "மாலை" to 830,
            "இரவு" to 840,
            "இப்போ" to 895,
            "அப்போ" to 870,
            "இங்கே" to 860,
            "அங்கே" to 850,
            "எங்கே" to 875,
            "எங்க" to 865,
            "யார்" to 880,
            "ஏன்" to 885,
            "எப்போ" to 860,
            "எப்போது" to 820,
            "நான்" to 970,
            "நீ" to 945,
            "நீங்க" to 935,
            "நீங்கள்" to 890,
            "நாம்" to 860,
            "நாங்க" to 895,
            "நாங்கள்" to 850,
            "அவன்" to 865,
            "அவள்" to 860,
            "அவர்" to 855,
            "அவங்க" to 875,
            "அது" to 950,
            "இது" to 945,
            "இந்த" to 940,
            "அந்த" to 935,
            "எந்த" to 890,
            "எல்லாம்" to 900,
            "கொஞ்சம்" to 895,
            "நிறைய" to 885,
            "அதிகம்" to 810,
            "கம்மி" to 820,
            // Family & people
            "அம்மா" to 930,
            "அப்பா" to 925,
            "அண்ணா" to 895,
            "அக்கா" to 890,
            "தம்பி" to 885,
            "தங்கை" to 840,
            "மச்சான்" to 870,
            "நண்பா" to 860,
            "நண்பன்" to 830,
            "வீடு" to 875,
            "வேலை" to 880,
            "நேரம்" to 865,
            "நாள்" to 870,
            "இன்று" to 865,
            "நாளை" to 875,
            "நேற்று" to 830,
            // Actions & daily phrases
            "வரேன்" to 860,
            "வர்றேன்" to 855,
            "வந்தேன்" to 845,
            "வந்து" to 880,
            "போயிட்டு" to 855,
            "போறேன்" to 850,
            "முடிஞ்சிடுச்சா" to 830,
            "முடிஞ்சுதா" to 810,
            "சாப்டிங்களா" to 860,
            "சாப்பிட்டீங்களா" to 845,
            "சாப்பாடு" to 865,
            "தண்ணீர்" to 855,
            "தண்ணி" to 860,
            "பாரு" to 850,
            "பாருங்க" to 855,
            "கேளு" to 830,
            "கேளுங்க" to 835,
            "பேசு" to 835,
            "பேசுங்க" to 840,
            "படி" to 820,
            "எழுது" to 815,
            "கொடு" to 835,
            "கொடுங்க" to 840,
            "வாங்கு" to 820,
            "செய்" to 830,
            "நட" to 805,
            "நில்லு" to 810,
            "தூங்கு" to 825,
            // Disambiguation & common words
            "கலை" to 780,
            "களை" to 700,
            "மழை" to 850,
            "வெயில்" to 820,
            "காதல்" to 845,
            "அன்பு" to 850,
            "சந்தோஷம்" to 860,
            "கஷ்டம்" to 835,
            "முக்கியம்" to 845,
            "சின்ன" to 850,
            "பெரிய" to 855,
            "புதுசு" to 820,
            "பழசு" to 810,
            "மேலே" to 830,
            "கீழே" to 825,
            "உள்ளே" to 830,
            "வெளியே" to 825,
            "முன்னாடி" to 830,
            "பின்னாடி" to 825,
            "பாட்டு" to 840,
            "படம்" to 855,
            "ஊரு" to 835,
            "ஊர்" to 840,
            "பொங்கல்" to 830,
            "தீபாவளி" to 825,
            "சென்னை" to 850,
            "மதுரை" to 830,
            "கோயம்புத்தூர்" to 815,
            "திருச்சி" to 815,
            "மணி" to 845,
            "பணம்" to 850,
            "காசு" to 840,
            "வழி" to 835,
            "கண்" to 830,
            "கை" to 835,
            "மனம்" to 840,
            "உயிர்" to 835,
            "பூ" to 815,
            "மரம்" to 820,
            "நிலா" to 825,
            "சூரியன்" to 820,
            "வாழ்த்துக்கள்" to 865,
            "பிறந்தநாள்" to 850,
            "புத்தாண்டு" to 835,
            "கடவுள்" to 840,
            "கோவில்" to 835,
            "பள்ளி" to 825,
            "கல்லூரி" to 820,
            "புத்தகம்" to 830
        )

        for ((word, freq) in rawEntries) {
            val fullSkel = tamilSkeleton(word, includeMedialVowels = true)
            val consSkel = tamilSkeleton(word, includeMedialVowels = false)
            val entry = Entry(word, freq, fullSkel, consSkel)
            entriesByWord[word] = entry
            if (fullSkel.isNotEmpty()) {
                byFullSkeleton.getOrPut(fullSkel) { ArrayList() }.add(entry)
            }
            if (consSkel.isNotEmpty()) {
                byConsonantSkeleton.getOrPut(consSkel) { ArrayList() }.add(entry)
            }
        }
    }

    fun getFrequency(tamilWord: String): Int = entriesByWord[tamilWord]?.frequency ?: 0

    fun findMatchesForLatin(latinInput: String): List<Pair<Entry, Int>> {
        val cleaned = latinInput.trim().filter { it.isLetter() }
        if (cleaned.isEmpty()) return emptyList()

        val latinFull = latinSkeleton(cleaned, includeMedialVowels = true)
        val latinCons = latinSkeleton(cleaned, includeMedialVowels = false)

        val scored = HashMap<String, Pair<Entry, Int>>()

        for (entry in byFullSkeleton[latinFull].orEmpty()) {
            scored[entry.word] = entry to FULL_SKELETON_BONUS
        }
        for (entry in byConsonantSkeleton[latinCons].orEmpty()) {
            val existing = scored[entry.word]
            if (existing == null) {
                scored[entry.word] = entry to CONSONANT_SKELETON_BONUS
            }
        }

        // Prefix matches for partial typing (when input >= 3 chars)
        if (latinFull.length >= 3) {
            for ((skel, entries) in byFullSkeleton) {
                if (skel.startsWith(latinFull) && skel != latinFull) {
                    for (entry in entries) {
                        if (!scored.containsKey(entry.word)) {
                            scored[entry.word] = entry to PREFIX_MATCH_BONUS
                        }
                    }
                }
            }
        }

        return scored.values.sortedByDescending { it.first.frequency + it.second }
    }

    internal fun tamilSkeleton(tamilWord: String, includeMedialVowels: Boolean): String {
        val sb = StringBuilder(tamilWord.length)
        var lastChar = '\u0000'
        var isStart = true

        fun appendCollapsed(ch: Char) {
            if (ch != lastChar) {
                sb.append(ch)
                lastChar = ch
            }
        }

        for (ch in tamilWord) {
            when (ch) {
                '\u0BCD' -> continue // pulli
                '\u0B85', '\u0B86', '\u0BBE' -> if (isStart || includeMedialVowels) appendCollapsed('a')
                '\u0B87', '\u0B88', '\u0BBF', '\u0BC0' -> if (isStart || includeMedialVowels) appendCollapsed('i')
                '\u0B89', '\u0B8A', '\u0BC1', '\u0BC2' -> if (isStart || includeMedialVowels) appendCollapsed('u')
                '\u0B8E', '\u0B8F', '\u0BC6', '\u0BC7' -> if (isStart || includeMedialVowels) appendCollapsed('e')
                '\u0B90', '\u0BC8' -> {
                    if (isStart || includeMedialVowels) {
                        appendCollapsed('a')
                        appendCollapsed('i')
                    }
                }
                '\u0B92', '\u0B93', '\u0BCA', '\u0BCB' -> if (isStart || includeMedialVowels) appendCollapsed('o')
                '\u0B94', '\u0BCC' -> {
                    if (isStart || includeMedialVowels) {
                        appendCollapsed('a')
                        appendCollapsed('u')
                    }
                }
                '\u0B95' -> appendCollapsed('K')
                '\u0B99', '\u0B9E', '\u0BA3', '\u0BA8', '\u0BA9' -> appendCollapsed('N')
                '\u0B9A', '\u0BB6', '\u0BB7', '\u0BB8' -> appendCollapsed('S')
                '\u0B9C' -> appendCollapsed('J')
                '\u0B9F', '\u0BA4' -> appendCollapsed('T')
                '\u0BAA' -> appendCollapsed('P')
                '\u0BAE' -> appendCollapsed('M')
                '\u0BAF' -> appendCollapsed('Y')
                '\u0BB0', '\u0BB1' -> appendCollapsed('R')
                '\u0BB2', '\u0BB3', '\u0BB4' -> appendCollapsed('L')
                '\u0BB5' -> appendCollapsed('V')
                '\u0BB9' -> appendCollapsed('H')
            }
            isStart = false
        }
        return sb.toString()
    }

    internal fun latinSkeleton(latin: String, includeMedialVowels: Boolean): String {
        val lower = latin.lowercase()
        val sb = StringBuilder(lower.length)
        var lastChar = '\u0000'
        var i = 0

        fun appendCollapsed(ch: Char) {
            if (ch != lastChar) {
                sb.append(ch)
                lastChar = ch
            }
        }

        while (i < lower.length) {
            val isStart = (i == 0)
            val rem = lower.length - i
            val two = if (rem >= 2) lower.substring(i, i + 2) else ""
            when (two) {
                "ng" -> {
                    appendCollapsed('N')
                    if (i + 2 < lower.length && lower[i + 2] in "aeiou") {
                        appendCollapsed('K')
                    }
                    i += 2
                    continue
                }
                "nj" -> {
                    appendCollapsed('N')
                    appendCollapsed('S')
                    i += 2
                    continue
                }
                "ny", "gn" -> {
                    appendCollapsed('N')
                    i += 2
                    continue
                }
                "zh" -> {
                    appendCollapsed('L')
                    i += 2
                    continue
                }
                "th", "dh" -> {
                    appendCollapsed('T')
                    i += 2
                    continue
                }
                "sh" -> {
                    appendCollapsed('S')
                    i += 2
                    continue
                }
                "ch" -> {
                    appendCollapsed('S')
                    i += 2
                    continue
                }
                "ee" -> {
                    if (isStart || includeMedialVowels) appendCollapsed('i')
                    i += 2
                    continue
                }
                "oo" -> {
                    if (isStart || includeMedialVowels) appendCollapsed('u')
                    i += 2
                    continue
                }
                "ai" -> {
                    if (isStart || includeMedialVowels) {
                        appendCollapsed('a')
                        appendCollapsed('i')
                    }
                    i += 2
                    continue
                }
                "au", "ou", "ow" -> {
                    if (isStart || includeMedialVowels) {
                        appendCollapsed('a')
                        appendCollapsed('u')
                    }
                    i += 2
                    continue
                }
            }

            when (lower[i]) {
                'a' -> if (isStart || includeMedialVowels) appendCollapsed('a')
                'i' -> if (isStart || includeMedialVowels) appendCollapsed('i')
                'u' -> if (isStart || includeMedialVowels) appendCollapsed('u')
                'e' -> if (isStart || includeMedialVowels) appendCollapsed('e')
                'o' -> if (isStart || includeMedialVowels) appendCollapsed('o')
                'k', 'g', 'c' -> appendCollapsed('K')
                'n' -> appendCollapsed('N')
                's' -> appendCollapsed('S')
                'j' -> appendCollapsed('J')
                't', 'd' -> appendCollapsed('T')
                'p', 'b', 'f' -> appendCollapsed('P')
                'm' -> appendCollapsed('M')
                'y' -> appendCollapsed('Y')
                'r' -> appendCollapsed('R')
                'l', 'z' -> appendCollapsed('L')
                'v', 'w' -> appendCollapsed('V')
                'h' -> appendCollapsed('H')
            }
            i += 1
        }
        return sb.toString()
    }

    private const val FULL_SKELETON_BONUS = 400
    private const val CONSONANT_SKELETON_BONUS = 260
    private const val PREFIX_MATCH_BONUS = 120
}
