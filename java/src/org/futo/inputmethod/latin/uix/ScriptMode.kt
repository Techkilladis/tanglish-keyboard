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
    }
}

/**
 * Manages persistent [ScriptMode] state without altering the QWERTY key layout.
 */
class ScriptModeController(
    private val readStoredValue: () -> String?,
    private val writeStoredValue: (String) -> Unit
) {
    var currentMode: ScriptMode = ScriptMode.fromStorageValue(readStoredValue())
        private set

    fun toggle(): ScriptMode {
        currentMode = currentMode.toggle()
        writeStoredValue(currentMode.storageValue)
        return currentMode
    }

    fun resolveLayoutSetName(baseLayoutSetName: String): String = baseLayoutSetName
}
