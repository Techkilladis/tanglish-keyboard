package org.futo.inputmethod.latin.inputlogic

import org.futo.inputmethod.latin.personalization.LearnedWordPromoter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ConservativeAutocorrectPolicyTest {
    @Test
    fun learnedWordIsNeverSilentlyOverwrittenOnSpace() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "machan",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = true,
            isLearnedOrStagedWord = true,
            topSuggestionWord = "machine",
            topSuggestionScore = 180,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = null,
            normalizedScore = 0.72f,
            baseThreshold = 0.185f
        )

        assertFalse("Learned Word must never be auto-replaced", shouldAutoCorrect)
    }

    @Test
    fun uncertainEnglishGuessOnTanglishTokenSurfacesAsCandidateWithoutAutoReplace() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "poda",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "soda",
            topSuggestionScore = 120,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = null,
            normalizedScore = 0.28f,
            baseThreshold = 0.185f
        )

        assertFalse(
            "Uncertain English guess above legacy 0.185 threshold must not auto-replace Tanglish token",
            shouldAutoCorrect
        )
    }

    @Test
    fun ambiguousCandidatesDoNotAutoReplaceOnSpace() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "machi",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "match",
            topSuggestionScore = 150,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = 140,
            normalizedScore = 0.52f,
            baseThreshold = 0.185f
        )

        assertFalse(
            "Ambiguous candidates with close runner-up score must stay on suggestion strip",
            shouldAutoCorrect
        )
    }

    @Test
    fun highConfidenceUnambiguousEnglishTypoStillAutoCorrects() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "teh",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "the",
            topSuggestionScore = 200,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = 110,
            normalizedScore = 0.65f,
            baseThreshold = 0.185f
        )

        assertTrue("High-confidence unambiguous English typo should auto-correct", shouldAutoCorrect)
    }

    @Test
    fun spaceCommitAndInstantBackspaceRevertForAutoReplacement() {
        val committed = ConservativeAutocorrectPolicy.resolveCommitWord(
            typedWord = "teh",
            autoCorrectionWord = "the",
            willAutoCorrect = true
        )
        assertEquals("the", committed)
        assertTrue(ConservativeAutocorrectPolicy.canRevertAutoCorrection("teh", committed))
    }

    @Test
    fun spaceCommitWithoutAutoReplacementDoesNotTriggerRevertOnBackspace() {
        val committed = ConservativeAutocorrectPolicy.resolveCommitWord(
            typedWord = "vanakkam",
            autoCorrectionWord = "vacuum",
            willAutoCorrect = false
        )
        assertEquals("vanakkam", committed)
        assertFalse(ConservativeAutocorrectPolicy.canRevertAutoCorrection("vanakkam", committed))
    }

    @Test
    fun tanglishTokenStagedThenPromotedIsProtectedAcrossOccurrences() {
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = {}
        )

        // 1st typing: uncertain English guess does not auto-replace; word gets staged
        val firstAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "machan",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = promoter.isLearnedWord("machan") || promoter.isStaged("machan"),
            isLearnedOrStagedWord = promoter.isLearnedWord("machan") || promoter.isStaged("machan"),
            topSuggestionWord = "machine",
            topSuggestionScore = 130,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = null,
            normalizedScore = 0.30f,
            baseThreshold = 0.185f
        )
        assertFalse(firstAutoCorrect)
        promoter.recordCommittedWord("machan", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        assertTrue(promoter.isStaged("machan"))

        // 2nd typing: staged word is protected even against high-score or whitelisted English guesses
        val secondAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "machan",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = promoter.isLearnedWord("machan") || promoter.isStaged("machan"),
            isLearnedOrStagedWord = promoter.isLearnedWord("machan") || promoter.isStaged("machan"),
            topSuggestionWord = "machine",
            topSuggestionScore = 220,
            isTopSuggestionWhitelist = true,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = null,
            normalizedScore = 0.90f,
            baseThreshold = 0.185f
        )
        assertFalse(secondAutoCorrect)
        promoter.recordCommittedWord("machan", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = true)
        assertTrue(promoter.isLearnedWord("machan"))
    }

    @Test
    fun plausibleTanglishFirstAttemptDoesNotAutoCorrectToEnglishWord() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "wardan",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "warden",
            topSuggestionScore = 190,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = 100,
            normalizedScore = 0.72f,
            baseThreshold = 0.185f
        )

        assertFalse(
            "Plausible Tanglish word on first attempt must not auto-replace into English word",
            shouldAutoCorrect
        )
    }

    @Test
    fun mediumConfidenceNonTanglishGuessDoesNotAutoCorrectUnderRaisedThreshold() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "wrden",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "warden",
            topSuggestionScore = 160,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = 90,
            normalizedScore = 0.55f,
            baseThreshold = 0.185f
        )

        assertFalse(
            "Medium-confidence guess below raised 0.62 threshold must stay as Candidate",
            shouldAutoCorrect
        )
    }

    @Test
    fun highConfidenceNonTanglishTypoStillAutoCorrects() {
        val shouldAutoCorrect = ConservativeAutocorrectPolicy.shouldAutoCorrect(
            typedWord = "wrden",
            isCorrectionEnabled = true,
            isKnownOrLearnedWord = false,
            isLearnedOrStagedWord = false,
            topSuggestionWord = "warden",
            topSuggestionScore = 210,
            isTopSuggestionWhitelist = false,
            isTopSuggestionShortcut = false,
            isTopSuggestionAllowedBySpaceFilter = true,
            runnerUpScore = 90,
            normalizedScore = 0.75f,
            baseThreshold = 0.185f
        )

        assertTrue("High-confidence non-Tanglish typo should still auto-correct", shouldAutoCorrect)
    }
}
