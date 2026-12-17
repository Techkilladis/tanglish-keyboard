package org.futo.inputmethod.latin.personalization

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LearnedWordBackupEntry(
    val word: String,
    val frequency: Int
)

@Serializable
data class WordPairBackupEntry(
    val previousWord: String,
    val nextWord: String,
    val frequency: Int
)

@Serializable
data class PersonalizationBackupData(
    val version: Int = PersonalizationBackup.FORMAT_VERSION,
    val learnedWords: List<LearnedWordBackupEntry> = emptyList(),
    val wordPairContext: List<WordPairBackupEntry> = emptyList()
)

/**
 * Offline JSON export and import for Learned Words and Word-Pair Context.
 */
object PersonalizationBackup {
    const val FORMAT_VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    data class ImportResult(
        val learnedWordsImported: Int,
        val wordPairsImported: Int,
        val restoredWords: List<String> = emptyList()
    )

    fun exportToJson(
        promoter: LearnedWordPromoter,
        tracker: WordPairContextTracker
    ): String {
        val payload = PersonalizationBackupData(
            version = FORMAT_VERSION,
            learnedWords = promoter.exportLearnedWords(),
            wordPairContext = tracker.exportWordPairs()
        )
        return json.encodeToString(payload)
    }

    fun exportToFile(
        file: File,
        promoter: LearnedWordPromoter,
        tracker: WordPairContextTracker
    ) {
        file.parentFile?.mkdirs()
        file.writeText(exportToJson(promoter, tracker), Charsets.UTF_8)
    }

    fun importFromJson(
        rawJson: String,
        promoter: LearnedWordPromoter,
        tracker: WordPairContextTracker,
        replaceExisting: Boolean = false
    ): ImportResult {
        val payload = json.decodeFromString<PersonalizationBackupData>(rawJson)
        require(payload.version == FORMAT_VERSION) {
            "Unsupported personalization backup version: ${payload.version}"
        }
        val restoredWords = promoter.importLearnedWords(payload.learnedWords, replaceExisting)
        val importedPairs = tracker.importWordPairs(payload.wordPairContext, replaceExisting)
        return ImportResult(
            learnedWordsImported = restoredWords.size,
            wordPairsImported = importedPairs,
            restoredWords = restoredWords
        )
    }

    fun importFromFile(
        file: File,
        promoter: LearnedWordPromoter,
        tracker: WordPairContextTracker,
        replaceExisting: Boolean = false
    ): ImportResult =
        importFromJson(file.readText(Charsets.UTF_8), promoter, tracker, replaceExisting)
}
