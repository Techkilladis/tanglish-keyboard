package org.futo.inputmethod.latin.uix

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptModeTest {
    @Test
    fun defaultScriptModeIsRomanizedAndToggleSwitchesBetweenModes() {
        val initial = ScriptMode.fromStorageValue(null)
        assertEquals(ScriptMode.ROMANIZED, initial)
        assertEquals("EN", initial.pillLabel)

        val toggled = initial.toggle()
        assertEquals(ScriptMode.TRANSLITERATION, toggled)
        assertEquals("தமிழ்", toggled.pillLabel)

        val restored = ScriptMode.fromStorageValue(toggled.storageValue)
        assertEquals(ScriptMode.TRANSLITERATION, restored)
        assertEquals(ScriptMode.ROMANIZED, restored.toggle())
    }
}
