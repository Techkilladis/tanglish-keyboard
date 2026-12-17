package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.Dictionary
import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import org.futo.inputmethod.latin.uix.ScriptMode

/**
 * Applies Transliteration Mode Tamil candidate generation, ranking, and Literal Fallback
 * to suggestion strip candidate lists.
 */
class TransliterationSuggestionBuilder(
    private val engine: TamilTransliterationEngine
) {
    data class StripCandidate(
        val word: String,
        val score: Int,
        val isLiteralFallback: Boolean
    )

    data class StripBuildResult(
        val candidates: List<StripCandidate>,
        val isTransliterated: Boolean
    )

    fun buildStripCandidates(
        scriptMode: ScriptMode,
        typedWord: String,
        previousWord: String?,
        baseCandidates: List<String>,
        isBatchMode: Boolean,
        maxTotalCandidates: Int = DEFAULT_MAX_TOTAL_CANDIDATES
    ): StripBuildResult {
        if (scriptMode != ScriptMode.TRANSLITERATION || isBatchMode || typedWord.isEmpty()) {
            return StripBuildResult(
                candidates = baseCandidates.mapIndexed { index, word ->
                    StripCandidate(
                        word = word,
                        score = (DEFAULT_MAX_TOTAL_CANDIDATES - index).coerceAtLeast(1),
                        isLiteralFallback = false
                    )
                },
                isTransliterated = false
            )
        }

        if (!typedWord.any { it in 'A'..'Z' || it in 'a'..'z' }) {
            return StripBuildResult(
                candidates = baseCandidates.mapIndexed { index, word ->
                    StripCandidate(word = word, score = (DEFAULT_MAX_TOTAL_CANDIDATES - index).coerceAtLeast(1), isLiteralFallback = false)
                },
                isTransliterated = false
            )
        }

        val tamilLimit = (maxTotalCandidates - 1).coerceAtLeast(1)
        val result = engine.suggest(
            typedLatin = typedWord,
            previousWord = previousWord,
            maxTamilCandidates = tamilLimit
        )

        val strip = ArrayList<StripCandidate>(result.tamilCandidates.size + 1)
        strip.add(
            StripCandidate(
                word = result.literalFallback,
                score = SuggestedWordInfo.MAX_SCORE,
                isLiteralFallback = true
            )
        )
        for (tamilCandidate in result.tamilCandidates) {
            strip.add(
                StripCandidate(
                    word = tamilCandidate.word,
                    score = tamilCandidate.score,
                    isLiteralFallback = false
                )
            )
        }

        return StripBuildResult(candidates = strip, isTransliterated = true)
    }

    fun applyToSuggestedWords(
        suggestedWords: SuggestedWords,
        scriptMode: ScriptMode,
        previousWord: String?
    ): SuggestedWords {
        if (scriptMode != ScriptMode.TRANSLITERATION || suggestedWords.isPrediction) {
            return suggestedWords
        }
        val typedWordInfo = suggestedWords.mTypedWordInfo ?: return suggestedWords
        val typedWord = typedWordInfo.mWord
        if (typedWord.isNullOrEmpty()) return suggestedWords

        val isBatchMode = suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH ||
            suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_UPDATE_BATCH
        val baseWords = suggestedWords.mSuggestedWordInfoList.map { it.mWord }

        val stripResult = buildStripCandidates(
            scriptMode = scriptMode,
            typedWord = typedWord,
            previousWord = previousWord,
            baseCandidates = baseWords,
            isBatchMode = isBatchMode
        )
        if (!stripResult.isTransliterated) {
            return suggestedWords
        }

        val updatedList = ArrayList<SuggestedWordInfo>(stripResult.candidates.size)
        for (candidate in stripResult.candidates) {
            if (candidate.isLiteralFallback) {
                updatedList.add(typedWordInfo)
            } else {
                updatedList.add(
                    SuggestedWordInfo(
                        candidate.word,
                        previousWord.orEmpty(),
                        candidate.score,
                        SuggestedWordInfo.KIND_CORRECTION,
                        Dictionary.DICTIONARY_USER_TYPED,
                        SuggestedWordInfo.NOT_AN_INDEX,
                        SuggestedWordInfo.NOT_A_CONFIDENCE
                    )
                )
            }
        }

        return SuggestedWords(
            updatedList,
            suggestedWords.mRawSuggestions,
            typedWordInfo,
            suggestedWords.mTypedWordValid,
            false,
            suggestedWords.mIsObsoleteSuggestions,
            suggestedWords.mInputStyle,
            suggestedWords.mSequenceNumber
        )
    }

    companion object {
        const val DEFAULT_MAX_TOTAL_CANDIDATES = 5
    }
}
