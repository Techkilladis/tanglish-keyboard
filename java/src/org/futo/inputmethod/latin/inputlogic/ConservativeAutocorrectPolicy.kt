package org.futo.inputmethod.latin.inputlogic

/**
 * Conservative autocorrect policy so Tanglish tokens and Learned Words are never silently
 * overwritten by English guesses on Space, while uncertain corrections remain as Candidates
 * on the suggestion strip.
 */
object ConservativeAutocorrectPolicy {
    const val CONSERVATIVE_THRESHOLD = 0.62f
    const val AMBIGUITY_RATIO_THRESHOLD = 0.90f

    private val NON_TANGLISH_ONSETS = listOf("wr", "kn", "wh", "ps", "pt", "qu")
    private val NON_TANGLISH_ENDINGS = listOf("eh", "oh", "uh", "dn", "ht", "bt", "ct")
    private val VALID_TANGLISH_3_CLUSTERS = setOf(
        "ndr", "ntr", "ngk", "nkk", "chc", "ksh", "nth", "ndh", "mbl", "mpl", "str"
    )

    @JvmStatic
    fun isPlausibleTanglishWord(word: String): Boolean {
        val lower = word.lowercase()
        if (lower.length < 3) return false
        var hasVowel = false
        for (i in lower.indices) {
            val ch = lower[i]
            if (ch !in 'a'..'z') return false
            if (ch == 'q' || ch == 'x') return false
            if (ch == 'c' && (i + 1 >= lower.length || lower[i + 1] != 'h')) return false
            if (ch in "aeiou") hasVowel = true
        }
        if (!hasVowel) return false
        if (NON_TANGLISH_ONSETS.any { lower.startsWith(it) }) return false
        if (NON_TANGLISH_ENDINGS.any { lower.endsWith(it) }) return false

        // Reject 3+ consonant runs that are not known Tamil clusters
        var consonantRun = 0
        for (i in lower.indices) {
            if (lower[i] !in "aeiouy") {
                consonantRun++
                if (consonantRun >= 3) {
                    val cluster = lower.substring(i - 2, i + 1)
                    if (cluster !in VALID_TANGLISH_3_CLUSTERS) return false
                }
            } else {
                consonantRun = 0
            }
        }
        return true
    }

    @JvmStatic
    fun shouldAutoCorrect(
        typedWord: String,
        isCorrectionEnabled: Boolean,
        isKnownOrLearnedWord: Boolean,
        isLearnedOrStagedWord: Boolean,
        topSuggestionWord: String?,
        topSuggestionScore: Int,
        isTopSuggestionWhitelist: Boolean,
        isTopSuggestionShortcut: Boolean,
        isTopSuggestionAllowedBySpaceFilter: Boolean,
        runnerUpScore: Int?,
        normalizedScore: Float,
        baseThreshold: Float
    ): Boolean {
        if (!isCorrectionEnabled || typedWord.isEmpty() || topSuggestionWord == null) {
            return false
        }
        if (isLearnedOrStagedWord || isTopSuggestionShortcut || topSuggestionWord == typedWord) {
            return false
        }
        if (isTopSuggestionWhitelist) {
            return true
        }
        if (isKnownOrLearnedWord || !isTopSuggestionAllowedBySpaceFilter) {
            return false
        }
        if (isPlausibleTanglishWord(typedWord)) {
            return false
        }
        if (runnerUpScore != null && topSuggestionScore > 0 &&
            runnerUpScore.toFloat() / topSuggestionScore.toFloat() >= AMBIGUITY_RATIO_THRESHOLD
        ) {
            return false
        }
        val effectiveThreshold = maxOf(baseThreshold, CONSERVATIVE_THRESHOLD)
        return normalizedScore >= effectiveThreshold
    }

    @JvmStatic
    fun resolveCommitWord(
        typedWord: String,
        autoCorrectionWord: String?,
        willAutoCorrect: Boolean
    ): String = if (willAutoCorrect && !autoCorrectionWord.isNullOrEmpty()) {
        autoCorrectionWord
    } else {
        typedWord
    }

    @JvmStatic
    fun canRevertAutoCorrection(typedWord: String?, committedWord: String?): Boolean =
        !committedWord.isNullOrEmpty() && typedWord != null && typedWord != committedWord
}
