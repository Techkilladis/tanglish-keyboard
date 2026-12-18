package org.futo.inputmethod.latin.personalization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LearnedWordPromoterTest {
    @Test
    fun firstOccurrenceOfOutOfLexiconWordIsStagedAndNotPromoted() {
        val promoted = mutableListOf<String>()
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { word -> promoted.add(word) }
        )

        val result = promoter.recordCommittedWord(
            word = "vanakkam",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = false,
            isLearningAllowed = true
        )

        assertEquals(LearnedWordPromoter.PromotionResult.STAGED, result)
        assertTrue(promoter.isStaged("vanakkam"))
        assertFalse(promoter.isLearnedWord("vanakkam"))
        assertTrue("First occurrence must not promote to active Lexicon", promoted.isEmpty())
    }

    @Test
    fun secondOccurrencePromotesStagedWordToActiveLexicon() {
        val promoted = mutableListOf<String>()
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { word -> promoted.add(word) }
        )

        promoter.recordCommittedWord("vanakkam", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        val secondResult = promoter.recordCommittedWord("vanakkam", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)

        assertEquals(LearnedWordPromoter.PromotionResult.PROMOTED, secondResult)
        assertFalse(promoter.isStaged("vanakkam"))
        assertTrue(promoter.isLearnedWord("vanakkam"))
        assertEquals(listOf("vanakkam"), promoted)
    }

    @Test
    fun explicitCandidateTapPromotesImmediatelyOnFirstOccurrence() {
        val promoted = mutableListOf<String>()
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { word -> promoted.add(word) }
        )

        val result = promoter.recordCommittedWord(
            word = "machan",
            wasAutoCapitalized = false,
            isExplicitCandidateTap = true,
            isLearningAllowed = true
        )

        assertEquals(LearnedWordPromoter.PromotionResult.PROMOTED, result)
        assertFalse(promoter.isStaged("machan"))
        assertTrue(promoter.isLearnedWord("machan"))
        assertEquals(listOf("machan"), promoted)
    }

    @Test
    fun promotedAcronymsAndMixedCasePreserveExactPreferredCasingInCandidates() {
        val promoted = mutableListOf<String>()
        val baseEnglish = setOf("api", "sql")
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { word -> word in baseEnglish },
            onPromoteWord = { word -> promoted.add(word) }
        )

        val acronyms = listOf("API", "SQL", "BRB", "iOS")
        for (token in acronyms) {
            promoter.recordCommittedWord(token, wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
            promoter.recordCommittedWord(token, wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        }

        assertEquals(acronyms, promoted)
        assertEquals("API", promoter.getPreferredCasing("api"))
        assertEquals("SQL", promoter.getPreferredCasing("sql"))
        assertEquals("BRB", promoter.getPreferredCasing("Brb"))
        assertEquals("iOS", promoter.getPreferredCasing("ios"))
    }

    @Test
    fun unlearningRemovesFromBothStagingAndLearnedWords() {
        val promoted = mutableListOf<String>()
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { word -> promoted.add(word) }
        )

        promoter.recordCommittedWord("typo1", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        assertTrue(promoter.isStaged("typo1"))
        promoter.unlearn("typo1")
        assertFalse(promoter.isStaged("typo1"))

        promoter.recordCommittedWord("API", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        assertTrue(promoter.isLearnedWord("API"))
        promoter.unlearn("api")
        assertFalse(promoter.isLearnedWord("API"))
        assertEquals("api", promoter.getPreferredCasing("api"))
    }

    @Test
    fun startsWithEmptyLexiconAndNotifiesOnlyOnPromotionOrLearnedUnlearn() {
        var changeNotifications = 0
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {},
            onLearnedLexiconChanged = { changeNotifications++ }
        )

        assertTrue(promoter.getLearnedWords().isEmpty())

        // Suppressed field does not stage, promote, or notify
        assertEquals(
            LearnedWordPromoter.PromotionResult.SUPPRESSED,
            promoter.recordCommittedWord("avai", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = false)
        )
        assertEquals(0, changeNotifications)

        // First tap-typed occurrence stages without notifying
        assertEquals(
            LearnedWordPromoter.PromotionResult.STAGED,
            promoter.recordCommittedWord("avai", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        )
        assertEquals(0, changeNotifications)

        // Second tap-typed occurrence promotes and notifies
        assertEquals(
            LearnedWordPromoter.PromotionResult.PROMOTED,
            promoter.recordCommittedWord("avai", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        )
        assertEquals(1, changeNotifications)

        // Explicit candidate tap promotes immediately and notifies
        assertEquals(
            LearnedWordPromoter.PromotionResult.PROMOTED,
            promoter.recordCommittedWord("ki", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = true)
        )
        assertEquals(2, changeNotifications)
        assertEquals(listOf("avai", "ki"), promoter.getLearnedWords())

        // Unlearning a staged-only or unknown word does not notify
        promoter.recordCommittedWord("jiva", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        promoter.unlearn("jiva")
        promoter.unlearn("unknown")
        assertEquals(2, changeNotifications)

        // Unlearning a promoted learned word notifies
        promoter.unlearn("ki")
        assertEquals(3, changeNotifications)
        assertEquals(listOf("avai"), promoter.getLearnedWords())
    }
}
