package org.futo.inputmethod.latin.inputlogic

import org.futo.inputmethod.latin.LastComposedWord
import org.futo.inputmethod.latin.tanglish.TamilTransliterationEngine
import org.futo.inputmethod.latin.tanglish.TransliterationSuggestionBuilder
import org.futo.inputmethod.latin.uix.ScriptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransliterationBackspacePolicyTest {
    @Test
    fun preSpaceBackspaceInTransliterationModeEditsLatinBufferAndRefreshesTamilCandidates() {
        val action = TransliterationBackspacePolicy.resolveAction(
            isComposingWord = true,
            hasSelection = false,
            canRevertAutoReplacement = false
        )
        assertEquals(TransliterationBackspacePolicy.BackspaceAction.EDIT_COMPOSING_BUFFER, action)

        val builder = TransliterationSuggestionBuilder(TamilTransliterationEngine())
        val beforeBackspace = builder.buildStripCandidates(
            scriptMode = ScriptMode.TRANSLITERATION,
            typedWord = "vanakkam",
            previousWord = null,
            baseCandidates = listOf("vanakkam"),
            isBatchMode = false
        )
        val afterBackspace = builder.buildStripCandidates(
            scriptMode = ScriptMode.TRANSLITERATION,
            typedWord = "vanakkam".dropLast(1),
            previousWord = null,
            baseCandidates = listOf("vanakka"),
            isBatchMode = false
        )

        assertTrue(beforeBackspace.isTransliterated)
        assertTrue(afterBackspace.isTransliterated)
        assertEquals("vanakka", afterBackspace.candidates.first().word)
        assertTrue(afterBackspace.candidates.first().isLiteralFallback)
        assertFalse(
            "Tamil candidates must refresh when Latin composing buffer changes",
            beforeBackspace.candidates.drop(1).map { it.word } ==
                afterBackspace.candidates.drop(1).map { it.word }
        )
    }

    @Test
    fun postSpaceBackspaceInTransliterationModeDeletesTamilCharsOneByOneWithoutRevertingToLatin() {
        val canRevertAfterDeactivation = TransliterationBackspacePolicy.canRevertAutoReplacement(
            isActive = false,
            commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
            backspaceUndoesAutocorrect = true,
            typedWord = "vanakkam",
            committedWord = "வணக்கம்"
        )
        assertFalse("Normal post-Space Backspace must not revert to Latin", canRevertAfterDeactivation)

        val action = TransliterationBackspacePolicy.resolveAction(
            isComposingWord = false,
            hasSelection = false,
            canRevertAutoReplacement = canRevertAfterDeactivation
        )
        assertEquals(TransliterationBackspacePolicy.BackspaceAction.DELETE_COMMITTED_CHAR, action)

        var buffer = "வணக்கம் "
        val steps = mutableListOf<String>()
        while (buffer.isNotEmpty()) {
            val len = TransliterationBackspacePolicy.lastGraphemeLength(buffer)
            assertTrue("Expected positive grapheme length for '$buffer'", len > 0)
            buffer = buffer.dropLast(len)
            steps.add(buffer)
        }
        assertEquals(
            listOf("வணக்கம்", "வணக்க", "வணக்", "வண", "வ", ""),
            steps
        )
    }

    @Test
    fun instantBackspaceRevertTriggersOnlyImmediatelyAfterAutoReplacement() {
        val transliterationSpaceRevert = TransliterationBackspacePolicy.canRevertAutoReplacement(
            isActive = true,
            commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
            backspaceUndoesAutocorrect = true,
            typedWord = "vanakkam",
            committedWord = "வணக்கம்"
        )
        assertTrue("Immediate Backspace after Space auto-replacement in Transliteration Mode must revert to Latin", transliterationSpaceRevert)

        val autoReplacedRevert = TransliterationBackspacePolicy.canRevertAutoReplacement(
            isActive = true,
            commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
            backspaceUndoesAutocorrect = true,
            typedWord = "teh",
            committedWord = "the"
        )
        assertTrue("Auto-replacement in Romanized Mode must revert on immediate Backspace", autoReplacedRevert)
        assertEquals(
            TransliterationBackspacePolicy.BackspaceAction.REVERT_AUTO_REPLACEMENT,
            TransliterationBackspacePolicy.resolveAction(
                isComposingWord = false,
                hasSelection = false,
                canRevertAutoReplacement = autoReplacedRevert
            )
        )

        assertFalse(
            "Manual candidate pick must not trigger instant revert",
            TransliterationBackspacePolicy.canRevertAutoReplacement(
                isActive = true,
                commitType = LastComposedWord.COMMIT_TYPE_MANUAL_PICK,
                backspaceUndoesAutocorrect = true,
                typedWord = "vanakkam",
                committedWord = "வணக்கம்"
            )
        )
        assertFalse(
            "Unchanged typed word must not trigger instant revert",
            TransliterationBackspacePolicy.canRevertAutoReplacement(
                isActive = true,
                commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
                backspaceUndoesAutocorrect = true,
                typedWord = "machan",
                committedWord = "machan"
            )
        )
        assertFalse(
            "Deactivated commit must not trigger instant revert",
            TransliterationBackspacePolicy.canRevertAutoReplacement(
                isActive = false,
                commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
                backspaceUndoesAutocorrect = true,
                typedWord = "teh",
                committedWord = "the"
            )
        )
        assertFalse(
            "Disabled backspaceUndoesAutocorrect setting must not trigger instant revert",
            TransliterationBackspacePolicy.canRevertAutoReplacement(
                isActive = true,
                commitType = LastComposedWord.COMMIT_TYPE_DECIDED_WORD,
                backspaceUndoesAutocorrect = false,
                typedWord = "teh",
                committedWord = "the"
            )
        )
    }
}
