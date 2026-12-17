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
        if (scriptMode != ScriptMode.TRANSLITERATION) {
            return unadjustedResult(baseCandidates)
        }

        if (isBatchMode) {
            return buildBatchStripCandidates(
                typedWord = typedWord,
                previousWord = previousWord,
                baseCandidates = baseCandidates,
                maxTotalCandidates = maxTotalCandidates
            )
        }

        if (typedWord.isEmpty() || !containsAsciiLetter(typedWord)) {
            return unadjustedResult(baseCandidates)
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

    private fun buildBatchStripCandidates(
        typedWord: String,
        previousWord: String?,
        baseCandidates: List<String>,
        maxTotalCandidates: Int
    ): StripBuildResult {
        val rawCandidates = if (baseCandidates.isNotEmpty()) baseCandidates else listOfNotNull(typedWord.takeIf { it.isNotEmpty() })
        val latinCandidates = rawCandidates.filter { containsAsciiLetter(it) }
        if (latinCandidates.isEmpty()) {
            return unadjustedResult(baseCandidates)
        }

        val literalFallback = latinCandidates.first()
        val tamilLimit = (maxTotalCandidates - 1).coerceAtLeast(1)
        val scoresByWord = LinkedHashMap<String, Int>()
        val sourceCandidates = latinCandidates.take(MAX_BATCH_SOURCE_CANDIDATES)
        for ((index, latinWord) in sourceCandidates.withIndex()) {
            val rankBonus = (sourceCandidates.size - index) * BATCH_SOURCE_RANK_BONUS
            val result = engine.suggest(
                typedLatin = latinWord,
                previousWord = previousWord,
                maxTamilCandidates = tamilLimit
            )
            for (candidate in result.tamilCandidates) {
                val score = candidate.score + rankBonus
                val existing = scoresByWord[candidate.word]
                if (existing == null || score > existing) {
                    scoresByWord[candidate.word] = score
                }
            }
        }

        if (scoresByWord.isEmpty()) {
            return unadjustedResult(baseCandidates)
        }

        val rankedTamil = scoresByWord.entries
            .sortedByDescending { it.value }
            .take(tamilLimit)
            .map { (word, score) ->
                StripCandidate(word = word, score = score, isLiteralFallback = false)
            }

        val strip = ArrayList<StripCandidate>(rankedTamil.size + 1)
        strip.addAll(rankedTamil)
        val fallbackInsertIndex = minOf(LITERAL_FALLBACK_BATCH_INDEX, strip.size)
        strip.add(
            fallbackInsertIndex,
            StripCandidate(
                word = literalFallback,
                score = SuggestedWordInfo.MAX_SCORE,
                isLiteralFallback = true
            )
        )

        return StripBuildResult(candidates = strip, isTransliterated = true)
    }

    private fun unadjustedResult(baseCandidates: List<String>): StripBuildResult {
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

    private fun containsAsciiLetter(text: String): Boolean {
        return text.any { it in 'A'..'Z' || it in 'a'..'z' }
    }

    fun applyToSuggestedWords(
        suggestedWords: SuggestedWords,
        scriptMode: ScriptMode,
        previousWord: String?
    ): SuggestedWords {
        if (scriptMode != ScriptMode.TRANSLITERATION || suggestedWords.isPrediction) {
            return suggestedWords
        }

        val isBatchMode = suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH ||
            suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_UPDATE_BATCH
        val baseWords = suggestedWords.mSuggestedWordInfoList.map { it.mWord }
        val typedWordInfo = suggestedWords.mTypedWordInfo
        val typedWord = typedWordInfo?.mWord?.takeIf { it.isNotEmpty() }
            ?: if (isBatchMode) baseWords.firstOrNull().orEmpty() else ""
        if (typedWord.isEmpty()) return suggestedWords
        if (!isBatchMode && typedWordInfo == null) return suggestedWords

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

        val fromSwipeModel = isBatchMode && (
            suggestedWords.mSuggestedWordInfoList.any { it.mOriginatesFromSwipeModel } ||
                typedWordInfo?.mOriginatesFromSwipeModel == true
            )

        val updatedList = ArrayList<SuggestedWordInfo>(stripResult.candidates.size)
        for (candidate in stripResult.candidates) {
            if (candidate.isLiteralFallback && !isBatchMode && typedWordInfo != null) {
                updatedList.add(typedWordInfo)
            } else {
                val info = SuggestedWordInfo(
                    candidate.word,
                    previousWord.orEmpty(),
                    candidate.score,
                    SuggestedWordInfo.KIND_CORRECTION,
                    Dictionary.DICTIONARY_USER_TYPED,
                    SuggestedWordInfo.NOT_AN_INDEX,
                    SuggestedWordInfo.NOT_A_CONFIDENCE
                )
                if (fromSwipeModel) {
                    info.mOriginatesFromSwipeModel = true
                }
                updatedList.add(info)
            }
        }

        val hasTamilCandidate = stripResult.candidates.any { !it.isLiteralFallback }
        val willAutoCorrect = !isBatchMode &&
            hasTamilCandidate &&
            updatedList.size > SuggestedWords.INDEX_OF_AUTO_CORRECTION
        val resultTypedWordInfo = if (isBatchMode) {
            updatedList.firstOrNull() ?: typedWordInfo
        } else {
            typedWordInfo
        }

        return SuggestedWords(
            updatedList,
            suggestedWords.mRawSuggestions,
            resultTypedWordInfo,
            suggestedWords.mTypedWordValid,
            willAutoCorrect,
            suggestedWords.mIsObsoleteSuggestions,
            suggestedWords.mInputStyle,
            suggestedWords.mSequenceNumber
        )
    }

    companion object {
        const val DEFAULT_MAX_TOTAL_CANDIDATES = 5
        private const val MAX_BATCH_SOURCE_CANDIDATES = 3
        private const val BATCH_SOURCE_RANK_BONUS = 40
        private const val LITERAL_FALLBACK_BATCH_INDEX = 2
    }
}
