package org.futo.inputmethod.latin

import org.futo.inputmethod.latin.uix.PersonalWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalDictionarySlideParityTest {
    @Test
    fun learnedWordsForSwipeCombinesPromotedAndPersonalDictionaryWords() {
        val facilitator = DictionaryFacilitatorImpl()
        var personalWords = listOf(
            PersonalWord(word = "da", frequency = 250, locale = null, appId = 0, shortcut = null),
            PersonalWord(word = "vanakkam", frequency = 250, locale = "en_US", appId = 0, shortcut = null)
        )
        facilitator.setPersonalDictionaryWordsProviderForTesting { personalWords }

        facilitator.promoteLearnedWordForTesting("nu")

        val combined = facilitator.learnedWordsForSwipe
        assertTrue(combined.contains("nu"))
        assertTrue(combined.contains("da"))
        assertTrue(combined.contains("vanakkam"))

        val layout = SwipeLearnedWordHelper.SwipeKeyLayout(
            letters = "adnu",
            xs = listOf(0.05f, 0.25f, 0.60f, 0.65f),
            ys = listOf(0.50f, 0.50f, 0.80f, 0.20f)
        )
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        assertEquals(
            listOf("da"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(daGesture, layout, combined)
        )
    }

    @Test
    fun personalDictionaryChangeInvalidatesSwipeTriesAndUpdatesTwoLetterMatches() {
        val facilitator = DictionaryFacilitatorImpl()
        var personalWords = mutableListOf(
            PersonalWord(word = "da", frequency = 250, locale = null, appId = 0, shortcut = null)
        )
        facilitator.setPersonalDictionaryWordsProviderForTesting { personalWords.toList() }
        SwipeDecoderDictionary.learnedWordsProvider = { facilitator.learnedWordsForSwipe }

        DictionaryFacilitatorImpl.resetSwipeTriesInvalidForTesting()
        org.junit.Assert.assertFalse(DictionaryFacilitatorImpl.isSwipeTriesInvalidForTesting())

        val layout = SwipeLearnedWordHelper.SwipeKeyLayout(
            letters = "adp",
            xs = listOf(0.05f, 0.25f, 0.95f),
            ys = listOf(0.50f, 0.50f, 0.20f)
        )
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        val paGesture = listOf(
            SwipeLearnedWordHelper.Point(0.95f, 0.20f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )

        // Initially "da" matches via SwipeDecoderDictionary.learnedWordsProvider
        assertEquals(
            listOf("da"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(
                daGesture,
                layout,
                SwipeDecoderDictionary.learnedWordsProvider?.invoke().orEmpty()
            )
        )

        // Simulate editing/renaming "da" -> "pa" in Personal Dictionary
        personalWords = mutableListOf(
            PersonalWord(word = "pa", frequency = 250, locale = null, appId = 0, shortcut = null)
        )
        DictionaryFacilitatorImpl.onPersonalDictionaryChanged()

        assertTrue(DictionaryFacilitatorImpl.isSwipeTriesInvalidForTesting())
        val updatedWords = SwipeDecoderDictionary.learnedWordsProvider?.invoke().orEmpty()
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(daGesture, layout, updatedWords)
        )
        assertEquals(
            listOf("pa"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(paGesture, layout, updatedWords)
        )

        // Simulate deleting "pa" in Personal Dictionary
        DictionaryFacilitatorImpl.resetSwipeTriesInvalidForTesting()
        personalWords.clear()
        DictionaryFacilitatorImpl.onPersonalDictionaryChanged()

        assertTrue(DictionaryFacilitatorImpl.isSwipeTriesInvalidForTesting())
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(
                paGesture,
                layout,
                SwipeDecoderDictionary.learnedWordsProvider?.invoke().orEmpty()
            )
        )
    }
}
