package org.futo.inputmethod.latin.personalization

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class InputFieldLearningPolicyTest {
    @Test
    fun generalTextFieldAllowsLearningWhenPersonalizedDictsEnabled() {
        assertTrue(
            InputFieldLearningPolicy.isLearningAllowed(
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
                imeOptions = 0,
                isCodeField = false,
                usePersonalizedDicts = true
            )
        )
    }

    @Test
    fun passwordEmailUrlAndNumberFieldsSuppressLearningAndStaging() {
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

        val promoted = mutableListOf<String>()
        val promoter = LearnedWordPromoter(
            locale = Locale.ENGLISH,
            isInBaseLexicon = { false },
            onPromoteWord = { promoted.add(it) }
        )

        for (inputType in sensitiveInputTypes) {
            val allowed = InputFieldLearningPolicy.isLearningAllowed(
                inputType = inputType,
                imeOptions = 0,
                isCodeField = false,
                usePersonalizedDicts = true
            )
            assertFalse("Expected learning suppressed for inputType=0x${inputType.toString(16)}", allowed)

            // Even repeated occurrences or explicit Candidate taps must never stage or promote
            assertEquals(
                LearnedWordPromoter.PromotionResult.SUPPRESSED,
                promoter.recordCommittedWord("secretword", wasAutoCapitalized = false, isExplicitCandidateTap = false, isLearningAllowed = allowed)
            )
            assertEquals(
                LearnedWordPromoter.PromotionResult.SUPPRESSED,
                promoter.recordCommittedWord("secretword", wasAutoCapitalized = false, isExplicitCandidateTap = true, isLearningAllowed = allowed)
            )
        }

        assertFalse(promoter.isStaged("secretword"))
        assertFalse(promoter.isLearnedWord("secretword"))
        assertTrue(promoted.isEmpty())
    }

    @Test
    fun noPersonalizedLearningImeFlagSuppressesLearning() {
        assertFalse(
            InputFieldLearningPolicy.isLearningAllowed(
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
                isCodeField = false,
                usePersonalizedDicts = true
            )
        )
    }
}
