package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.personalization.WordPairContextTracker
import org.futo.inputmethod.latin.uix.ScriptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransliterationSuggestionBuilderTest {
    @Test
    fun romanizedModeLeavesBaseSuggestionsUnchanged() {
        val engine = TamilTransliterationEngine()
        val builder = TransliterationSuggestionBuilder(engine)
        val base = listOf("vanakkam", "vacation")

        val result = builder.buildStripCandidates(
            scriptMode = ScriptMode.ROMANIZED,
            typedWord = "vanakkam",
            previousWord = null,
            baseCandidates = base,
            isBatchMode = false
        )

        assertEquals(base, result.candidates.map { it.word })
        assertFalse(result.isTransliterated)
    }

    @Test
    fun transliterationModeProducesRankedTamilCandidatesAndAlwaysKeepsLiteralFallback() {
        val tracker = WordPairContextTracker()
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)

        val engine = TamilTransliterationEngine(wordPairContextTracker = tracker)
        val builder = TransliterationSuggestionBuilder(engine)

        val tanglishResult = builder.buildStripCandidates(
            scriptMode = ScriptMode.TRANSLITERATION,
            typedWord = "kalai",
            previousWord = "நல்ல",
            baseCandidates = listOf("kalai"),
            isBatchMode = false,
            maxTotalCandidates = 3
        )

        assertTrue(tanglishResult.isTransliterated)
        assertTrue(tanglishResult.candidates.any { it.isLiteralFallback && it.word == "kalai" })
        val firstTamil = tanglishResult.candidates.first { !it.isLiteralFallback }
        assertEquals("கலை", firstTamil.word)

        val acronymResult = builder.buildStripCandidates(
            scriptMode = ScriptMode.TRANSLITERATION,
            typedWord = "API",
            previousWord = null,
            baseCandidates = listOf("API", "api"),
            isBatchMode = false,
            maxTotalCandidates = 3
        )

        assertTrue(acronymResult.isTransliterated)
        assertTrue(acronymResult.candidates.any { it.isLiteralFallback && it.word == "API" })
    }
}
