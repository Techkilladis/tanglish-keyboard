package org.futo.inputmethod.latin.inputlogic

import org.futo.inputmethod.latin.LastComposedWord
import java.text.BreakIterator

/**
 * Routing policy for Backspace in Transliteration Mode and Romanized Mode.
 */
object TransliterationBackspacePolicy {
    enum class BackspaceAction {
        EDIT_COMPOSING_BUFFER,
        REVERT_AUTO_REPLACEMENT,
        DELETE_COMMITTED_CHAR
    }

    @JvmStatic
    fun canRevertAutoReplacement(
        isActive: Boolean,
        commitType: Int,
        isTransliterationCommit: Boolean,
        backspaceUndoesAutocorrect: Boolean,
        typedWord: String?,
        committedWord: String?
    ): Boolean = isActive &&
        commitType == LastComposedWord.COMMIT_TYPE_DECIDED_WORD &&
        !isTransliterationCommit &&
        backspaceUndoesAutocorrect &&
        ConservativeAutocorrectPolicy.canRevertAutoCorrection(typedWord, committedWord)

    @JvmStatic
    fun resolveAction(
        isComposingWord: Boolean,
        hasSelection: Boolean,
        canRevertAutoReplacement: Boolean
    ): BackspaceAction = when {
        isComposingWord && !hasSelection -> BackspaceAction.EDIT_COMPOSING_BUFFER
        canRevertAutoReplacement -> BackspaceAction.REVERT_AUTO_REPLACEMENT
        else -> BackspaceAction.DELETE_COMMITTED_CHAR
    }

    @JvmStatic
    fun lastGraphemeLength(textBeforeCursor: CharSequence?): Int {
        if (textBeforeCursor.isNullOrEmpty()) return 0
        val breakIterator = BreakIterator.getCharacterInstance()
        breakIterator.setText(textBeforeCursor.toString())
        val end = breakIterator.last()
        val start = breakIterator.previous()
        return if (start != BreakIterator.DONE && end > start) end - start else 1
    }
}
