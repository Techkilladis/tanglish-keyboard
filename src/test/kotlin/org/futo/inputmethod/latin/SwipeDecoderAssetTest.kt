package org.futo.inputmethod.latin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class SwipeDecoderAssetTest {
    @Test
    fun normalizeAssetTextConvertsCrlfToLfForJsonOnly() {
        val crlfJson = "{\r\n  \"fallback\": {\r\n    \"gamma\": 0.4\r\n  }\r\n}\r\n"
        val normalized = SwipeDecoderDictionary.normalizeAssetText("futo-swipe/scoring.json", crlfJson)
        assertFalse(normalized.contains('\r'))
        assertEquals("{\n  \"fallback\": {\n    \"gamma\": 0.4\n  }\n}\n", normalized)

        val binaryLike = "abc\r\ndef"
        assertEquals(binaryLike, SwipeDecoderDictionary.normalizeAssetText("futo-swipe/vocab.txt", binaryLike))
    }

    @Test
    fun bundledScoringJsonNormalizesWithoutCarriageReturns() {
        val scoringFile = File("java/assets/futo-swipe/scoring.json")
        if (scoringFile.exists()) {
            val normalized = SwipeDecoderDictionary.normalizeAssetText(
                "futo-swipe/scoring.json",
                scoringFile.readText()
            )
            assertFalse(normalized.contains('\r'))
        }
    }
}
