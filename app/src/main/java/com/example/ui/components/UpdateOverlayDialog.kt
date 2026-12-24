package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.update.UpdateState
import java.io.File

/** Spacious update modal with a 360-degree circular progress ring. */
@Composable
fun UpdateOverlayDialog(
    state: UpdateState,
    context: Context,
    onStartDownload: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // Keep showing the last known target version in non-Available states
    // (e.g. a download that failed after Available was set).
    var lastVersion by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        if (state is UpdateState.Available) lastVersion = state.version
    }
    var installError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "App Update",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val targetVersion = when (state) {
                    is UpdateState.Available -> state.version
                    else -> lastVersion
                }
                Text(
                    if (targetVersion != null) "v${BuildConfig.VERSION_NAME} → v$targetVersion" else "App Update",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                when (state) {
                    is UpdateState.Checking -> {
                        CircularProgressIndicator(modifier = Modifier.size(48.dp))
                        Text("Checking for updates…", style = MaterialTheme.typography.bodyMedium)
                    }
                    is UpdateState.Idle -> Unit
                    is UpdateState.UpToDate -> {
                        Text(
                            "You are already on the latest version.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    is UpdateState.Available -> {
                        Text(
                            "Release notes",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .fillMaxWidth()
                            ) {
                                Text(
                                    state.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (state.sizeBytes > 0) {
                            Text(
                                "Size: ${formatMb(state.sizeBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onStartDownload(state.apkUrl) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Download & Update") }
                    }
                    is UpdateState.Downloading -> {
                        val progress = state.progress
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                            CircularProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                strokeWidth = 12.dp,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                color = MaterialTheme.colorScheme.primary,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        }
                        Text("Downloading update…", style = MaterialTheme.typography.bodyMedium)
                        if (state.totalBytes > 0) {
                            Text(
                                "Downloaded ${formatMb(state.downloadedBytes)} of ${formatMb(state.totalBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text(
                            "Download complete. Tap Install to finish.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        var canRequestInstall by remember {
                            mutableStateOf(hasInstallPermission(context))
                        }
                        // Re-check the permission when the user returns from Settings.
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_RESUME) {
                                    canRequestInstall = hasInstallPermission(context)
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }
                        if (!canRequestInstall) {
                            Text(
                                "Install unknown apps is not allowed for NaijaPrep. " +
                                    "Allow 'Install unknown apps' for NaijaPrep in Settings, " +
                                    "then tap Install Update again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = {
                                installError = null
                                val allowedNow = hasInstallPermission(context)
                                canRequestInstall = allowedNow
                                if (!allowedNow) {
                                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (e: ActivityNotFoundException) {
                                        Log.w("UpdateOverlayDialog", "Unknown-app-sources settings screen not found", e)
                                        installError = "Couldn't open the app settings screen. " +
                                            "Open your device Settings and allow 'Install unknown apps' for NaijaPrep."
                                    } catch (e: Exception) {
                                        Log.w("UpdateOverlayDialog", "Failed to open unknown-app-sources settings", e)
                                        installError = "Couldn't open the app settings screen. Please try again."
                                    }
                                } else {
                                    try {
                                        installApk(context, state.apkFile)
                                        installError = null
                                    } catch (e: ActivityNotFoundException) {
                                        Log.w("UpdateOverlayDialog", "No installer activity available", e)
                                        installError = "Couldn't open the installer on this device."
                                    } catch (e: Exception) {
                                        Log.w("UpdateOverlayDialog", "Failed to launch installer", e)
                                        installError = "Couldn't launch the installer. Please try again."
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Install Update") }
                    }
                    is UpdateState.Error -> {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                        if (state.url != null) {
                            val url = state.url
                            Button(onClick = { onStartDownload(url) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Retry")
                            }
                        }
                        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                    }
                }

                installError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private fun hasInstallPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        context.packageManager.canRequestPackageInstalls()
}

private fun installApk(context: Context, file: File) {
    val uri: Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun formatMb(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    return "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
