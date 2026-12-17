package org.futo.inputmethod.latin.tanglish

import org.junit.Assert.assertTrue
import org.junit.Test

class TamilTransliteratorTest {
    @Test
    fun convertsCommonTanglishWordsToTamilScriptCandidates() {
        val transliterator = TamilTransliterator()

        assertTrue(transliterator.transliterate("vanakkam").contains("வணக்கம்"))
        assertTrue(transliterator.transliterate("amma").contains("அம்மா"))
        assertTrue(transliterator.transliterate("nandri").contains("நன்றி"))
        assertTrue(transliterator.transliterate("thamizh").contains("தமிழ்"))
        assertTrue(transliterator.transliterate("eppadi").contains("எப்படி"))
    }
}
