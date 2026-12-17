package org.futo.inputmethod.latin

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.futo.ml.inference.SwipeDecoder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SwipeDecoderInitAndroidTest {
    @Test
    fun swipeDecoderInitializesWithNormalizedScoringAsset() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val encoderPath = SwipeDecoderDictionary.getFilePath(
            context,
            "futo-swipe/honorable_sturgeon/model_fp32.pte"
        )
        val scoringPath = SwipeDecoderDictionary.getFilePath(
            context,
            "futo-swipe/scoring.json"
        )

        val scoringFile = File(scoringPath)
        assertTrue("Extracted scoring.json must exist", scoringFile.exists())
        assertFalse("Extracted scoring.json must not contain CRLF", scoringFile.readText().contains('\r'))

        SwipeDecoder(
            encoderPath = encoderPath,
            beamWidth = SwipeDecoderDictionary.BeamValues.highestBeam,
            useExpansion = false,
            scoringPath = scoringPath
        ).use { decoder ->
            assertTrue("SwipeDecoder should report scoring values", decoder.scoring.beta > 0f)
        }
    }
}
