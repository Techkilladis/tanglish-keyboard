package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.Dictionary
import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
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

    @Test
    fun slideTypingInTransliterationModeProducesTamilCandidatesAndLiteralFallback() {
        val engine = TamilTransliterationEngine()
        val builder = TransliterationSuggestionBuilder(engine)

        val result = builder.buildStripCandidates(
            scriptMode = ScriptMode.TRANSLITERATION,
            typedWord = "vanakkam",
            previousWord = null,
            baseCandidates = listOf("vanakkam", "vacation"),
            isBatchMode = true,
            maxTotalCandidates = 5
        )

        assertTrue(result.isTransliterated)
        assertEquals("வணக்கம்", result.candidates.first().word)
        assertFalse(result.candidates.first().isLiteralFallback)
        val fallbackIndex = result.candidates.indexOfFirst { it.isLiteralFallback && it.word == "vanakkam" }
        assertTrue("Literal Fallback should appear in visible strip slots, was at $fallbackIndex", fallbackIndex in 1..2)
    }

    @Test
    fun applyToSuggestedWordsTranslatesBatchSlideTypingCandidatesAndKeepsLiteralFallback() {
        val tracker = WordPairContextTracker()
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)

        val engine = TamilTransliterationEngine(wordPairContextTracker = tracker)
        val builder = TransliterationSuggestionBuilder(engine)

        val swipePrimary = SuggestedWordInfo(
            "kalai",
            "",
            1200,
            SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        ).apply { mOriginatesFromSwipeModel = true }
        val swipeSecondary = SuggestedWordInfo(
            "kali",
            "",
            1000,
            SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        ).apply { mOriginatesFromSwipeModel = true }

        val batchSuggestedWords = SuggestedWords(
            arrayListOf(swipePrimary, swipeSecondary),
            null,
            swipePrimary,
            true,
            false,
            false,
            SuggestedWords.INPUT_STYLE_TAIL_BATCH,
            1
        )

        val translitResult = builder.applyToSuggestedWords(
            suggestedWords = batchSuggestedWords,
            scriptMode = ScriptMode.TRANSLITERATION,
            previousWord = "நல்ல"
        )

        assertEquals(SuggestedWords.INPUT_STYLE_TAIL_BATCH, translitResult.mInputStyle)
        assertEquals("கலை", translitResult.getWord(0))
        assertTrue(translitResult.getInfo(0).mOriginatesFromSwipeModel)
        val fallback = translitResult.mSuggestedWordInfoList.firstOrNull { it.mWord == "kalai" }
        assertTrue("Literal Fallback should be present in SuggestedWords", fallback != null)
        assertTrue("Literal Fallback must not be KIND_TYPED in batch mode", fallback!!.kind != SuggestedWordInfo.KIND_TYPED)

        val romanizedResult = builder.applyToSuggestedWords(
            suggestedWords = batchSuggestedWords,
            scriptMode = ScriptMode.ROMANIZED,
            previousWord = "நல்ல"
        )
        assertEquals("kalai", romanizedResult.getWord(0))
    }

    @Test
    fun updateBatchSlideTypingWithNullTypedWordInfoPreservesLiteralFallbackForEnglishMatch() {
        val engine = TamilTransliterationEngine()
        val builder = TransliterationSuggestionBuilder(engine)

        val swipeMatch = SuggestedWordInfo(
            "hello",
            "",
            1100,
            SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        ).apply { mOriginatesFromSwipeModel = true }

        val updateBatchWords = SuggestedWords(
            arrayListOf(swipeMatch),
            null,
            null,
            true,
            false,
            false,
            SuggestedWords.INPUT_STYLE_UPDATE_BATCH,
            2
        )

        val result = builder.applyToSuggestedWords(
            suggestedWords = updateBatchWords,
            scriptMode = ScriptMode.TRANSLITERATION,
            previousWord = null
        )

        assertEquals(SuggestedWords.INPUT_STYLE_UPDATE_BATCH, result.mInputStyle)
        assertTrue(result.mSuggestedWordInfoList.any { it.mWord == "hello" && it.kind != SuggestedWordInfo.KIND_TYPED })
        assertTrue(result.getWord(0).any { it in '\u0B80'..'\u0BFF' })
    }

    @Test
    fun tapTypingInTransliterationModeSetsTopTamilCandidateForSpaceCommitAndKeepsLiteralFallback() {
        val engine = TamilTransliterationEngine()
        val builder = TransliterationSuggestionBuilder(engine)

        val typedInfo = SuggestedWordInfo(
            "vanakkam",
            "",
            1,
            SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val tapSuggestedWords = SuggestedWords(
            arrayListOf(typedInfo),
            null,
            typedInfo,
            false,
            false,
            false,
            SuggestedWords.INPUT_STYLE_TYPING,
            1
        )

        val result = builder.applyToSuggestedWords(
            suggestedWords = tapSuggestedWords,
            scriptMode = ScriptMode.TRANSLITERATION,
            previousWord = null
        )

        assertTrue("Space commit should auto-replace with top Tamil candidate", result.mWillAutoCorrect)
        assertEquals("வணக்கம்", result.autoCorrectCandidate?.mWord)
        assertEquals("vanakkam", result.mTypedWordInfo?.mWord)
        assertEquals("vanakkam", result.getWord(0))
        assertEquals(SuggestedWordInfo.KIND_TYPED, result.getInfo(0).kind)
    }
}
