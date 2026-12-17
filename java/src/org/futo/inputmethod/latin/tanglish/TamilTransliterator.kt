package org.futo.inputmethod.latin.tanglish

/**
 * Forgiving phonetic rule generator that converts Latin Tanglish input
 * into ranked Tamil script candidates using bounded beam search.
 */
class TamilTransliterator(
    private val beamWidth: Int = DEFAULT_BEAM_WIDTH
) {
    data class TransliterationCandidate(
        val tamil: String,
        val penalty: Int
    )

    private data class BeamState(
        val text: String,
        val penalty: Int
    )

    private data class RuleMatch(
        val consumedLength: Int,
        val variants: List<Pair<String, Int>>
    )

    fun transliterate(input: String, maxCandidates: Int = DEFAULT_MAX_CANDIDATES): List<String> {
        return transliterateWithPenalties(input, maxCandidates).map { it.tamil }
    }

    fun transliterateWithPenalties(
        input: String,
        maxCandidates: Int = DEFAULT_MAX_CANDIDATES
    ): List<TransliterationCandidate> {
        val cleaned = input.trim().filter { it.isLetter() }
        if (cleaned.isEmpty() || maxCandidates <= 0) return emptyList()

        var states = listOf(BeamState("", 0))
        var index = 0
        val length = cleaned.length

        while (index < length) {
            val consonantMatch = matchConsonant(cleaned, index)
            if (consonantMatch != null) {
                val afterConsonant = index + consonantMatch.consumedLength
                val vowelMatch = if (afterConsonant < length) matchVowelSign(cleaned, afterConsonant) else null

                val nextStates = ArrayList<BeamState>(states.size * 4)
                if (vowelMatch != null) {
                    val isWordEnd = (afterConsonant + vowelMatch.consumedLength) == length
                    for (state in states) {
                        for ((cons, consPen) in consonantMatch.variants) {
                            for ((sign, vowelPen) in vowelMatch.variants) {
                                nextStates.add(
                                    BeamState(
                                        text = state.text + cons + sign,
                                        penalty = state.penalty + consPen + vowelPen
                                    )
                                )
                            }
                            // Forgiving final long-a for words like amma -> அம்மா, appa -> அப்பா
                            if (isWordEnd && vowelMatch.consumedLength == 1 &&
                                (cleaned[afterConsonant] == 'a' || cleaned[afterConsonant] == 'A')
                            ) {
                                nextStates.add(
                                    BeamState(
                                        text = state.text + cons + "\u0BBE",
                                        penalty = state.penalty + consPen + 2
                                    )
                                )
                            }
                        }
                    }
                    index = afterConsonant + vowelMatch.consumedLength
                } else {
                    for (state in states) {
                        for ((cons, consPen) in consonantMatch.variants) {
                            nextStates.add(
                                BeamState(
                                    text = state.text + cons + PULLI,
                                    penalty = state.penalty + consPen
                                )
                            )
                        }
                    }
                    index = afterConsonant
                }
                states = pruneBeam(nextStates)
                continue
            }

            val indepVowelMatch = matchIndependentVowel(cleaned, index)
            if (indepVowelMatch != null) {
                val nextStates = ArrayList<BeamState>(states.size * 2)
                for (state in states) {
                    for ((vowel, pen) in indepVowelMatch.variants) {
                        nextStates.add(BeamState(state.text + vowel, state.penalty + pen))
                    }
                }
                states = pruneBeam(nextStates)
                index += indepVowelMatch.consumedLength
                continue
            }

            // Fallback: advance one character unchanged if unmapped
            index += 1
        }

        val bestByWord = LinkedHashMap<String, Int>()
        for (state in states) {
            val existing = bestByWord[state.text]
            if (existing == null || state.penalty < existing) {
                bestByWord[state.text] = state.penalty
            }
        }
        return bestByWord.entries
            .sortedBy { it.value }
            .take(maxCandidates)
            .map { TransliterationCandidate(it.key, it.value) }
    }

    private fun pruneBeam(candidates: List<BeamState>): List<BeamState> {
        val dedup = HashMap<String, BeamState>(candidates.size)
        for (c in candidates) {
            val prev = dedup[c.text]
            if (prev == null || c.penalty < prev.penalty) {
                dedup[c.text] = c
            }
        }
        return dedup.values.sortedBy { it.penalty }.take(beamWidth)
    }

    private fun matchConsonant(s: String, idx: Int): RuleMatch? {
        val rem = s.length - idx
        val lower3 = if (rem >= 3) s.substring(idx, idx + 3).lowercase() else ""
        val lower2 = if (rem >= 2) s.substring(idx, idx + 2).lowercase() else ""
        val c0 = s[idx]
        val l0 = c0.lowercaseChar()

        // 3-char clusters
        when (lower3) {
            "ksh" -> return RuleMatch(3, listOf("\u0B95\u0BCD\u0BB7" to 0))
            "ndr", "ntr" -> return RuleMatch(3, listOf("\u0BA9\u0BCD\u0BB1" to 0, "\u0BA8\u0BCD\u0BA4\u0BCD\u0BB0" to 3))
            "ngk", "nkk" -> return RuleMatch(3, listOf("\u0B99\u0BCD\u0B95" to 0))
            "chc" -> return RuleMatch(3, listOf("\u0B9A\u0BCD\u0B9A" to 0))
        }

        // 2-char clusters
        when (lower2) {
            "ng" -> {
                val nextIsVowel = rem > 2 && isVowelChar(s[idx + 2])
                return if (nextIsVowel) {
                    RuleMatch(2, listOf("\u0B99\u0BCD\u0B95" to 0, "\u0B99" to 3))
                } else {
                    RuleMatch(2, listOf("\u0B99" to 0))
                }
            }
            "nj" -> return RuleMatch(2, listOf("\u0B9E\u0BCD\u0B9A" to 0, "\u0B9E" to 3))
            "ny", "gn" -> return RuleMatch(2, listOf("\u0B9E" to 0))
            "zh" -> return RuleMatch(2, listOf("\u0BB4" to 0))
            "th" -> return RuleMatch(2, listOf("\u0BA4" to 0, "\u0BA4\u0BCD\u0BA4" to 3))
            "dh" -> return RuleMatch(2, listOf("\u0BA4" to 0, "\u0B9F" to 3))
            "nd" -> return RuleMatch(2, listOf("\u0BA8\u0BCD\u0BA4" to 0, "\u0BA3\u0BCD\u0B9F" to 1, "\u0BA9\u0BCD\u0BB1" to 3))
            "nt" -> return RuleMatch(2, listOf("\u0BA8\u0BCD\u0BA4" to 0, "\u0BA3\u0BCD\u0B9F" to 1))
            "mb", "mp" -> return RuleMatch(2, listOf("\u0BAE\u0BCD\u0BAA" to 0))
            "sh" -> return RuleMatch(2, listOf("\u0BB7" to 0, "\u0BB6" to 2))
            "ch" -> return RuleMatch(2, listOf("\u0B9A" to 0, "\u0B9A\u0BCD\u0B9A" to 3))
            "tr" -> return RuleMatch(2, listOf("\u0BB1\u0BCD\u0BB1" to 0, "\u0BA4\u0BCD\u0BB0" to 2))
            "kk", "gg" -> return RuleMatch(2, listOf("\u0B95\u0BCD\u0B95" to 0, "\u0B95" to 3))
            "pp", "bb" -> return RuleMatch(2, listOf("\u0BAA\u0BCD\u0BAA" to 0, "\u0BAA" to 3))
            "tt" -> return RuleMatch(2, listOf("\u0B9F\u0BCD\u0B9F" to 0, "\u0BA4\u0BCD\u0BA4" to 1))
            "dd" -> return RuleMatch(2, listOf("\u0B9F\u0BCD\u0B9F" to 0))
            "mm" -> return RuleMatch(2, listOf("\u0BAE\u0BCD\u0BAE" to 0, "\u0BAE" to 3))
            "nn" -> return RuleMatch(2, listOf("\u0BA9\u0BCD\u0BA9" to 0, "\u0BA3\u0BCD\u0BA3" to 1))
            "ll" -> return RuleMatch(2, listOf("\u0BB2\u0BCD\u0BB2" to 0, "\u0BB3\u0BCD\u0BB3" to 1))
            "rr" -> return RuleMatch(2, listOf("\u0BB1\u0BCD\u0BB1" to 0, "\u0BB0\u0BCD\u0BB0" to 2))
            "ss" -> return RuleMatch(2, listOf("\u0B9A\u0BCD\u0B9A" to 0, "\u0BB8" to 2))
            "vv", "ww" -> return RuleMatch(2, listOf("\u0BB5\u0BCD\u0BB5" to 0))
            "yy" -> return RuleMatch(2, listOf("\u0BAF\u0BCD\u0BAF" to 0))
        }

        // Case-sensitive Tamil disambiguation conventions
        when (c0) {
            'N' -> return RuleMatch(1, listOf("\u0BA3" to 0, "\u0BA9" to 2))
            'L' -> return RuleMatch(1, listOf("\u0BB3" to 0, "\u0BB4" to 2))
            'R' -> return RuleMatch(1, listOf("\u0BB1" to 0, "\u0BB0" to 2))
            'S' -> return RuleMatch(1, listOf("\u0BB8" to 0, "\u0BB7" to 2))
            'T' -> return RuleMatch(1, listOf("\u0B9F" to 0, "\u0BA4" to 2))
        }

        // Single consonant
        return when (l0) {
            'k', 'g', 'c' -> RuleMatch(1, listOf("\u0B95" to 0, "\u0B95\u0BCD\u0B95" to 2))
            's' -> RuleMatch(1, listOf("\u0B9A" to 0, "\u0BB8" to 2))
            'j' -> RuleMatch(1, listOf("\u0B9C" to 0))
            't', 'd' -> RuleMatch(1, listOf("\u0B9F" to 0, "\u0BA4" to 1))
            'n' -> if (idx == 0) {
                RuleMatch(1, listOf("\u0BA8" to 0, "\u0BA3" to 2, "\u0BA9" to 3))
            } else {
                RuleMatch(1, listOf("\u0BA9" to 0, "\u0BA3" to 1, "\u0BA8" to 2))
            }
            'p', 'b', 'f' -> RuleMatch(1, listOf("\u0BAA" to 0, "\u0BAA\u0BCD\u0BAA" to 2))
            'm' -> RuleMatch(1, listOf("\u0BAE" to 0))
            'y' -> RuleMatch(1, listOf("\u0BAF" to 0))
            'r' -> RuleMatch(1, listOf("\u0BB0" to 0, "\u0BB1" to 1))
            'l' -> RuleMatch(1, listOf("\u0BB2" to 0, "\u0BB3" to 1, "\u0BB4" to 2))
            'v', 'w' -> RuleMatch(1, listOf("\u0BB5" to 0))
            'z' -> RuleMatch(1, listOf("\u0BB4" to 0))
            'h' -> RuleMatch(1, listOf("\u0BB9" to 0))
            'x' -> RuleMatch(1, listOf("\u0B95\u0BCD\u0BB7" to 0))
            'q' -> RuleMatch(1, listOf("\u0B83" to 0))
            else -> null
        }
    }

    private fun matchVowelSign(s: String, idx: Int): RuleMatch? {
        val rem = s.length - idx
        val lower2 = if (rem >= 2) s.substring(idx, idx + 2).lowercase() else ""
        val c0 = s[idx]

        when (lower2) {
            "aa" -> return RuleMatch(2, listOf("\u0BBE" to 0))
            "ii" -> return RuleMatch(2, listOf("\u0BC0" to 0))
            "ee" -> return RuleMatch(2, listOf("\u0BC0" to 0, "\u0BC7" to 1))
            "uu" -> return RuleMatch(2, listOf("\u0BC2" to 0))
            "oo" -> return RuleMatch(2, listOf("\u0BC2" to 0, "\u0BCB" to 1))
            "ae" -> return RuleMatch(2, listOf("\u0BC7" to 0))
            "ai" -> return RuleMatch(2, listOf("\u0BC8" to 0))
            "oa" -> return RuleMatch(2, listOf("\u0BCB" to 0))
            "au", "ou", "ow" -> return RuleMatch(2, listOf("\u0BCC" to 0))
        }

        return when (c0) {
            'A' -> RuleMatch(1, listOf("\u0BBE" to 0))
            'I' -> RuleMatch(1, listOf("\u0BC0" to 0))
            'U' -> RuleMatch(1, listOf("\u0BC2" to 0))
            'E' -> RuleMatch(1, listOf("\u0BC7" to 0))
            'O' -> RuleMatch(1, listOf("\u0BCB" to 0))
            'a' -> RuleMatch(1, listOf("" to 0, "\u0BBE" to 3))
            'i' -> RuleMatch(1, listOf("\u0BBF" to 0, "\u0BC0" to 2))
            'u' -> RuleMatch(1, listOf("\u0BC1" to 0, "\u0BC2" to 2))
            'e' -> RuleMatch(1, listOf("\u0BC6" to 0, "\u0BC7" to 2))
            'o' -> RuleMatch(1, listOf("\u0BCA" to 0, "\u0BCB" to 2))
            else -> null
        }
    }

    private fun matchIndependentVowel(s: String, idx: Int): RuleMatch? {
        val rem = s.length - idx
        val lower2 = if (rem >= 2) s.substring(idx, idx + 2).lowercase() else ""
        val c0 = s[idx]

        when (lower2) {
            "aa" -> return RuleMatch(2, listOf("\u0B86" to 0))
            "ii" -> return RuleMatch(2, listOf("\u0B88" to 0))
            "ee" -> return RuleMatch(2, listOf("\u0B8F" to 0, "\u0B88" to 1))
            "uu" -> return RuleMatch(2, listOf("\u0B8A" to 0))
            "oo" -> return RuleMatch(2, listOf("\u0B93" to 0, "\u0B8A" to 1))
            "ae" -> return RuleMatch(2, listOf("\u0B8F" to 0))
            "ai" -> return RuleMatch(2, listOf("\u0B90" to 0))
            "oa" -> return RuleMatch(2, listOf("\u0B93" to 0))
            "au", "ou", "ow" -> return RuleMatch(2, listOf("\u0B94" to 0))
        }

        return when (c0) {
            'A' -> RuleMatch(1, listOf("\u0B86" to 0))
            'I' -> return RuleMatch(1, listOf("\u0B88" to 0))
            'U' -> return RuleMatch(1, listOf("\u0B8A" to 0))
            'E' -> return RuleMatch(1, listOf("\u0B8F" to 0))
            'O' -> return RuleMatch(1, listOf("\u0B93" to 0))
            'a' -> RuleMatch(1, listOf("\u0B85" to 0, "\u0B86" to 3))
            'i' -> RuleMatch(1, listOf("\u0B87" to 0, "\u0B88" to 2))
            'u' -> RuleMatch(1, listOf("\u0B89" to 0, "\u0B8A" to 2))
            'e' -> RuleMatch(1, listOf("\u0B8E" to 0, "\u0B8F" to 2))
            'o' -> RuleMatch(1, listOf("\u0B92" to 0, "\u0B93" to 2))
            else -> null
        }
    }

    private fun isVowelChar(ch: Char): Boolean {
        return when (ch.lowercaseChar()) {
            'a', 'e', 'i', 'o', 'u' -> true
            else -> false
        }
    }

    companion object {
        private const val PULLI = "\u0BCD"
        const val DEFAULT_BEAM_WIDTH = 32
        const val DEFAULT_MAX_CANDIDATES = 8
    }
}
