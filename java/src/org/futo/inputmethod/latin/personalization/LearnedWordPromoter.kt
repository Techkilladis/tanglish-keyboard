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
            onPromoteWord(effectiveWord)
            onLearnedLexiconChanged()
            return PromotionResult.PROMOTED
        }

        if (learnedWords.containsKey(key) || isInBaseLexicon(effectiveWord)) {
            onPromoteWord(learnedWords[key] ?: effectiveWord)
            return PromotionResult.ALREADY_IN_LEXICON
        }

        if (stagingBuffer.containsKey(key)) {
            stagingBuffer.remove(key)
            learnedWords[key] = effectiveWord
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

    fun unlearn(word: String) {
        val key = word.lowercase(locale)
        stagingBuffer.remove(key)
        if (learnedWords.remove(key) != null) {
            onLearnedLexiconChanged()
        }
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
