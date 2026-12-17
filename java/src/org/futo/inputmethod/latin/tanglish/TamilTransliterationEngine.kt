package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.personalization.WordPairContextTracker
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates phonetic Tamil transliteration, bundled Tamil word frequency ranking,
 * personal history, Word-Pair Context, and Literal Fallback preservation.
 */
class TamilTransliterationEngine(
    private val transliterator: TamilTransliterator = TamilTransliterator(),
    private val frequencyIndex: TamilFrequencyIndex = TamilFrequencyIndex,
    private val wordPairContextTracker: WordPairContextTracker = WordPairContextTracker()
) {
    data class RankedCandidate(
        val word: String,
        val score: Int
    )

    data class TransliterationResult(
        val tamilCandidates: List<RankedCandidate>,
        val literalFallback: String
    ) {
        fun allStripWords(): List<String> {
            val result = ArrayList<String>(tamilCandidates.size + 1)
            for (candidate in tamilCandidates) {
                result.add(candidate.word)
            }
            if (literalFallback.isNotEmpty() && !result.contains(literalFallback)) {
                result.add(literalFallback)
            }
            return result
        }
    }

    private val personalFrequencies = ConcurrentHashMap<String, Int>()

    fun suggest(
        typedLatin: String,
        previousWord: String?,
        maxTamilCandidates: Int = DEFAULT_MAX_TAMIL_CANDIDATES
    ): TransliterationResult {
        if (typedLatin.isEmpty()) {
            return TransliterationResult(emptyList(), "")
        }
        val scoresByWord = LinkedHashMap<String, Int>()

        // 1. Phonetic rule candidates
        val ruleCandidates = transliterator.transliterateWithPenalties(typedLatin)
        for (candidate in ruleCandidates) {
            val corpusFreq = frequencyIndex.getFrequency(candidate.tamil)
            val baseScore = BASE_RULE_SCORE - (candidate.penalty * RULE_PENALTY_WEIGHT) + corpusFreq
            val existing = scoresByWord[candidate.tamil]
            if (existing == null || baseScore > existing) {
                scoresByWord[candidate.tamil] = baseScore
            }
        }

        // 2. Forgiving bundled offline Tamil frequency index matches
        val indexMatches = frequencyIndex.findMatchesForLatin(typedLatin)
        for ((entry, matchBonus) in indexMatches) {
            val indexScore = BASE_INDEX_SCORE + entry.frequency + matchBonus
            val existing = scoresByWord[entry.word]
            if (existing == null) {
                scoresByWord[entry.word] = indexScore
            } else {
                scoresByWord[entry.word] = maxOf(existing, indexScore) + EXACT_AND_INDEX_SYNERGY_BONUS
            }
        }

        // 3. Personal history + Word-Pair Context ranking
        val ranked = scoresByWord.entries
            .map { (word, baseScore) ->
                val personalCount = personalFrequencies[word] ?: 0
                val withPersonal = baseScore + minOf(personalCount, MAX_PERSONAL_HISTORY_COUNT) * PERSONAL_HISTORY_BOOST
                val withContext = wordPairContextTracker.scoreWithContext(
                    previousWord = previousWord,
                    candidateWord = word,
                    baseScore = withPersonal,
                    isBatchMode = false
                )
                RankedCandidate(word = word, score = withContext)
            }
            .sortedByDescending { it.score }
            .take(maxTamilCandidates.coerceAtLeast(0))

        return TransliterationResult(
            tamilCandidates = ranked,
            literalFallback = typedLatin
        )
    }

    fun recordCommittedWord(word: String, isLearningAllowed: Boolean) {
        if (!isLearningAllowed) return
        val trimmed = word.trim()
        if (trimmed.isEmpty() || !containsTamilScript(trimmed)) return
        personalFrequencies.merge(trimmed, 1) { old, inc -> old + inc }
    }

    fun getPersonalFrequency(word: String): Int = personalFrequencies[word.trim()] ?: 0

    fun unlearnWord(word: String) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        personalFrequencies.remove(trimmed)
    }

    companion object {
        const val DEFAULT_MAX_TAMIL_CANDIDATES = 4
        private const val BASE_RULE_SCORE = 500
        private const val BASE_INDEX_SCORE = 450
        private const val RULE_PENALTY_WEIGHT = 45
        private const val EXACT_AND_INDEX_SYNERGY_BONUS = 150
        private const val PERSONAL_HISTORY_BOOST = 200
        private const val MAX_PERSONAL_HISTORY_COUNT = 25

        fun containsTamilScript(text: String): Boolean {
            return text.any { ch -> ch in '\u0B80'..'\u0BFF' }
        }
    }
}
