package org.futo.inputmethod.latin.personalization

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WordPairContextTrackerTest {
    @Test
    fun consecutiveTanglishAndCodeMixedWordsRecordWordPairFrequencies() {
        val tracker = WordPairContextTracker(locale = Locale.ENGLISH)

        assertFalse(tracker.recordWordPair(previousWord = null, currentWord = "enna", isLearningAllowed = true))
        assertFalse(tracker.recordWordPair(previousWord = "<S>", currentWord = "enna", isLearningAllowed = true))

        assertTrue(tracker.recordWordPair(previousWord = "enna", currentWord = "pannura", isLearningAllowed = true))
        assertTrue(tracker.recordWordPair(previousWord = "enna", currentWord = "pannura", isLearningAllowed = true))
        assertTrue(tracker.recordWordPair(previousWord = "meeting", currentWord = "mudinjiducha", isLearningAllowed = true))

        assertEquals(2, tracker.getFrequency("enna", "pannura"))
        assertEquals(2, tracker.getFrequency("Enna", "Pannura"))
        assertEquals(1, tracker.getFrequency("meeting", "mudinjiducha"))
        assertEquals(0, tracker.getFrequency("enna", "machan"))
    }

    @Test
    fun sensitiveFieldsDoNotRecordWordPairContext() {
        val tracker = WordPairContextTracker(locale = Locale.ENGLISH)
        val sensitiveInputTypes = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE
        )

        for (inputType in sensitiveInputTypes) {
            val allowed = InputFieldLearningPolicy.isLearningAllowed(
                inputType = inputType,
                imeOptions = 0,
                isCodeField = false,
                usePersonalizedDicts = true
            )
            assertFalse(tracker.recordWordPair("secret", "pin123", isLearningAllowed = allowed))
        }
        val noLearningAllowed = InputFieldLearningPolicy.isLearningAllowed(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
            isCodeField = false,
            usePersonalizedDicts = true
        )
        assertFalse(tracker.recordWordPair("secret", "pin123", isLearningAllowed = noLearningAllowed))
        assertEquals(0, tracker.getFrequency("secret", "pin123"))
    }

    @Test
    fun nextWordCandidatesReflectLearnedWordPairContextFrequencies() {
        val tracker = WordPairContextTracker(locale = Locale.ENGLISH)
        tracker.recordWordPair("enna", "machan", isLearningAllowed = true)
        tracker.recordWordPair("enna", "pannura", isLearningAllowed = true)
        tracker.recordWordPair("enna", "pannura", isLearningAllowed = true)
        tracker.recordWordPair("enna", "pannura", isLearningAllowed = true)
        tracker.recordWordPair("enna", "da", isLearningAllowed = true)
        tracker.recordWordPair("enna", "da", isLearningAllowed = true)

        val nextWords = tracker.getNextWordCandidates("enna", limit = 3)
        assertEquals(listOf("pannura", "da", "machan"), nextWords.map { it.word })

        val reranked = tracker.rankCandidates(
            previousWord = "enna",
            candidates = listOf(
                WordPairContextTracker.ScoredCandidate("machan", 500),
                WordPairContextTracker.ScoredCandidate("unseen", 550),
                WordPairContextTracker.ScoredCandidate("pannura", 450)
            ),
            isBatchMode = false
        )
        assertEquals(listOf("pannura", "machan", "unseen"), reranked.map { it.word })
    }

    @Test
    fun slideTypingContextualScoringRanksAmbiguousGestureMatchesUsingWordPairContext() {
        val tracker = WordPairContextTracker(locale = Locale.ENGLISH)
        tracker.recordWordPair("naan", "varren", isLearningAllowed = true)
        tracker.recordWordPair("naan", "varren", isLearningAllowed = true)

        // Ambiguous Slide Typing gesture candidates with close base scores
        val gestureMatches = listOf(
            WordPairContextTracker.ScoredCandidate("varen", 9920),
            WordPairContextTracker.ScoredCandidate("varren", 9810),
            WordPairContextTracker.ScoredCandidate("warren", 9790)
        )

        val reranked = tracker.rankCandidates(
            previousWord = "naan",
            candidates = gestureMatches,
            isBatchMode = true
        )
        assertEquals("varren", reranked.first().word)

        tracker.unlearnWord("varren")
        assertEquals(0, tracker.getFrequency("naan", "varren"))
    }
}
