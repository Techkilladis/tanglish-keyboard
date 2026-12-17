package org.futo.inputmethod.latin.uix.settings.pages

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import org.futo.inputmethod.latin.DictionaryFacilitatorImpl
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.personalization.LearnedWordPromoter
import org.futo.inputmethod.latin.personalization.PersonalizationBackup
import org.futo.inputmethod.latin.personalization.WordPairContextTracker
import org.futo.inputmethod.latin.settings.Settings
import org.futo.inputmethod.latin.uix.USE_TRANSFORMER_FINETUNING
import org.futo.inputmethod.latin.uix.settings.NavigationItem
import org.futo.inputmethod.latin.uix.settings.NavigationItemStyle
import org.futo.inputmethod.latin.uix.settings.Tip
import org.futo.inputmethod.latin.uix.settings.UserSettingsMenu
import org.futo.inputmethod.latin.uix.settings.useSharedPrefsBool
import org.futo.inputmethod.latin.uix.settings.userSettingDecorationOnly
import org.futo.inputmethod.latin.uix.settings.userSettingNavigationItem
import org.futo.inputmethod.latin.uix.settings.userSettingToggleDataStore
import org.futo.inputmethod.latin.uix.settings.userSettingToggleSharedPrefs
import java.io.File
import java.util.Locale

private val visibilityCheckLMEnabled = @Composable {
    useSharedPrefsBool(Settings.PREF_KEY_USE_TRANSFORMER_LM, true).value
}

val PredictiveTextMenu = UserSettingsMenu(
    title = R.string.prediction_settings_title,
    navPath = "predictiveText", registerNavPath = true,
    settings = listOf(
        userSettingToggleSharedPrefs(
            title = R.string.prediction_settings_transformer,
            key = Settings.PREF_KEY_USE_TRANSFORMER_LM,
            default = { true }
        ),

        // if(transformerLmEnabled) {
        //userSettingToggleDataStore(
        //    title = R.string.prediction_settings_transformer_finetuning,
        //    subtitle = R.string.prediction_settings_transformer_finetuning_subtitle,
        //    setting = USE_TRANSFORMER_FINETUNING
        //).copy(visibilityCheck = visibilityCheckLMEnabled),

        userSettingNavigationItem(
            title = R.string.prediction_settings_transformer_models,
            style = NavigationItemStyle.HomeTertiary,
            navigateTo = "models",
            icon = R.drawable.cpu
        ).copy(visibilityCheck = visibilityCheckLMEnabled),

        userSettingNavigationItem(
            title = R.string.prediction_settings_transformer_advanced_params,
            style = NavigationItemStyle.HomeSecondary,
            navigateTo = "advancedparams",
            icon = R.drawable.code
        ).copy(visibilityCheck = visibilityCheckLMEnabled),

        userSettingDecorationOnly { Tip(stringResource(R.string.prediction_settings_transformer_alpha_notice)) }
            .copy(visibilityCheck = visibilityCheckLMEnabled),
        // }

        userSettingNavigationItem(
            title = R.string.edit_personal_dictionary,
            style = NavigationItemStyle.HomePrimary,
            icon = R.drawable.book,
            navigate = { nav ->
                nav.navigate("pdict")
            }
        ),

        userSettingNavigationItem(
            title = R.string.prediction_settings_word_blacklist,
            style = NavigationItemStyle.HomeSecondary,
            icon = R.drawable.file_text,
            navigateTo = "blacklist"
        ),

        // TODO: It doesn't make a lot of sense in the case of having autocorrect on but show_suggestions off
        userSettingToggleSharedPrefs(
            title = R.string.auto_correction,
            subtitle = R.string.auto_correction_summary,
            key = Settings.PREF_AUTO_CORRECTION,
            default = {true},
            icon = {
                Icon(painterResource(id = R.drawable.icon_spellcheck), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f))
            }
        ).copy(searchTags = R.string.auto_correction_tags),

        userSettingToggleSharedPrefs(
            title = R.string.prediction_settings_smart_keyhit_detection,
            subtitle = R.string.prediction_settings_smart_keyhit_detection_subtitle,
            key = Settings.PREF_USE_DICT_KEY_BOOSTING,
            default = {true}
        ),

        userSettingToggleSharedPrefs(
            title = R.string.prefs_show_suggestions,
            subtitle = R.string.prefs_show_suggestions_summary,
            key = Settings.PREF_SHOW_SUGGESTIONS,
            default = {true}
        ),

        userSettingToggleSharedPrefs(
            title = R.string.use_personalized_dicts,
            subtitle = R.string.use_personalized_dicts_summary,
            key = Settings.PREF_KEY_USE_PERSONALIZED_DICTS,
            default = {true}
        ),

        //if(!transformerLmEnabled) {
        userSettingToggleSharedPrefs(
            title = R.string.bigram_prediction,
            subtitle = R.string.bigram_prediction_summary,
            key = Settings.PREF_BIGRAM_PREDICTIONS,
            default = { booleanResource(R.bool.config_default_next_word_prediction) }
        ).copy(visibilityCheck = {
            // Opposite of visibilityCheckLMEnabled
            !useSharedPrefsBool(Settings.PREF_KEY_USE_TRANSFORMER_LM, true).value
        }),
        //}

        userSettingDecorationOnly {
            PersonalizationBackupSettingsSection()
        }
    )
)

@Composable
private fun PersonalizationBackupSettingsSection() {
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            val tempFile = File.createTempFile("personalization_export_", ".json", context.cacheDir)
            try {
                val activeFacilitator = DictionaryFacilitatorImpl.getActiveInstance()
                if (activeFacilitator != null) {
                    activeFacilitator.exportPersonalizationBackupToFile(tempFile)
                } else {
                    val stateFile = File(context.filesDir, DictionaryFacilitatorImpl.PERSONALIZATION_STATE_FILENAME)
                    if (stateFile.exists()) {
                        stateFile.copyTo(tempFile, overwrite = true)
                    } else {
                        PersonalizationBackup.exportToFile(
                            tempFile,
                            LearnedWordPromoter(locale = Locale.getDefault(), isInBaseLexicon = { false }, onPromoteWord = {}),
                            WordPairContextTracker()
                        )
                    }
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                }
                Toast.makeText(context, "Personalization backup exported", Toast.LENGTH_SHORT).show()
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            val tempFile = File.createTempFile("personalization_import_", ".json", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { out -> input.copyTo(out) }
                }
                val activeFacilitator = DictionaryFacilitatorImpl.getActiveInstance()
                val result = if (activeFacilitator != null) {
                    activeFacilitator.importPersonalizationBackupFromFile(tempFile, false)
                } else {
                    val stateFile = File(context.filesDir, DictionaryFacilitatorImpl.PERSONALIZATION_STATE_FILENAME)
                    val promoter = LearnedWordPromoter(locale = Locale.getDefault(), isInBaseLexicon = { false }, onPromoteWord = {})
                    val tracker = WordPairContextTracker()
                    if (stateFile.exists()) {
                        PersonalizationBackup.importFromFile(stateFile, promoter, tracker, false)
                    }
                    val importResult = PersonalizationBackup.importFromFile(tempFile, promoter, tracker, false)
                    PersonalizationBackup.exportToFile(stateFile, promoter, tracker)
                    importResult
                }
                Toast.makeText(
                    context,
                    "Imported ${result.learnedWordsImported} words and ${result.wordPairsImported} word pairs",
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    NavigationItem(
        title = "Export personalization backup",
        subtitle = "Save learned words and word-pair context to JSON",
        style = NavigationItemStyle.HomeSecondary,
        navigate = {
            exportLauncher.launch("tanglish-personalization-backup.json")
        }
    )

    NavigationItem(
        title = "Import personalization backup",
        subtitle = "Restore learned words and word-pair context from JSON",
        style = NavigationItemStyle.HomeTertiary,
        navigate = {
            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    )
}