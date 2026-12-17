package org.futo.inputmethod.updates

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.futo.inputmethod.latin.uix.dataStore
import org.futo.inputmethod.latin.uix.getSetting
import org.futo.inputmethod.latin.BuildConfig

const val UPDATE_URL = GITHUB_LATEST_RELEASE_URL

suspend fun checkForUpdate(): UpdateResult? {
    if(!BuildConfig.UPDATE_CHECKING || !BuildConfig.UPDATE_CHECKING_NETWORK) return null

    return withContext(Dispatchers.IO) {
        GitHubReleaseClient.fetchLatestRelease()
    }
}

const val AUTO_CHECK_INTERVAL_MS = 1000L * 60L * 60L * 24L
const val UPDATE_PROMPT_SNOOZE_MS = 1000L * 60L * 60L * 24L

suspend fun checkForUpdateAndSaveToPreferences(context: Context): Boolean {
    val updateResult = checkForUpdate()
    val now = System.currentTimeMillis()
    if(updateResult != null) {
        withContext(Dispatchers.IO) {
            context.dataStore.edit {
                it[LAST_UPDATE_CHECK_RESULT] = Json.encodeToString(updateResult)
                it[LAST_UPDATE_CHECK_FAILED] = false
                it[LAST_UPDATE_CHECK_TIME] = now
                it[DEFER_MANUAL_UPDATE_UNTIL] = now + MANUAL_UPDATE_PERIOD_MS
            }
        }
        return true
    } else {
        context.dataStore.edit {
            it[LAST_UPDATE_CHECK_FAILED] = true
            it[LAST_UPDATE_CHECK_TIME] = now

            if(it[DEFER_MANUAL_UPDATE_UNTIL] == null) {
                it[DEFER_MANUAL_UPDATE_UNTIL] = now + MANUAL_UPDATE_PERIOD_MS
            }
        }

        return false
    }
}

suspend fun checkForUpdateOnLaunchIfNeeded(context: Context): UpdateResult? {
    if(!BuildConfig.UPDATE_CHECKING || !BuildConfig.UPDATE_CHECKING_NETWORK) return null

    val now = System.currentTimeMillis()
    val lastCheckTime = context.getSetting(LAST_UPDATE_CHECK_TIME, 0L)
    if (now - lastCheckTime >= AUTO_CHECK_INTERVAL_MS) {
        checkForUpdateAndSaveToPreferences(context)
    }

    val saved = retrieveSavedLastUpdateCheckResult(context) ?: return null
    if (!saved.isNewer()) return null

    val snoozedVersion = context.getSetting(UPDATE_PROMPT_SNOOZED_VERSION, 0)
    val snoozedUntil = context.getSetting(UPDATE_PROMPT_SNOOZED_UNTIL, 0L)
    if (snoozedVersion == saved.nextVersion && now < snoozedUntil) {
        return null
    }
    return saved
}

suspend fun snoozeUpdatePrompt(context: Context, versionCode: Int) {
    context.dataStore.edit {
        it[UPDATE_PROMPT_SNOOZED_VERSION] = versionCode
        it[UPDATE_PROMPT_SNOOZED_UNTIL] = System.currentTimeMillis() + UPDATE_PROMPT_SNOOZE_MS
    }
}

suspend fun retrieveSavedLastUpdateCheckResult(context: Context): UpdateResult? {
    if(!BuildConfig.UPDATE_CHECKING) return null

    return UpdateResult.fromString(context.getSetting(LAST_UPDATE_CHECK_RESULT, ""))
}

const val JOB_ID: Int = 15782788
fun scheduleUpdateCheckingJob(context: Context) {
    if(!BuildConfig.UPDATE_CHECKING_NETWORK) return

    val jobScheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

    if(jobScheduler.getPendingJob(JOB_ID) != null) {
        Log.i("UpdateChecking", "Job already scheduled, no need to do anything")
        return
    }

    var jobInfoBuilder = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckingService::class.java))
        .setPeriodic(1000L * 60L * 60L * 12L) // every 12 hours
        //.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED) // on unmetered Wi-Fi
        .setPersisted(true) // persist after reboots

    // Update checking has minimum priority
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        jobInfoBuilder = jobInfoBuilder.setPriority(JobInfo.PRIORITY_MIN)
    }

    jobScheduler.schedule(jobInfoBuilder.build())
}