package org.futo.inputmethod.latin.personalization

import java.util.Locale

/**
 * Coordinates two-stage Learned Word promotion from a temporary staging buffer
 * into the active Lexicon while preserving preferred casing and field-type gating.
 */
class LearnedWordPromoter @JvmOverloads constructor(
    private var locale: Locale,
    private val isInBaseLexicon: (String) -> Boolean,
    private val onPromoteWord: (String) -> Unit,
    private val maxStagingEntries: Int = 512,
    private val onLearnedLexiconChanged: () -> Unit = {}
) {
    enum class PromotionResult {
        STAGED,
        PROMOTED,
        ALREADY_IN_LEXICON,
        SUPPRESSED
    }

    private val stagingBuffer = LinkedHashMap<String, String>()
    private val learnedWords = LinkedHashMap<String, String>()
    private val learnedWordFrequencies = LinkedHashMap<String, Int>()

    fun recordCommittedWord(
        word: String,
        wasAutoCapitalized: Boolean,
        isExplicitCandidateTap: Boolean,
        isLearningAllowed: Boolean
    ): PromotionResult {
        if (!isLearningAllowed || word.isBlank()) {
            return PromotionResult.SUPPRESSED
        }
        val effectiveWord = if (wasAutoCapitalized) word.lowercase(locale) else word
        val key = effectiveWord.lowercase(locale)

        if (isExplicitCandidateTap) {
            stagingBuffer.remove(key)
            learnedWords[key] = effectiveWord
            learnedWordFrequencies[key] = (learnedWordFrequencies[key] ?: 0) + 1
            onPromoteWord(effectiveWord)
            onLearnedLexiconChanged()
            return PromotionResult.PROMOTED
        }

        if (learnedWords.containsKey(key) || isInBaseLexicon(effectiveWord)) {
            if (learnedWords.containsKey(key)) {
                learnedWordFrequencies[key] = (learnedWordFrequencies[key] ?: 1) + 1
            }
            onPromoteWord(learnedWords[key] ?: effectiveWord)
            return PromotionResult.ALREADY_IN_LEXICON
        }

        if (stagingBuffer.containsKey(key)) {
            stagingBuffer.remove(key)
            learnedWords[key] = effectiveWord
            learnedWordFrequencies[key] = 2
            onPromoteWord(effectiveWord)
            onLearnedLexiconChanged()
            return PromotionResult.PROMOTED
        }

        if (stagingBuffer.size >= maxStagingEntries) {
            val oldestKey = stagingBuffer.entries.iterator().next().key
            stagingBuffer.remove(oldestKey)
        }
        stagingBuffer[key] = effectiveWord
        return PromotionResult.STAGED
    }

    fun isStaged(word: String): Boolean = stagingBuffer.containsKey(word.lowercase(locale))

    fun isLearnedWord(word: String): Boolean = learnedWords.containsKey(word.lowercase(locale))

    fun getFrequency(word: String): Int = learnedWordFrequencies[word.lowercase(locale)] ?: 0

    fun unlearn(word: String) {
        val key = word.lowercase(locale)
        stagingBuffer.remove(key)
        learnedWordFrequencies.remove(key)
        if (learnedWords.remove(key) != null) {
            onLearnedLexiconChanged()
        }
    }

    fun exportLearnedWords(): List<LearnedWordBackupEntry> =
        learnedWords.entries.map { (key, preferredWord) ->
            LearnedWordBackupEntry(
                word = preferredWord,
                frequency = learnedWordFrequencies[key] ?: 1
            )
        }

    fun importLearnedWords(
        entries: List<LearnedWordBackupEntry>,
        replaceExisting: Boolean = false
    ): List<String> {
        val hadWords = learnedWords.isNotEmpty()
        if (replaceExisting) {
            stagingBuffer.clear()
            learnedWords.clear()
            learnedWordFrequencies.clear()
        }
        val restored = mutableListOf<String>()
        for (entry in entries) {
            val trimmed = entry.word.trim()
            if (trimmed.isEmpty() || entry.frequency <= 0) continue
            val key = trimmed.lowercase(locale)
            stagingBuffer.remove(key)
            learnedWords[key] = trimmed
            learnedWordFrequencies[key] = if (replaceExisting) {
                entry.frequency
            } else {
                maxOf(learnedWordFrequencies[key] ?: 0, entry.frequency)
            }
            onPromoteWord(trimmed)
            restored.add(trimmed)
        }
        if (restored.isNotEmpty() || (replaceExisting && hadWords)) {
            onLearnedLexiconChanged()
        }
        return restored
    }

    fun getLearnedWords(): List<String> = learnedWords.values.toList()

    fun getPreferredCasing(word: String): String =
        learnedWords[word.lowercase(locale)] ?: word

    fun applyPreferredCasing(candidates: List<String>): List<String> =
        candidates.map { getPreferredCasing(it) }

    fun setLocale(newLocale: Locale) {
        locale = newLocale
    }
}
