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
    fun twoLetterLearnedWordsDecodeOnlyWhenGestureStaysOnTwoKeysAndDoNotOutrankLongerMatches() {
        val layout = SwipeLearnedWordHelper.SwipeKeyLayout(
            letters = "adklnpst",
            xs = listOf(0.05f, 0.25f, 0.75f, 0.85f, 0.60f, 0.95f, 0.15f, 0.45f),
            ys = listOf(0.50f, 0.50f, 0.50f, 0.50f, 0.80f, 0.20f, 0.50f, 0.20f)
        )
        val learnedTwoLetterWords = listOf("da", "la", "nu", "ku", "pa")

        // Direct gesture from 'd' (0.25, 0.50) to 'a' (0.05, 0.50) -> matches "da"
        val directDaGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            listOf("da"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(directDaGesture, layout, learnedTwoLetterWords)
        )

        // Gesture visiting an extra intermediate key ('d' -> 't' -> 'a' for "data") -> must NOT match "da"
        val multiKeyGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.45f, 0.20f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(multiKeyGesture, layout, learnedTwoLetterWords)
        )

        // Gesture from 'n' (0.60, 0.80) to 'u' (0.65, 0.20) -> 'u' is not in layout, let's check 'n' to 'p'
        val npGesture = listOf(
            SwipeLearnedWordHelper.Point(0.60f, 0.80f),
            SwipeLearnedWordHelper.Point(0.95f, 0.20f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(npGesture, layout, learnedTwoLetterWords)
        )

        // Single-key jitter on 'd' (0.25, 0.50) -> (0.26, 0.51) spans only 1 distinct key -> empty
        val singleKeyGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.26f, 0.51f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(singleKeyGesture, layout, learnedTwoLetterWords)
        )

        // Longer neural swipe match ("data") is not outranked by 2-letter match ("da")
        assertEquals(
            listOf("data", "da"),
            SwipeLearnedWordHelper.mergeSwipeCandidates(
                decoderOutputs = listOf("data"),
                twoLetterMatches = listOf("da")
            )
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
        assertEquals(listOf("iOS", "DA", "dad"), merged)

        // Forgetting a candidate via long-press removes it from Learned Words and triggers trie refresh
        promoter.unlearn("da")
        assertEquals(3, refreshCount)
        assertFalse(promoter.isLearnedWord("DA"))

        val layout = SwipeLearnedWordHelper.SwipeKeyLayout(
            letters = "ad",
            xs = listOf(0.05f, 0.25f),
            ys = listOf(0.50f, 0.50f)
        )
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(daGesture, layout, promoter.getLearnedWords())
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
