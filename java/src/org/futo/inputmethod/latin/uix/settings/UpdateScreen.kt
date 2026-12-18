package org.futo.inputmethod.latin.uix.settings

import android.app.Activity
import android.app.PendingIntent.FLAG_MUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.app.PendingIntent.getBroadcast
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.InfoDialog
import org.futo.inputmethod.latin.uix.getSetting
import org.futo.inputmethod.updates.ApkDownloadOutcome
import org.futo.inputmethod.updates.ApkDownloader
import org.futo.inputmethod.updates.BsPatch
import org.futo.inputmethod.updates.GITHUB_RELEASES_PAGE_URL
import org.futo.inputmethod.updates.InstallReceiver
import org.futo.inputmethod.updates.LAST_UPDATE_CHECK_RESULT
import org.futo.inputmethod.updates.UpdateResult
import org.futo.inputmethod.updates.openURI
import org.futo.inputmethod.updates.snoozeUpdatePrompt
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

private const val TAG = "UpdateScreen"
private const val UPDATES_CACHE_DIR = "updates"
private const val COPY_BUFFER_SIZE = 16 * 1024

@Composable
fun KeepScreenOn() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

object UpdateStatus {
    val isDownloading = mutableStateOf(false)
    val isPatching = mutableStateOf(false)
    val progress = mutableFloatStateOf(0f)
    val downloadText = mutableStateOf("")
    val hasFailed = mutableStateOf(false)
    val isReadyToInstall = mutableStateOf(false)
    val showInstallPermissionDialog = mutableStateOf(false)
}

private fun cachedApkFile(context: Context, versionCode: Int): File {
    val dir = File(context.cacheDir, UPDATES_CACHE_DIR).apply { mkdirs() }
    return File(dir, "update-vc$versionCode.apk")
}

// Android may trim cacheDir at any time (low storage, "Clear cache"), so the updates
// folder can vanish between steps of a download. Recreate it before every write.
private fun ensureParentDir(file: File) {
    val parent = file.parentFile ?: return
    if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
        throw IOException("Could not create update directory ${parent.path}")
    }
}

private fun pruneOldCachedApks(context: Context, keepVersionCode: Int) {
    val dir = File(context.cacheDir, UPDATES_CACHE_DIR)
    dir.listFiles()?.forEach { file ->
        if (file.name != "update-vc$keepVersionCode.apk") {
            file.delete()
        }
    }
}

private fun canInstallPackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

private fun downloadFile(
    url: String,
    dest: File,
    scope: CoroutineScope,
    label: String
): ApkDownloadOutcome {
    ensureParentDir(dest)
    return FileOutputStream(dest).use { out ->
        ApkDownloader.download(
            apkUrl = url,
            output = out,
            onProgressBytes = { downloaded, total, pct ->
                scope.launch(Dispatchers.Main) {
                    UpdateStatus.progress.floatValue = pct / 100f
                    val sizeInfo = if (total > 0L) {
                        " (${formatMegabytes(downloaded)} / ${formatMegabytes(total)})"
                    } else {
                        ""
                    }
                    UpdateStatus.downloadText.value = "$label $pct%$sizeInfo"
                }
            }
        )
    }
}

private suspend fun installCachedApk(context: Context, apkFile: File): Boolean {
    if (!canInstallPackages(context)) {
        withContext(Dispatchers.Main) {
            UpdateStatus.isReadyToInstall.value = true
            UpdateStatus.showInstallPermissionDialog.value = true
            UpdateStatus.downloadText.value = "Update downloaded. Allow install permission to continue."
        }
        return false
    }

    var session: PackageInstaller.Session? = null
    return try {
        withContext(Dispatchers.IO) {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            session!!.openWrite("package", 0, apkFile.length()).use { sessionStream ->
                FileInputStream(apkFile).use { input ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sessionStream.write(buffer, 0, read)
                    }
                }
                session!!.fsync(sessionStream)
            }

            val intent = Intent(context, InstallReceiver::class.java)
            val pendingIntent = getBroadcast(context, 0, intent, FLAG_MUTABLE or FLAG_UPDATE_CURRENT)
            session!!.commit(pendingIntent.intentSender)
            session!!.close()
            session = null
        }
        withContext(Dispatchers.Main) {
            UpdateStatus.isReadyToInstall.value = true
            UpdateStatus.downloadText.value = "Confirm installation when prompted, or tap Install update."
        }
        true
    } catch (e: CancellationException) {
        session?.abandon()
        throw e
    } catch (e: Throwable) {
        Log.w(TAG, "Failed to start PackageInstaller session.", e)
        session?.abandon()
        withContext(Dispatchers.Main) {
            UpdateStatus.hasFailed.value = true
            UpdateStatus.isReadyToInstall.value = true
            UpdateStatus.downloadText.value = "Install failed: ${e.message ?: e::class.java.simpleName}"
        }
        false
    }
}

private suspend fun downloadAndInstall(
    scope: CoroutineScope,
    context: Context,
    updateResult: UpdateResult
) {
    UpdateStatus.isDownloading.value = true
    UpdateStatus.isPatching.value = false
    UpdateStatus.hasFailed.value = false
    UpdateStatus.progress.floatValue = 0f

    val targetApk = cachedApkFile(context, updateResult.nextVersion)
    try {
        if (targetApk.exists() && targetApk.length() > 0L) {
            withContext(Dispatchers.Main) {
                UpdateStatus.isDownloading.value = false
            }
            installCachedApk(context, targetApk)
            return
        }

        val ready = withContext(Dispatchers.IO) {
            pruneOldCachedApks(context, updateResult.nextVersion)
            val tempApk = File(targetApk.parentFile, "${targetApk.name}.tmp")
            tempApk.delete()

            val patch = updateResult.patchFor(UpdateResult.currentVersion())
            val installedApk = File(context.applicationInfo.sourceDir)
            var patchedOk = false

            if (patch != null && installedApk.exists() && installedApk.canRead()) {
                val tempPatch = File(targetApk.parentFile, "patch-vc${updateResult.nextVersion}.bsdiff.tmp")
                tempPatch.delete()
                withContext(Dispatchers.Main) {
                    UpdateStatus.downloadText.value = "Downloading patch... 0%"
                }
                val patchOutcome = downloadFile(patch.patchUrl, tempPatch, scope, "Downloading patch...")
                if (patchOutcome is ApkDownloadOutcome.Success) {
                    withContext(Dispatchers.Main) {
                        UpdateStatus.isPatching.value = true
                        UpdateStatus.downloadText.value = "Applying delta patch..."
                    }
                    try {
                        ensureParentDir(tempApk)
                        BsPatch.apply(installedApk, tempPatch, tempApk)
                        patchedOk = tempApk.exists() && tempApk.length() > 0L
                    } catch (e: Throwable) {
                        Log.w(TAG, "Delta patch failed, falling back to full APK.", e)
                        tempApk.delete()
                    } finally {
                        withContext(Dispatchers.Main) {
                            UpdateStatus.isPatching.value = false
                        }
                    }
                }
                tempPatch.delete()
            }

            if (!patchedOk) {
                withContext(Dispatchers.Main) {
                    UpdateStatus.progress.floatValue = 0f
                    UpdateStatus.downloadText.value = "Downloading update... 0%"
                }
                val fullOutcome = downloadFile(updateResult.apkUrl, tempApk, scope, "Downloading update...")
                if (fullOutcome is ApkDownloadOutcome.Failure) {
                    tempApk.delete()
                    withContext(Dispatchers.Main) {
                        UpdateStatus.hasFailed.value = true
                        UpdateStatus.downloadText.value = "Failed to download update: ${fullOutcome.message}"
                    }
                    return@withContext false
                }
            }

            ensureParentDir(targetApk)
            if (!tempApk.renameTo(targetApk)) {
                tempApk.copyTo(targetApk, overwrite = true)
                tempApk.delete()
            }
            true
        }

        if (ready) {
            withContext(Dispatchers.Main) {
                UpdateStatus.isDownloading.value = false
            }
            installCachedApk(context, targetApk)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.w(TAG, "Exception thrown while downloading and installing latest version of app.", e)
        withContext(Dispatchers.Main) {
            UpdateStatus.hasFailed.value = true
            UpdateStatus.downloadText.value = "Failed to download update: ${e.message ?: e::class.java.simpleName}"
        }
    } finally {
        withContext(NonCancellable + Dispatchers.Main) {
            UpdateStatus.isDownloading.value = false
            UpdateStatus.isPatching.value = false
        }
    }
}

@Composable
fun UpdateDialog(navController: NavHostController) {
    val scope = LocalLifecycleOwner.current
    val context = LocalContext.current
    val updateInfo = remember {
        runBlocking {
            context.getSetting(LAST_UPDATE_CHECK_RESULT, "")
        }
    }

    val lastUpdateResult = if (!LocalInspectionMode.current) {
        remember { UpdateResult.fromString(updateInfo) }
    } else {
        UpdateResult(123, "abc", "v0.1.2", apkSizeBytes = 120_000_000L, releaseNotes = "Bug fixes and improvements.")
    }

    val isDownloading = UpdateStatus.isDownloading
    val isPatching = UpdateStatus.isPatching
    val progress = UpdateStatus.progress
    val statusText = UpdateStatus.downloadText
    val hasFailed = UpdateStatus.hasFailed
    val isReadyToInstall = UpdateStatus.isReadyToInstall
    val showPermissionDialog = UpdateStatus.showInstallPermissionDialog

    val isInspection = LocalInspectionMode.current

    LaunchedEffect(lastUpdateResult?.nextVersion) {
        val nextVc = lastUpdateResult?.nextVersion ?: return@LaunchedEffect
        if (!isInspection && !isDownloading.value) {
            val cached = cachedApkFile(context, nextVc)
            if (cached.exists() && cached.length() > 0L) {
                isReadyToInstall.value = true
                if (statusText.value.isBlank()) {
                    statusText.value = "Update downloaded and ready to install."
                }
            } else {
                isReadyToInstall.value = false
            }
        }
    }

    LaunchedEffect(Unit) {
        InstallReceiver.onReceiveResult.collect { message ->
            if (message == "Success!") {
                statusText.value = "Update installed"
                isReadyToInstall.value = false
                lastUpdateResult?.let { cachedApkFile(context, it.nextVersion).delete() }
            } else {
                hasFailed.value = true
                statusText.value = "Install paused or failed: $message"
            }
        }
    }

    if (showPermissionDialog.value) {
        AlertDialog(
            icon = {
                Icon(Icons.Filled.Info, contentDescription = null)
            },
            title = {
                Text(text = "Allow app updates")
            },
            text = {
                Text(
                    text = "To install updates, allow Tanglish Keyboard to install apps from this source. Your downloaded update is saved so you won't need to download it again."
                )
            },
            onDismissRequest = {
                showPermissionDialog.value = false
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog.value = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                }) {
                    Text("Open settings")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPermissionDialog.value = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (lastUpdateResult == null || !lastUpdateResult.isNewer()) {
        InfoDialog(title = "Up-to-date", body = "As of the last update check, the app is up to date.")
    } else {
        val matchingPatch = remember(lastUpdateResult) {
            lastUpdateResult.patchFor(UpdateResult.currentVersion())
        }
        val sizeSummary = remember(lastUpdateResult, matchingPatch) {
            when {
                matchingPatch != null && matchingPatch.sizeBytes > 0L ->
                    "Delta update • ${formatMegabytes(matchingPatch.sizeBytes)}"
                matchingPatch != null ->
                    "Delta update available"
                lastUpdateResult.apkSizeBytes > 0L ->
                    "Full update • ${formatMegabytes(lastUpdateResult.apkSizeBytes)}"
                else -> ""
            }
        }

        AlertDialog(
            icon = {
                Icon(Icons.Filled.Info, contentDescription = null)
            },
            title = {
                Text(text = "Update available")
            },
            text = {
                if (isDownloading.value || statusText.value.isNotBlank()) {
                    if (isDownloading.value) {
                        KeepScreenOn()
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPatching.value) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else if (isDownloading.value) {
                            LinearProgressIndicator(
                                progress = { progress.floatValue },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = statusText.value,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${UpdateResult.currentVersionString()} -> ${lastUpdateResult.nextVersionString}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (sizeSummary.isNotBlank()) {
                            Text(
                                text = sizeSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "A new update is available. Would you like to download and install it?",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (lastUpdateResult.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = lastUpdateResult.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            },
            onDismissRequest = {
                if (!isDownloading.value) {
                    statusText.value = ""
                    hasFailed.value = false
                    scope.lifecycleScope.launch {
                        snoozeUpdatePrompt(context, lastUpdateResult.nextVersion)
                    }
                    navController.navigateUp()
                }
            },
            confirmButton = {
                when {
                    isReadyToInstall.value && !isDownloading.value -> {
                        TextButton(onClick = {
                            hasFailed.value = false
                            scope.lifecycleScope.launch {
                                installCachedApk(context, cachedApkFile(context, lastUpdateResult.nextVersion))
                            }
                        }) {
                            Text("Install update")
                        }
                    }
                    hasFailed.value && !isDownloading.value -> {
                        TextButton(onClick = {
                            val fallbackUrl = lastUpdateResult.apkUrl.ifBlank { GITHUB_RELEASES_PAGE_URL }
                            context.openURI(fallbackUrl, newTask = true)
                        }) {
                            Text("Open in browser")
                        }
                    }
                    else -> {
                        TextButton(
                            onClick = {
                                scope.lifecycleScope.launch {
                                    downloadAndInstall(scope.lifecycleScope, context, lastUpdateResult)
                                }
                            },
                            enabled = !isDownloading.value
                        ) {
                            Text(stringResource(R.string.autoupdater_perform_update))
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        statusText.value = ""
                        hasFailed.value = false
                        scope.lifecycleScope.launch {
                            snoozeUpdatePrompt(context, lastUpdateResult.nextVersion)
                        }
                        navController.navigateUp()
                    },
                    enabled = !isDownloading.value
                ) {
                    Text(stringResource(R.string.autoupdater_dismiss_update))
                }
            }
        )
    }
}
