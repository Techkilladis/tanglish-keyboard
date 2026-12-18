package org.futo.inputmethod.latin.tanglish

import org.futo.inputmethod.latin.Dictionary
import org.futo.inputmethod.latin.DictionaryFacilitatorImpl
import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import org.futo.inputmethod.latin.SwipeDecoderDictionary
import org.futo.inputmethod.latin.SwipeLearnedWordHelper
import org.futo.inputmethod.latin.uix.PersonalWord
import org.futo.inputmethod.latin.uix.SCRIPT_MODE_SETTING
import org.futo.inputmethod.latin.uix.ScriptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaurashtraLexiconCoexistenceTest {
    private val keyLayout = SwipeLearnedWordHelper.SwipeKeyLayout(
        letters = "adkiv",
        xs = listOf(0.05f, 0.25f, 0.65f, 0.70f, 0.40f),
        ys = listOf(0.50f, 0.50f, 0.50f, 0.20f, 0.80f)
    )

    @Test
    fun romanizedModeCoexistenceSurfacesEnglishTanglishAndSaurashtraCandidates() {
        val facilitator = DictionaryFacilitatorImpl()
        facilitator.setPersonalDictionaryWordsProviderForTesting {
            listOf(
                PersonalWord(word = "da", frequency = 250, locale = null, appId = 0, shortcut = null),
                PersonalWord(word = "kappo", frequency = 250, locale = null, appId = 0, shortcut = null)
            )
        }
        facilitator.promoteLearnedWordForTesting("ki")
        facilitator.promoteLearnedWordForTesting("vanakkam")
        SwipeDecoderDictionary.learnedWordsProvider = { facilitator.learnedWordsForSwipe }

        val scriptMode = ScriptMode.fromStorageValue(
            ScriptMode.storageValueForTransliteration(false)
        )
        assertEquals(ScriptMode.ROMANIZED, scriptMode)
        assertEquals(ScriptMode.ROMANIZED.storageValue, SCRIPT_MODE_SETTING.default)

        // 2-letter Slide Typing matches Saurashtra word "da" from Personal Dictionary
        // alongside neural decoder outputs for English ("do") and Tanglish ("vanakkam").
        val daGesture = listOf(
            SwipeLearnedWordHelper.Point(0.25f, 0.50f),
            SwipeLearnedWordHelper.Point(0.05f, 0.50f)
        )
        val twoLetterMatches = SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(
            daGesture,
            keyLayout,
            SwipeDecoderDictionary.learnedWordsProvider?.invoke().orEmpty()
        )
        assertEquals(listOf("da"), twoLetterMatches)

        val mergedSwipeWords = SwipeLearnedWordHelper.mergeSwipeCandidates(
            decoderOutputs = listOf("do", "vanakkam", "kappo"),
            twoLetterMatches = twoLetterMatches
        )
        assertEquals(listOf("do", "vanakkam", "kappo", "da"), mergedSwipeWords)

        val batchSuggestedWords = buildBatchSuggestedWords(mergedSwipeWords)
        val builder = TransliterationSuggestionBuilder(facilitator.tamilTransliterationEngine)
        val romanizedBatch = builder.applyToSuggestedWords(
            suggestedWords = batchSuggestedWords,
            scriptMode = scriptMode,
            previousWord = null
        )
        assertEquals(
            listOf("do", "vanakkam", "kappo", "da"),
            romanizedBatch.mSuggestedWordInfoList.map { it.mWord }
        )

        // Tap-typing a Saurashtra word in Romanized Mode keeps it untouched.
        val tapSuggestedWords = buildTapSuggestedWords(
            typedWord = "kappo",
            extraCandidates = listOf("keep", "vanakkam")
        )
        val romanizedTap = builder.applyToSuggestedWords(
            suggestedWords = tapSuggestedWords,
            scriptMode = scriptMode,
            previousWord = null
        )
        assertEquals(
            listOf("kappo", "keep", "vanakkam"),
            romanizedTap.mSuggestedWordInfoList.map { it.mWord }
        )
    }

    @Test
    fun transliterationModePreservesSaurashtraLiteralFallbackWithoutSaurashtraScriptOrTamilRegression() {
        val facilitator = DictionaryFacilitatorImpl()
        facilitator.setPersonalDictionaryWordsProviderForTesting {
            listOf(
                PersonalWord(word = "da", frequency = 250, locale = null, appId = 0, shortcut = null),
                PersonalWord(word = "kappo", frequency = 250, locale = null, appId = 0, shortcut = null)
            )
        }
        facilitator.promoteLearnedWordForTesting("ki")
        SwipeDecoderDictionary.learnedWordsProvider = { facilitator.learnedWordsForSwipe }

        val scriptMode = ScriptMode.fromStorageValue(
            ScriptMode.storageValueForTransliteration(true)
        )
        assertEquals(ScriptMode.TRANSLITERATION, scriptMode)

        val builder = TransliterationSuggestionBuilder(facilitator.tamilTransliterationEngine)

        // 1. Tap-typing a Saurashtra word keeps Latin Literal Fallback and emits no Saurashtra script.
        val tapSaurashtra = builder.applyToSuggestedWords(
            suggestedWords = buildTapSuggestedWords(typedWord = "kappo"),
            scriptMode = scriptMode,
            previousWord = null
        )
        val tapWords = tapSaurashtra.mSuggestedWordInfoList.map { it.mWord }
        assertTrue("Literal Fallback 'kappo' should remain in strip: $tapWords", tapWords.contains("kappo"))
        assertFalse(
            "Saurashtra Unicode block must never be generated: $tapWords",
            tapWords.any { containsSaurashtraScript(it) }
        )

        // 2. Slide Typing a 2-letter Saurashtra word from the unified Lexicon keeps Literal Fallback
        // in Transliteration Mode without generating Saurashtra script.
        val kiGesture = listOf(
            SwipeLearnedWordHelper.Point(0.65f, 0.50f),
            SwipeLearnedWordHelper.Point(0.70f, 0.20f)
        )
        val twoLetterMatches = SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(
            kiGesture,
            keyLayout,
            SwipeDecoderDictionary.learnedWordsProvider?.invoke().orEmpty()
        )
        assertEquals(listOf("ki"), twoLetterMatches)

        val swipeSaurashtra = builder.applyToSuggestedWords(
            suggestedWords = buildBatchSuggestedWords(twoLetterMatches),
            scriptMode = scriptMode,
            previousWord = null
        )
        val swipeSaurashtraWords = swipeSaurashtra.mSuggestedWordInfoList.map { it.mWord }
        assertTrue(
            "Literal Fallback 'ki' should remain visible in Transliteration Mode: $swipeSaurashtraWords",
            swipeSaurashtraWords.contains("ki")
        )
        assertFalse(
            "Saurashtra Unicode block must never be generated: $swipeSaurashtraWords",
            swipeSaurashtraWords.any { containsSaurashtraScript(it) }
        )

        // 3. Tamil transliteration in Transliteration Mode continues to work for Tanglish words.
        val tapTanglish = builder.applyToSuggestedWords(
            suggestedWords = buildTapSuggestedWords(typedWord = "vanakkam"),
            scriptMode = scriptMode,
            previousWord = null
        )
        val tanglishWords = tapTanglish.mSuggestedWordInfoList.map { it.mWord }
        assertEquals("vanakkam", tanglishWords.first())
        assertTrue("Expected Tamil transliteration வணக்கம் in $tanglishWords", tanglishWords.contains("வணக்கம்"))
    }

    private fun buildBatchSuggestedWords(words: List<String>): SuggestedWords {
        val infos = ArrayList(words.mapIndexed { index, word ->
            SuggestedWordInfo(
                word,
                "",
                1200 - index * 100,
                SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_USER_TYPED,
                SuggestedWordInfo.NOT_AN_INDEX,
                SuggestedWordInfo.NOT_A_CONFIDENCE
            ).apply { mOriginatesFromSwipeModel = true }
        })
        return SuggestedWords(
            infos,
            null,
            infos.firstOrNull(),
            true,
            false,
            false,
            SuggestedWords.INPUT_STYLE_TAIL_BATCH,
            1
        )
    }

    private fun buildTapSuggestedWords(
        typedWord: String,
        extraCandidates: List<String> = emptyList()
    ): SuggestedWords {
        val typedInfo = SuggestedWordInfo(
            typedWord,
            "",
            1,
            SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val infos = ArrayList<SuggestedWordInfo>(1 + extraCandidates.size)
        infos.add(typedInfo)
        extraCandidates.forEachIndexed { index, word ->
            infos.add(
                SuggestedWordInfo(
                    word,
                    "",
                    1000 - index * 100,
                    SuggestedWordInfo.KIND_CORRECTION,
                    Dictionary.DICTIONARY_USER_TYPED,
                    SuggestedWordInfo.NOT_AN_INDEX,
                    SuggestedWordInfo.NOT_A_CONFIDENCE
                )
            )
        }
        return SuggestedWords(
            infos,
            null,
            typedInfo,
            true,
            false,
            false,
            SuggestedWords.INPUT_STYLE_TYPING,
            1
        )
    }

    private fun containsSaurashtraScript(text: String): Boolean {
        return text.any { ch -> ch in '\uA880'..'\uA8DF' }
    }
}
