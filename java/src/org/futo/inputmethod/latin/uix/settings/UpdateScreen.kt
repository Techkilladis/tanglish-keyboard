package org.futo.inputmethod.latin.uix.settings

import android.app.Activity
import android.app.PendingIntent.FLAG_MUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.app.PendingIntent.getBroadcast
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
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
import org.futo.inputmethod.updates.GITHUB_RELEASES_PAGE_URL
import org.futo.inputmethod.updates.InstallReceiver
import org.futo.inputmethod.updates.LAST_UPDATE_CHECK_RESULT
import org.futo.inputmethod.updates.UpdateResult
import org.futo.inputmethod.updates.openURI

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
    val downloadText = mutableStateOf("")
    val hasFailed = mutableStateOf(false)
}

private suspend fun downloadAndInstall(
    scope: CoroutineScope,
    context: Context,
    updateResult: UpdateResult,
    updateStatusText: (String) -> Unit
) {
    UpdateStatus.isDownloading.value = true
    UpdateStatus.hasFailed.value = false
    updateStatusText("Downloading... 0%")

    var session: PackageInstaller.Session? = null
    try {
        withContext(Dispatchers.IO) {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            val outcome = session!!.openWrite("package", 0, -1L).use { sessionStream ->
                val result = ApkDownloader.download(
                    apkUrl = updateResult.apkUrl,
                    output = sessionStream,
                    onProgress = { progress ->
                        scope.launch(Dispatchers.Main) {
                            updateStatusText("Downloading... $progress%")
                        }
                    }
                )
                if (result is ApkDownloadOutcome.Success) {
                    session!!.fsync(sessionStream)
                }
                result
            }

            when (outcome) {
                is ApkDownloadOutcome.Success -> {
                    val intent = Intent(context, InstallReceiver::class.java)
                    val pendingIntent = getBroadcast(context, 0, intent, FLAG_MUTABLE or FLAG_UPDATE_CURRENT)
                    session!!.commit(pendingIntent.intentSender)
                    session!!.close()
                    session = null
                    withContext(Dispatchers.Main) {
                        updateStatusText("Installing update")
                    }
                }
                is ApkDownloadOutcome.Failure -> {
                    session!!.abandon()
                    session = null
                    withContext(Dispatchers.Main) {
                        UpdateStatus.hasFailed.value = true
                        updateStatusText("Failed to download update: ${outcome.message}")
                    }
                }
            }
        }
    } catch (e: CancellationException) {
        session?.abandon()
        throw e
    } catch (e: Throwable) {
        Log.w("UpdateScreen", "Exception thrown while downloading and installing latest version of app.", e)
        session?.abandon()
        withContext(Dispatchers.Main) {
            UpdateStatus.hasFailed.value = true
            updateStatusText("Failed to download update: ${e.message ?: e::class.java.simpleName}")
        }
    } finally {
        withContext(NonCancellable + Dispatchers.Main) {
            UpdateStatus.isDownloading.value = false
        }
    }
}

@Composable
fun UpdateDialog(navController: NavHostController) {
    val scope = LocalLifecycleOwner.current
    val context = LocalContext.current
    val updateInfo = remember { runBlocking {
        context.getSetting(LAST_UPDATE_CHECK_RESULT, "")
    } }

    val lastUpdateResult = if(!LocalInspectionMode.current){
        remember { UpdateResult.fromString(updateInfo) }
    } else {
        UpdateResult(123, "abc", "1.2.3")
    }

    val isDownloading = UpdateStatus.isDownloading
    val statusText = UpdateStatus.downloadText
    val hasFailed = UpdateStatus.hasFailed

    LaunchedEffect(Unit) {
        InstallReceiver.onReceiveResult.collect { message ->
            if (message == "Success!") {
                statusText.value = "Update installed"
            } else {
                hasFailed.value = true
                statusText.value = "Install failed: $message"
            }
        }
    }

    if(lastUpdateResult == null || !lastUpdateResult.isNewer()) {
        InfoDialog(title = "Up-to-date", body = "As of the last update check, the app is up to date.")
    } else {
        AlertDialog(
            icon = {
                Icon(Icons.Filled.Info, contentDescription = "Info")
            },
            title = {
                Text(text = "Update available")
            },
            text = {
                if(isDownloading.value || statusText.value.isNotBlank()) {
                    if(isDownloading.value) {
                        KeepScreenOn()
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if(isDownloading.value) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(text = statusText.value)
                    }
                } else {
                    Text(text = "A new version ${lastUpdateResult.nextVersionString} is available, would you like to update?")
                }
            },
            onDismissRequest = {
                if(!isDownloading.value) {
                    statusText.value = ""
                    hasFailed.value = false
                    navController.navigateUp()
                }
            },
            confirmButton = {
                if (hasFailed.value && !isDownloading.value) {
                    TextButton(onClick = {
                        val fallbackUrl = lastUpdateResult.apkUrl.ifBlank { GITHUB_RELEASES_PAGE_URL }
                        context.openURI(fallbackUrl, newTask = true)
                    }) {
                        Text("Open in browser")
                    }
                } else {
                    TextButton(onClick = {
                        scope.lifecycleScope.launch {
                            downloadAndInstall(scope.lifecycleScope, context, lastUpdateResult) {
                                statusText.value = it
                            }
                        }
                    }, enabled = !isDownloading.value) {
                        Text(stringResource(R.string.autoupdater_perform_update))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    statusText.value = ""
                    hasFailed.value = false
                    navController.navigateUp()
                }, enabled = !isDownloading.value) {
                    Text(stringResource(R.string.autoupdater_dismiss_update))
                }
            }
        )
    }
}