package org.futo.inputmethod.latin.uix

import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.settings.pages.LanguageSettingsLite
import org.futo.inputmethod.latin.uix.settings.pages.LanguageSettingsTop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun actionBarDoesNotExposeScriptModeTogglePill() {
        val actionBarClass = Class.forName("org.futo.inputmethod.latin.uix.ActionBarKt")
        val hasPillMethod = actionBarClass.declaredMethods.any { it.name == "ScriptModeTogglePill" }
        assertFalse("ScriptModeTogglePill should be removed from ActionBar", hasPillMethod)
    }

    @Test
    fun scriptModeSettingDefaultsToRomanizedAndMapsToggleBoolean() {
        assertEquals(ScriptMode.ROMANIZED.storageValue, SCRIPT_MODE_SETTING.default)
        assertFalse(ScriptMode.isTransliterationEnabled(SCRIPT_MODE_SETTING.default))

        val enabledStorage = ScriptMode.storageValueForTransliteration(true)
        assertEquals(ScriptMode.TRANSLITERATION, ScriptMode.fromStorageValue(enabledStorage))
        assertTrue(ScriptMode.isTransliterationEnabled(enabledStorage))

        val disabledStorage = ScriptMode.storageValueForTransliteration(false)
        assertEquals(ScriptMode.ROMANIZED, ScriptMode.fromStorageValue(disabledStorage))
        assertFalse(ScriptMode.isTransliterationEnabled(disabledStorage))
    }

    @Test
    fun languageSettingsExposeScriptModeToggle() {
        val expectedTitle = R.string.language_settings_tamil_transliteration_title
        assertTrue(
            "LanguageSettingsTop should expose Tamil Transliteration toggle",
            LanguageSettingsTop.any { it.name == expectedTitle }
        )
        assertTrue(
            "LanguageSettingsLite should expose Tamil Transliteration toggle",
            LanguageSettingsLite.settings.any { it.name == expectedTitle }
        )
    }
}
