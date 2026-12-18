package org.futo.inputmethod.latin.uix

/**
 * Output script setting controlling whether Tanglish input commits in Latin letters
 * ([ROMANIZED]) or Tamil script ([TRANSLITERATION]) while preserving the QWERTY key layout.
 */
enum class ScriptMode(
    val storageValue: String,
    val pillLabel: String
) {
    ROMANIZED(storageValue = "romanized", pillLabel = "EN"),
    TRANSLITERATION(storageValue = "transliteration", pillLabel = "தமிழ்");

    fun toggle(): ScriptMode = when (this) {
        ROMANIZED -> TRANSLITERATION
        TRANSLITERATION -> ROMANIZED
    }

    companion object {
        fun fromStorageValue(value: String?): ScriptMode =
            entries.firstOrNull { it.storageValue == value } ?: ROMANIZED

        fun isTransliterationEnabled(value: String?): Boolean =
            fromStorageValue(value) == TRANSLITERATION

        fun storageValueForTransliteration(enabled: Boolean): String =
            if (enabled) TRANSLITERATION.storageValue else ROMANIZED.storageValue
    }
}
