package org.futo.inputmethod.latin

import org.futo.inputmethod.latin.personalization.LearnedWordPromoter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LiveSwipeRefreshTest {
    @Test
    fun promotingLearnedWordTriggersLiveTrieRefreshWhileStagingAndBaseLexiconDoNot() {
        var refreshCount = 0
        val baseLexicon = setOf("hello")
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { word -> word in baseLexicon },
            onPromoteWord = {},
            onLearnedLexiconChanged = { refreshCount++ }
        )

        // Base lexicon word does not trigger a trie rebuild
        promoter.recordCommittedWord(
            word = "hello",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = false,
            isLearningAllowed = true
        )
        assertEquals(0, refreshCount)

        // First occurrence stages without triggering a trie rebuild
        promoter.recordCommittedWord(
            word = "vanakkam",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = false,
            isLearningAllowed = true
        )
        assertEquals(0, refreshCount)

        // Second occurrence promotes and triggers live trie refresh
        promoter.recordCommittedWord(
            word = "vanakkam",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = false,
            isLearningAllowed = true
        )
        assertEquals(1, refreshCount)

        // Explicit candidate tap promotes immediately and triggers live trie refresh
        promoter.recordCommittedWord(
            word = "machan",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = true,
            isLearningAllowed = true
        )
        assertEquals(2, refreshCount)
    }

    @Test
    fun twoLetterLearnedWordsDecodeWhenGestureSpansAtLeastTwoDistinctKeysAndRejectSingleKey() {
        val letters = "adklnpsu"
        val xs = listOf(0.05f, 0.25f, 0.75f, 0.85f, 0.60f, 0.95f, 0.15f, 0.65f)
        val ys = listOf(0.50f, 0.50f, 0.50f, 0.50f, 0.80f, 0.20f, 0.50f, 0.20f)
        val learnedTwoLetterWords = listOf("da", "la", "nu", "ku", "pa")

        // Gesture from 'd' (0.25, 0.50) through 's' (0.15, 0.50) to 'a' (0.05, 0.50)
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.15f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            listOf("da"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(daGesture, letters, xs, ys, learnedTwoLetterWords)
        )

        // Gesture from 'n' (0.60, 0.80) to 'u' (0.65, 0.20)
        val nuGesture = listOf(
            SwipeLearnedWordHelper.Point(0.60f, 0.80f),
            SwipeLearnedWordHelper.Point(0.65f, 0.20f)
        )
        assertEquals(
            listOf("nu"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(nuGesture, letters, xs, ys, learnedTwoLetterWords)
        )

        // Single-key jitter on 'd' (0.25, 0.50) -> (0.26, 0.51) spans only 1 distinct key -> empty
        val singleKeyGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.26f, 0.51f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(singleKeyGesture, letters, xs, ys, learnedTwoLetterWords)
        )
    }

    @Test
    fun slideTypingPreservesPreferredCasingAndForgettingRemovesLearnedWordAndRefreshesTries() {
        var refreshCount = 0
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {},
            onLearnedLexiconChanged = { refreshCount++ }
        )

        // Promote mixed-case acronym and 2-letter Tanglish word
        promoter.recordCommittedWord("iOS", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        promoter.recordCommittedWord("DA", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        assertEquals(2, refreshCount)

        // Slide Typing output preserves preferred casing and merges 2-letter matches without duplicates
        val merged = SwipeLearnedWordHelper.mergeSwipeCandidates(
            decoderOutputs = listOf("ios", "da", "dad"),
            twoLetterMatches = listOf("DA"),
            preferredCasing = promoter::getPreferredCasing
        )
        assertEquals(listOf("DA", "iOS", "dad"), merged)

        // Forgetting a candidate via long-press removes it from Learned Words and triggers trie refresh
        promoter.unlearn("da")
        assertEquals(3, refreshCount)
        assertFalse(promoter.isLearnedWord("DA"))

        val letters = "ad"
        val xs = listOf(0.05f, 0.25f)
        val ys = listOf(0.50f, 0.50f)
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(daGesture, letters, xs, ys, promoter.getLearnedWords())
        )

        // Casing override is also removed after forgetting
        promoter.unlearn("ios")
        assertEquals(4, refreshCount)
        assertEquals(
            listOf("ios"),
            SwipeLearnedWordHelper.mergeSwipeCandidates(
                decoderOutputs = listOf("ios"),
                twoLetterMatches = emptyList(),
                preferredCasing = promoter::getPreferredCasing
            )
        )
    }
}
