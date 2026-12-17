package org.futo.inputmethod.latin.personalization

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * Determines whether personalized learning and Learned Word staging/promotion
 * are allowed for a given editor field configuration.
 */
object InputFieldLearningPolicy {
    @JvmStatic
    fun isLearningAllowed(
        inputType: Int,
        imeOptions: Int,
        isCodeField: Boolean,
        usePersonalizedDicts: Boolean
    ): Boolean {
        if (!usePersonalizedDicts || isCodeField) return false
        if ((imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false

        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        if (inputClass != InputType.TYPE_CLASS_TEXT) return false

        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_PASSWORD &&
            variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD &&
            variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD &&
            variation != InputType.TYPE_TEXT_VARIATION_URI &&
            variation != InputType.TYPE_TEXT_VARIATION_PHONETIC
    }
}
