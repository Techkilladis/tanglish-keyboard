package org.futo.inputmethod.latin.inputlogic

/**
 * Conservative autocorrect policy so Tanglish tokens and Learned Words are never silently
 * overwritten by English guesses on Space, while uncertain corrections remain as Candidates
 * on the suggestion strip.
 */
object ConservativeAutocorrectPolicy {
    const val CONSERVATIVE_THRESHOLD = 0.45f
    const val AMBIGUITY_RATIO_THRESHOLD = 0.90f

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

    @JvmStatic
    fun revertTargetOrNull(typedWord: String?, committedWord: String?): String? =
        if (canRevertAutoCorrection(typedWord, committedWord)) typedWord else null
}
