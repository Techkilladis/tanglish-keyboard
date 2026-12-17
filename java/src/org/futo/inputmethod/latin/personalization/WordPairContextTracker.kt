package org.futo.inputmethod.latin.personalization

import java.util.Locale

/**
 * Tracks local Word-Pair Context frequencies for Tanglish and code-mixed phrases
 * and applies them to next-word Candidate ranking and Slide Typing scoring.
 */
class WordPairContextTracker(
    private var locale: Locale = Locale.ENGLISH,
    private val maxPrevWords: Int = 512,
    private val maxNextWordsPerPrev: Int = 64
) {
    data class NextWordCandidate(val word: String, val frequency: Int)
    data class ScoredCandidate(val word: String, val score: Int)

    private val pairs = LinkedHashMap<String, LinkedHashMap<String, Int>>()

    fun recordWordPair(
        previousWord: String?,
        currentWord: String,
        isLearningAllowed: Boolean
    ): Boolean {
        if (!isLearningAllowed) return false
        val prev = previousWord?.trim().orEmpty()
        val curr = currentWord.trim()
        if (prev.isEmpty() || prev == "<S>" || curr.isEmpty()) return false

        val prevKey = prev.lowercase(locale)
        val currKey = curr.lowercase(locale)

        val nextMap = pairs.getOrPut(prevKey) {
            if (pairs.size >= maxPrevWords) {
                val oldestPrev = pairs.entries.iterator().next().key
                pairs.remove(oldestPrev)
            }
            LinkedHashMap()
        }

        if (!nextMap.containsKey(currKey) && nextMap.size >= maxNextWordsPerPrev) {
            val oldestNext = nextMap.entries.iterator().next().key
            nextMap.remove(oldestNext)
        }
        nextMap[currKey] = (nextMap[currKey] ?: 0) + 1
        return true
    }

    fun getFrequency(previousWord: String?, nextWord: String): Int {
        val prev = previousWord?.trim().orEmpty()
        val next = nextWord.trim()
        if (prev.isEmpty() || prev == "<S>" || next.isEmpty()) return 0
        return pairs[prev.lowercase(locale)]?.get(next.lowercase(locale)) ?: 0
    }

    fun getNextWordCandidates(previousWord: String?, limit: Int): List<NextWordCandidate> {
        if (limit <= 0) return emptyList()
        val prev = previousWord?.trim().orEmpty()
        if (prev.isEmpty() || prev == "<S>") return emptyList()
        val nextMap = pairs[prev.lowercase(locale)] ?: return emptyList()
        return nextMap.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { NextWordCandidate(it.key, it.value) }
    }

    fun scoreWithContext(
        previousWord: String?,
        candidateWord: String,
        baseScore: Int,
        isBatchMode: Boolean
    ): Int {
        val freq = getFrequency(previousWord, candidateWord)
        if (freq <= 0) return baseScore
        val perOccurrence = if (isBatchMode) SLIDE_BOOST_PER_OCCURRENCE else TAP_BOOST_PER_OCCURRENCE
        val boost = minOf(freq, MAX_BOOST_OCCURRENCES) * perOccurrence
        return (baseScore.toLong() + boost).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun scoreForNextWordPrediction(frequency: Int): Int {
        if (frequency <= 0) return 0
        return BASE_NEXT_WORD_PREDICTION_SCORE +
            minOf(frequency, MAX_BOOST_OCCURRENCES) * TAP_BOOST_PER_OCCURRENCE
    }

    fun rankCandidates(
        previousWord: String?,
        candidates: List<ScoredCandidate>,
        isBatchMode: Boolean
    ): List<ScoredCandidate> {
        if (candidates.isEmpty()) return candidates
        return candidates
            .map { it.copy(score = scoreWithContext(previousWord, it.word, it.score, isBatchMode)) }
            .sortedByDescending { it.score }
    }

    fun unlearnWord(word: String) {
        val key = word.trim().lowercase(locale)
        if (key.isEmpty()) return
        pairs.remove(key)
        pairs.values.forEach { it.remove(key) }
    }

    fun setLocale(newLocale: Locale) {
        locale = newLocale
    }

    fun exportWordPairs(): List<WordPairBackupEntry> {
        val result = mutableListOf<WordPairBackupEntry>()
        for ((prev, nextMap) in pairs) {
            for ((next, freq) in nextMap) {
                if (freq > 0) {
                    result.add(WordPairBackupEntry(previousWord = prev, nextWord = next, frequency = freq))
                }
            }
        }
        return result
    }

    fun importWordPairs(
        entries: List<WordPairBackupEntry>,
        replaceExisting: Boolean = false
    ): Int {
        if (replaceExisting) {
            pairs.clear()
        }
        var imported = 0
        for (entry in entries) {
            val prev = entry.previousWord.trim()
            val next = entry.nextWord.trim()
            if (prev.isEmpty() || prev == "<S>" || next.isEmpty() || entry.frequency <= 0) continue

            val prevKey = prev.lowercase(locale)
            val nextKey = next.lowercase(locale)
            val nextMap = pairs.getOrPut(prevKey) {
                if (pairs.size >= maxPrevWords) {
                    val oldestPrev = pairs.entries.iterator().next().key
                    pairs.remove(oldestPrev)
                }
                LinkedHashMap()
            }
            if (!nextMap.containsKey(nextKey) && nextMap.size >= maxNextWordsPerPrev) {
                val oldestNext = nextMap.entries.iterator().next().key
                nextMap.remove(oldestNext)
            }
            nextMap[nextKey] = if (replaceExisting) {
                entry.frequency
            } else {
                maxOf(nextMap[nextKey] ?: 0, entry.frequency)
            }
            imported++
        }
        return imported
    }

    companion object {
        private const val TAP_BOOST_PER_OCCURRENCE = 150
        private const val SLIDE_BOOST_PER_OCCURRENCE = 250
        private const val MAX_BOOST_OCCURRENCES = 20
        private const val BASE_NEXT_WORD_PREDICTION_SCORE = 100
    }
}
