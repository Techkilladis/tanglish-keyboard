package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.personalization.WordPairContextTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TamilTransliterationEngineTest {
    @Test
    fun forgivingPhoneticInputRanksHighFrequencyBundledTamilWordFirst() {
        val engine = TamilTransliterationEngine()

        assertEquals("வணக்கம்", engine.suggest("vanakam", previousWord = null).tamilCandidates.first().word)
        assertEquals("தமிழ்", engine.suggest("tamil", previousWord = null).tamilCandidates.first().word)
        assertEquals("நன்றி", engine.suggest("nanri", previousWord = null).tamilCandidates.first().word)
        assertEquals("எப்படி", engine.suggest("epdi", previousWord = null).tamilCandidates.first().word)
    }

    @Test
    fun personalHistoryAndWordPairContextBoostMatchingTamilCandidate() {
        val tracker = WordPairContextTracker()
        val engine = TamilTransliterationEngine(wordPairContextTracker = tracker)

        // Baseline: "கலை" vs "காலை" — "காலை" has higher bundled frequency for "kalai"
        val baselineTop = engine.suggest("kalai", previousWord = null).tamilCandidates.first().word
        assertEquals("காலை", baselineTop)

        // Record Word-Pair Context: "நல்ல" -> "கலை" multiple times
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)
        tracker.recordWordPair("நல்ல", "கலை", isLearningAllowed = true)

        val contextualTop = engine.suggest("kalai", previousWord = "நல்ல").tamilCandidates.first().word
        assertEquals("கலை", contextualTop)

        // Personal history learning is gated by isLearningAllowed
        engine.recordCommittedWord("களை", isLearningAllowed = false)
        assertEquals(0, engine.getPersonalFrequency("களை"))

        repeat(5) {
            engine.recordCommittedWord("களை", isLearningAllowed = true)
        }
        assertTrue(engine.getPersonalFrequency("களை") >= 5)
        assertEquals("களை", engine.suggest("kalai", previousWord = null).tamilCandidates.first().word)
    }

    @Test
    fun literalFallbackIsAlwaysPresentWithOriginalCasing() {
        val engine = TamilTransliterationEngine()

        val acronymResult = engine.suggest("API", previousWord = null, maxTamilCandidates = 3)
        assertEquals("API", acronymResult.literalFallback)
        assertTrue(acronymResult.allStripWords().contains("API"))

        val englishResult = engine.suggest("meeting", previousWord = null, maxTamilCandidates = 2)
        assertEquals("meeting", englishResult.literalFallback)
        assertTrue(englishResult.allStripWords().contains("meeting"))

        val tanglishResult = engine.suggest("vanakkam", previousWord = null, maxTamilCandidates = 1)
        assertEquals("vanakkam", tanglishResult.literalFallback)
        assertTrue(tanglishResult.allStripWords().contains("vanakkam"))
        assertFalse(tanglishResult.tamilCandidates.isEmpty())
    }
}
