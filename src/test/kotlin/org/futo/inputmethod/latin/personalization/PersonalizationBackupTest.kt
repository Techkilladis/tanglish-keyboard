package org.futo.inputmethod.latin.personalization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale

class PersonalizationBackupTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun roundTripPreservesLearnedWordsPreferredCasingAndFrequencies() {
        val sourcePromoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {}
        )
        val sourceTracker = WordPairContextTracker(locale = Locale.ENGLISH)

        // Promote "vanakkam" via 2 occurrences (freq = 2)
        sourcePromoter.recordCommittedWord("vanakkam", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        sourcePromoter.recordCommittedWord("vanakkam", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        // Promote "API" via explicit tap + 2 more commits (freq = 3)
        sourcePromoter.recordCommittedWord("API", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        sourcePromoter.recordCommittedWord("API", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        sourcePromoter.recordCommittedWord("api", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        // Staged-only word should NOT be exported as a Learned Word
        sourcePromoter.recordCommittedWord("stagedonly", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)

        val json = PersonalizationBackup.exportToJson(sourcePromoter, sourceTracker)

        val restoredWords = mutableListOf<String>()
        val targetPromoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { word -> restoredWords.add(word) }
        )
        val targetTracker = WordPairContextTracker(locale = Locale.ENGLISH)

        val result = PersonalizationBackup.importFromJson(json, targetPromoter, targetTracker)

        assertEquals(2, result.learnedWordsImported)
        assertTrue(targetPromoter.isLearnedWord("vanakkam"))
        assertTrue(targetPromoter.isLearnedWord("api"))
        assertEquals("vanakkam", targetPromoter.getPreferredCasing("VANAKKAM"))
        assertEquals("API", targetPromoter.getPreferredCasing("api"))
        assertEquals(2, targetPromoter.getFrequency("vanakkam"))
        assertEquals(3, targetPromoter.getFrequency("api"))
        assertEquals(listOf("vanakkam", "API"), restoredWords)
    }

    @Test
    fun fileRoundTripPreservesWordPairContextFrequenciesAndCandidateRanking() {
        val sourcePromoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {}
        )
        val sourceTracker = WordPairContextTracker(locale = Locale.ENGLISH)

        sourcePromoter.recordCommittedWord("iOS", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        sourceTracker.recordWordPair("enna", "pannura", isLearningAllowed = true)
        sourceTracker.recordWordPair("enna", "pannura", isLearningAllowed = true)
        sourceTracker.recordWordPair("enna", "da", isLearningAllowed = true)
        sourceTracker.recordWordPair("naan", "varren", isLearningAllowed = true)

        val backupFile = tempFolder.newFile("tanglish-backup.json")
        PersonalizationBackup.exportToFile(backupFile, sourcePromoter, sourceTracker)
        assertTrue(backupFile.exists() && backupFile.length() > 0)

        val targetPromoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {}
        )
        val targetTracker = WordPairContextTracker(locale = Locale.ENGLISH)

        val result = PersonalizationBackup.importFromFile(backupFile, targetPromoter, targetTracker)

        assertEquals(1, result.learnedWordsImported)
        assertEquals(3, result.wordPairsImported)
        assertEquals("iOS", targetPromoter.getPreferredCasing("ios"))
        assertEquals(2, targetTracker.getFrequency("enna", "pannura"))
        assertEquals(1, targetTracker.getFrequency("enna", "da"))
        assertEquals(1, targetTracker.getFrequency("naan", "varren"))
        assertEquals(
            listOf("pannura", "da"),
            targetTracker.getNextWordCandidates("enna", limit = 5).map { it.word }
        )
    }

    @Test
    fun mergeAndReplaceModesAndUnsupportedVersionValidation() {
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {}
        )
        val tracker = WordPairContextTracker(locale = Locale.ENGLISH)

        promoter.recordCommittedWord("existingWord", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        tracker.recordWordPair("old", "pair", isLearningAllowed = true)

        val backupJson = """
            {
              "version": 1,
              "learnedWords": [
                {"word": "SQL", "frequency": 4},
                {"word": "   ", "frequency": 2},
                {"word": "zeroFreq", "frequency": 0}
              ],
              "wordPairContext": [
                {"previousWord": "enna", "nextWord": "machan", "frequency": 5},
                {"previousWord": "<S>", "nextWord": "ignored", "frequency": 3}
              ]
            }
        """.trimIndent()

        // Merge mode preserves existing data and ignores invalid entries
        val mergeResult = PersonalizationBackup.importFromJson(backupJson, promoter, tracker, replaceExisting = false)
        assertEquals(1, mergeResult.learnedWordsImported)
        assertEquals(1, mergeResult.wordPairsImported)
        assertTrue(promoter.isLearnedWord("existingWord"))
        assertTrue(promoter.isLearnedWord("sql"))
        assertEquals("SQL", promoter.getPreferredCasing("sql"))
        assertEquals(4, promoter.getFrequency("sql"))
        assertEquals(1, tracker.getFrequency("old", "pair"))
        assertEquals(5, tracker.getFrequency("enna", "machan"))

        // Unsupported version fails without mutating existing state
        val unsupportedJson = """{"version": 99, "learnedWords": [], "wordPairContext": []}"""
        assertThrows(IllegalArgumentException::class.java) {
            PersonalizationBackup.importFromJson(unsupportedJson, promoter, tracker, replaceExisting = true)
        }
        assertTrue(promoter.isLearnedWord("existingWord"))

        // Replace mode clears existing data before restoring
        val replaceResult = PersonalizationBackup.importFromJson(backupJson, promoter, tracker, replaceExisting = true)
        assertEquals(1, replaceResult.learnedWordsImported)
        assertFalse(promoter.isLearnedWord("existingWord"))
        assertEquals(0, tracker.getFrequency("old", "pair"))
        assertEquals(5, tracker.getFrequency("enna", "machan"))
    }
}
