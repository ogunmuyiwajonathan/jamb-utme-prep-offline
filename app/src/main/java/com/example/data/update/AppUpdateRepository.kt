package com.example.data.update

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Available(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val sizeBytes: Long,
        val sha256: String
    ) : UpdateState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L
    ) : UpdateState
    data class ReadyToInstall(val apkFile: File) : UpdateState
    data object UpToDate : UpdateState
    data class Error(val message: String, val url: String? = null) : UpdateState
}

/** Update states that need a visible entry point (pill/Settings) so the flow stays reachable. */
internal fun UpdateState.hasPendingUpdateAction(): Boolean =
    this is UpdateState.Available ||
        this is UpdateState.Downloading ||
        this is UpdateState.ReadyToInstall

/**
 * A forced Check for Updates cannot replace an active download or a downloaded
 * APK, so the UI should reopen the existing overlay/install path instead of
 * silently returning.
 */
internal fun UpdateState.shouldReopenUpdateOverlayOnForcedCheck(): Boolean =
    this is UpdateState.Downloading || this is UpdateState.ReadyToInstall

/**
 * Public GitHub Releases updater. No token is required because the repository
 * is public and the releases/latest endpoint is publicly readable.
 *
 * Release assets are verified: the APK's SHA-256 must match the digest from
 * the GitHub release asset (`sha256:<64 hex>`) or the `SHA-256: <hex>` line
 * in the release body. An APK is only renamed into place after the checksum
 * passes, so a bad or partial download never becomes installable.
 */
class AppUpdateRepository(private val context: Context) {

    companion object {
        const val GITHUB_REPO = "ogunmuyiwajonathan/jamb-utme-prep-offline"
        private const val API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        private const val TAG = "AppUpdateRepository"
        const val AUTO_CHECK_INTERVAL_MS = 15 * 60 * 1000L
        private const val BUFFER_SIZE = 64 * 1024
        private val SHA256_HEX = Regex("[0-9a-fA-F]{64}")

        @Volatile
        private var sharedInstance: AppUpdateRepository? = null

        /**
         * App-wide updater instance: the UI/ViewModel state, lifecycle auto-checks
         * and the 15-minute throttle all share this single object across activity
         * recreation.
         */
        fun getInstance(context: Context): AppUpdateRepository =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: AppUpdateRepository(context.applicationContext).also {
                    sharedInstance = it
                }
            }
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    // Built on first real use so getInstance() on the main thread never constructs OkHttp.
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    // Re-entrancy + throttle for automatic (non-forced) checks.
    private val checkMutex = Mutex()
    private var lastCheckAt = 0L

    // Last verified update target; kept through Downloading/Error so Retry
    // after a failed download can still resolve its checksum and version.
    @Volatile
    private var lastTarget: UpdateState.Available? = null

    suspend fun checkForUpdate(force: Boolean = false) {
        val preCheck = _state.value
        if (preCheck is UpdateState.Downloading || preCheck is UpdateState.ReadyToInstall) return
        checkMutex.withLock {
            val current = _state.value
            // Never clobber an active download/install, even for forced checks.
            if (current is UpdateState.Downloading || current is UpdateState.ReadyToInstall) return@withLock
            if (!force) {
                val last = lastCheckAt
                if (last > 0 && System.currentTimeMillis() - last < AUTO_CHECK_INTERVAL_MS) return@withLock
            }
            val previousLastCheckAt = lastCheckAt
            lastCheckAt = System.currentTimeMillis()
            _state.value = UpdateState.Checking
            try {
                withContext(Dispatchers.IO) {
                    fetchLatestRelease()
                }
            } catch (e: CancellationException) {
                // Cancelled (e.g. ViewModel cleared while Checking, or cancelled
                // before the IO block starts): clear the transient Checking state
                // and release the throttle so a later check on this instance can run.
                if (_state.value is UpdateState.Checking) {
                    _state.value = UpdateState.Idle
                }
                lastCheckAt = previousLastCheckAt
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Update check failed", e)
                _state.value = UpdateState.Error(
                    "Couldn't check for updates. Check your connection and try again."
                )
            }
        }
    }

    private suspend fun fetchLatestRelease() {
        val request = Request.Builder()
            .url(API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "NaijaPrep-Updater")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Update check HTTP ${response.code}")
                _state.value = UpdateState.Error("Couldn't check for updates. Please try again later.")
                return@use
            }
            val body = response.body?.string().orEmpty()
            val release = JSONObject(body)
            val version = release.optString("tag_name").trim().removePrefix("v")
            val notes = release.optString("body").ifBlank { "No release notes provided." }
            val assets: JSONArray = release.optJSONArray("assets") ?: JSONArray()
            var apkUrl = ""
            var sizeBytes = 0L
            var apkDigest: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                apkUrl = asset.optString("browser_download_url")
                sizeBytes = asset.optLong("size")
                apkDigest = parseSha256Digest(asset.optString("digest"))
                break
            }
            if (apkUrl.isBlank()) {
                _state.value = UpdateState.Error("The latest release has no APK asset.")
                return@use
            }
            // SHA-256 from the asset digest, falling back to the release body.
            val sha256 = apkDigest ?: extractSha256FromText(release.optString("body"))
            if (sha256 == null) {
                // Never offer an unverified install.
                _state.value = UpdateState.Error(
                    "This release does not include a SHA-256 checksum, so the update cannot be verified."
                )
                return@use
            }
            if (isNewer(version, BuildConfig.VERSION_NAME)) {
                val target = UpdateState.Available(version, notes, apkUrl, sizeBytes, sha256)
                lastTarget = target
                _state.value = target
            } else {
                lastTarget = null
                _state.value = UpdateState.UpToDate
            }
        }
    }

    suspend fun downloadApk(url: String, expectedSha256: String? = null, version: String? = null) {
        val current = _state.value
        if (current is UpdateState.Downloading || current is UpdateState.ReadyToInstall) return
        val available = current as? UpdateState.Available
        val (expected, targetVersion) = resolveDownloadTarget(
            requestedUrl = url,
            requestedSha = expectedSha256,
            requestedVersion = version,
            available = available,
            remembered = lastTarget
        )
        if (expected.isNullOrBlank()) {
            _state.value = UpdateState.Error(
                "This update has no SHA-256 checksum, so it cannot be verified."
            )
            return
        }
        _state.value = UpdateState.Downloading(0f)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Version in the file name so a stale APK from a previous version
        // can never be mistaken for the new one.
        val baseName = "app-update-${targetVersion ?: "unknown"}"
        val partFile = File(dir, "$baseName.apk.part")
        val tempFinal = File(dir, "$baseName.apk.tmp")
        val finalFile = File(dir, "$baseName.apk")
        try {
            withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url).header("User-Agent", "NaijaPrep-Updater").build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "APK download HTTP ${response.code}")
                        _state.value = UpdateState.Error(
                            "Couldn't download the update. Please try again right now.",
                            url
                        )
                        return@use
                    }
                    val body = response.body ?: run {
                        _state.value = UpdateState.Error(
                            "The update download returned no data. Please try again.",
                            url
                        )
                        return@use
                    }
                    val total = body.contentLength()
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    FileOutputStream(partFile).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloaded += read
                                if (total > 0) {
                                    val progress = (downloaded.toFloat() / total).coerceIn(0f, 1f)
                                    _state.value = UpdateState.Downloading(progress, downloaded, total)
                                }
                            }
                        }
                    }
                    if (total > 0 && downloaded != total) {
                        partFile.delete()
                        Log.w(TAG, "Incomplete APK download: expected $total bytes, got $downloaded")
                        _state.value = UpdateState.Error(
                            "The update download didn't finish. Please try again.",
                            url
                        )
                        return@use
                    }
                    val actualHex = sha256Hex(digest)
                    if (!actualHex.equals(expected, ignoreCase = true)) {
                        // Bad file: delete it, never install an unverified APK.
                        partFile.delete()
                        Log.w(TAG, "Downloaded APK failed SHA-256 verification and was removed")
                        _state.value = UpdateState.Error(
                            "The downloaded update didn't pass its security check and was removed. Please try again.",
                            url
                        )
                        return@use
                    }
                    // Checksum passed: move into place without ever leaving a partial
                    // final APK. Direct rename first; fallback copies to a temp final
                    // name and renames, cleaning up on failure.
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        val movedTemp = try {
                            partFile.inputStream().use { source ->
                                FileOutputStream(tempFinal).use { target -> source.copyTo(target) }
                            }
                            tempFinal.renameTo(finalFile)
                        } catch (e: Exception) {
                            tempFinal.delete()
                            finalFile.delete()
                            throw e
                        }
                        if (!movedTemp) {
                            tempFinal.delete()
                            finalFile.delete()
                            Log.w(TAG, "Unable to move downloaded APK into place")
                            _state.value = UpdateState.Error(
                                "Couldn't finish preparing the update. Please try again.",
                                url
                            )
                            return@use
                        }
                        if (tempFinal.exists()) tempFinal.delete()
                        if (partFile.exists()) partFile.delete()
                    }
                    _state.value = UpdateState.ReadyToInstall(finalFile)
                }
            }
        } catch (e: CancellationException) {
            // Cancelled (e.g. ViewModel cleared while Downloading): remove the
            // partial file and return to Idle so a later download can start.
            partFile.delete()
            tempFinal.delete()
            if (_state.value is UpdateState.Downloading) {
                _state.value = UpdateState.Idle
            }
            throw e
        } catch (e: Exception) {
            partFile.delete()
            tempFinal.delete()
            Log.e(TAG, "APK download failed", e)
            _state.value = UpdateState.Error(
                "Couldn't download the update. Check your connection and try again.",
                url
            )
        } finally {
            if (partFile.exists()) partFile.delete()
            if (tempFinal.exists()) tempFinal.delete()
        }
    }

    private fun parseSha256Digest(digest: String?): String? {
        if (digest == null) return null
        val s = digest.trim()
        val colon = s.indexOf(':')
        if (colon <= 0 || !s.substring(0, colon).equals("sha256", ignoreCase = true)) return null
        val hex = s.substring(colon + 1).trim()
        return if (SHA256_HEX.matches(hex)) hex.lowercase() else null
    }

    private fun sha256Hex(digest: MessageDigest): String {
        val sb = StringBuilder()
        for (b in digest.digest()) {
            sb.append("%02x".format(b.toInt() and 0xff))
        }
        return sb.toString()
    }

    fun reset() {
        val current = _state.value
        // Never discard an in-flight download or a ready-to-install APK.
        if (current is UpdateState.Downloading || current is UpdateState.ReadyToInstall) return
        // Keep lastTarget (the verified checksum/version) so a later Retry after
        // a failed download/check can still resolve it; only clear the
        // UI-visible state.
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

/**
 * Extracts a SHA-256 hex digest from a release body line such as
 * `SHA-256: <64 hex>`, `sha256=<hex>` or `sha-256 = <hex>` (case-insensitive).
 * Returns the lowercase hex digest, or null when none is present.
 */
internal fun extractSha256FromText(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val match = SHA256_IN_TEXT.find(text) ?: return null
    return match.groupValues[1].lowercase()
}

private val SHA256_IN_TEXT =
    Regex("sha-?\\s*256\\s*[:=]\\s*([0-9a-fA-F]{64})", RegexOption.IGNORE_CASE)

/**
 * Resolves the expected checksum and version for a download request. Explicit
 * arguments win, then the live [UpdateState.Available] state when it matches the
 * requested URL, then the last verified target remembered from an earlier check
 * (so Retry works from Error). A mismatched URL never leaks another target's checksum.
 */
internal fun resolveDownloadTarget(
    requestedUrl: String,
    requestedSha: String?,
    requestedVersion: String?,
    available: UpdateState.Available?,
    remembered: UpdateState.Available?
): Pair<String?, String?> {
    val matchingAvailable = available?.takeIf { it.apkUrl == requestedUrl }
    val matchingRemembered = remembered?.takeIf { it.apkUrl == requestedUrl }
    val expectedSha = requestedSha?.takeIf { it.isNotBlank() }
        ?: matchingAvailable?.sha256?.takeIf { it.isNotBlank() }
        ?: matchingRemembered?.sha256?.takeIf { it.isNotBlank() }
    val resolvedVersion = requestedVersion?.takeIf { it.isNotBlank() }
        ?: matchingAvailable?.version?.takeIf { it.isNotBlank() }
        ?: matchingRemembered?.version?.takeIf { it.isNotBlank() }
    return expectedSha to resolvedVersion
}
