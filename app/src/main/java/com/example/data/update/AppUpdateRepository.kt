package com.example.data.update

import android.content.Context
import com.example.BuildConfig
import com.example.data.model.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Available(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val sizeBytes: Long
    ) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data class ReadyToInstall(val apkFile: File) : UpdateState
    data object UpToDate : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Public GitHub Releases updater. No token is required because the repository
 * is public and the releases/latest endpoint is publicly readable.
 */
class AppUpdateRepository(private val context: Context) {

    companion object {
        const val GITHUB_REPO = "ogunmuyiwajonathan/jamb-utme-prep-offline"
        private const val API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate() {
        _state.value = UpdateState.Checking
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(API_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "NaijaPrep-Updater")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        _state.value = UpdateState.Error(
                            "Could not check for updates (HTTP ${response.code})."
                        )
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    val release = JSONObject(body)
                    val version = release.optString("tag_name").trim().removePrefix("v")
                    val notes = release.optString("body").ifBlank { "No release notes provided." }
                    val assets: JSONArray = release.optJSONArray("assets") ?: JSONArray()
                    var apkUrl = ""
                    var sizeBytes = 0L
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (!name.endsWith(".apk", ignoreCase = true)) continue
                        apkUrl = asset.optString("browser_download_url")
                        sizeBytes = asset.optLong("size")
                        break
                    }
                    if (apkUrl.isBlank()) {
                        _state.value = UpdateState.Error("The latest release has no APK asset.")
                        return@use
                    }
                    _state.value = if (isNewer(version, BuildConfig.VERSION_NAME)) {
                        UpdateState.Available(version, notes, apkUrl, sizeBytes)
                    } else {
                        UpdateState.UpToDate
                    }
                }
            } catch (e: Exception) {
                _state.value = UpdateState.Error(e.localizedMessage ?: "Update check failed.")
            }
        }
    }

    suspend fun downloadApk(url: String) {
        _state.value = UpdateState.Downloading(0f)
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "app-update.apk")
                val request = Request.Builder().url(url).header("User-Agent", "NaijaPrep-Updater").build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        _state.value = UpdateState.Error("APK download failed (HTTP ${response.code}).")
                        return@use
                    }
                    val body = response.body ?: run {
                        _state.value = UpdateState.Error("APK download returned no data.")
                        return@use
                    }
                    val total = body.contentLength()
                    var downloaded = 0L
                    FileOutputStream(file).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (total > 0) {
                                    val progress = (downloaded.toFloat() / total).coerceIn(0f, 1f)
                                    _state.value = UpdateState.Downloading(progress)
                                }
                            }
                        }
                    }
                }
                _state.value = UpdateState.Downloading(1f)
                _state.value = UpdateState.ReadyToInstall(file)
            } catch (e: Exception) {
                _state.value = UpdateState.Error(e.localizedMessage ?: "APK download failed.")
            }
        }
    }

    fun reset() {
        _state.value = UpdateState.Idle
    }

    /** Compares dot-separated numeric versions; non-numeric parts are ignored. */
    internal fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val b = current.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }
}
