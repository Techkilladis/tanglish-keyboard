package org.futo.inputmethod.latin

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeLearnedWordHelperTest {
    private val layout = SwipeLearnedWordHelper.SwipeKeyLayout(
        letters = "aiknpu",
        xs = listOf(0.10f, 0.70f, 0.65f, 0.55f, 0.90f, 0.60f),
        ys = listOf(0.50f, 0.20f, 0.50f, 0.80f, 0.20f, 0.20f)
    )

    @Test
    fun twoLetterSaurashtraLearnedWordsMatchTwoKeyGesturesAndDeduplicateByCase() {
        val learnedWords = listOf("ki", "Ki", "ku", "pa", "avai")

        // Gesture from 'k' (0.65, 0.50) to 'i' (0.70, 0.20) matches "ki" once (case-insensitive)
        val kiGesture = listOf(
            SwipeLearnedWordHelper.Point(0.65f, 0.50f),
            SwipeLearnedWordHelper.Point(0.70f, 0.20f)
        )
        assertEquals(
            listOf("ki"),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(kiGesture, layout, learnedWords)
        )

        // Gesture visiting an intermediate key ('k' -> 'u' -> 'i') does not match 2-letter words
        val threeKeyGesture = listOf(
            SwipeLearnedWordHelper.Point(0.65f, 0.50f),
            SwipeLearnedWordHelper.Point(0.60f, 0.20f),
            SwipeLearnedWordHelper.Point(0.70f, 0.20f)
        )
        assertEquals(
            emptyList<String>(),
            SwipeLearnedWordHelper.decodeTwoLetterLearnedWords(threeKeyGesture, layout, learnedWords)
        )
    }

    @Test
    fun mergeSwipeCandidatesEliminatesCaseInsensitiveDuplicatesAcrossDecoderAndTwoLetterMatches() {
        val mergedWithoutCasingOverride = SwipeLearnedWordHelper.mergeSwipeCandidates(
            decoderOutputs = listOf("kin", "ki"),
            twoLetterMatches = listOf("Ki", "ku")
        )
        assertEquals(listOf("kin", "ki", "ku"), mergedWithoutCasingOverride)

        val preferred = mapOf("ki" to "Ki")
        val mergedWithCasingOverride = SwipeLearnedWordHelper.mergeSwipeCandidates(
            decoderOutputs = listOf("kin", "ki"),
            twoLetterMatches = listOf("KI", "ku"),
            preferredCasing = { word -> preferred[word.lowercase()] ?: word }
        )
        assertEquals(listOf("kin", "Ki", "ku"), mergedWithCasingOverride)
    }
}
