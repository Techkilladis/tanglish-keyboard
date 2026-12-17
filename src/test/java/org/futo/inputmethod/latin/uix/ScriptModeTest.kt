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

    @Test
    fun controllerPersistsAcrossSessionsAndPreservesQwertyLayout() {
        var persistedValue: String? = null
        val firstSession = ScriptModeController(
            readStoredValue = { persistedValue },
            writeStoredValue = { persistedValue = it }
        )

        assertEquals(ScriptMode.ROMANIZED, firstSession.currentMode)
        assertEquals("qwerty", firstSession.resolveLayoutSetName("qwerty"))

        val afterToggle = firstSession.toggle()
        assertEquals(ScriptMode.TRANSLITERATION, afterToggle)
        assertEquals("transliteration", persistedValue)
        assertEquals("qwerty", firstSession.resolveLayoutSetName("qwerty"))

        val nextSession = ScriptModeController(
            readStoredValue = { persistedValue },
            writeStoredValue = { persistedValue = it }
        )
        assertEquals(ScriptMode.TRANSLITERATION, nextSession.currentMode)
        assertEquals("qwerty", nextSession.resolveLayoutSetName("qwerty"))
    }
}
