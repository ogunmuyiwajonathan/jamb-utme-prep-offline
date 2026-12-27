package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** A diagram/question image ready to send to a vision model as base64 inline data. */
data class QuestionImage(val base64: String, val mimeType: String) {
    /** `data:` URL form for providers (OpenRouter) that take image URLs. */
    fun dataUrl(): String = "data:$mimeType;base64,$base64"
}

/**
 * Loads question diagrams (`images/…` assets bundled in the APK, `file:///android_asset/…`,
 * `data:` URLs or remote http(s) URLs) into vision-ready inline images.
 */
interface QuestionImageLoader {
    /** Returns the converted image, or `null` when the reference cannot be read. */
    suspend fun load(imageRef: String): QuestionImage?
}

class AndroidQuestionImageLoader(context: Context) : QuestionImageLoader {
    private val assets = context.applicationContext.assets
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    override suspend fun load(imageRef: String): QuestionImage? = withContext(Dispatchers.IO) {
        val ref = imageRef.trim()
        if (ref.isEmpty()) return@withContext null
        try {
            when {
                ref.startsWith("data:image/", ignoreCase = true) -> parseDataUrl(ref)
                ref.startsWith("http://", ignoreCase = true) ||
                    ref.startsWith("https://", ignoreCase = true) -> loadRemote(ref)
                else -> loadAsset(ref)?.let { compressForVision(it) }
            }
        } catch (e: Exception) {
            // Not fatal: the caller explains the question text and tells the student the
            // diagram could not be read. Log only the reference kind, never image bytes.
            Log.w(TAG, "Could not load question image for AI vision (${e.javaClass.simpleName})")
            null
        }
    }

    private fun loadAsset(ref: String): ByteArray? {
        val cleaned = ref.substringAfter("file:///android_asset/").trimStart('/')
        val candidates = buildList {
            if (cleaned.startsWith("alocpack/")) {
                add(cleaned)
            } else {
                add("alocpack/$cleaned")
                add(cleaned)
            }
        }
        var lastError: IOException? = null
        for (path in candidates) {
            try {
                return assets.open(path).use { it.readBytes() }
            } catch (e: FileNotFoundException) {
                lastError = e
            }
        }
        Log.w(TAG, "Question image asset not found (${lastError?.javaClass?.simpleName})")
        return null
    }

    private fun loadRemote(url: String): QuestionImage? {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val length = response.body?.contentLength() ?: -1L
            if (length > MAX_INPUT_BYTES) return null
            val bytes = response.body?.bytes() ?: return null
            if (bytes.size > MAX_INPUT_BYTES) return null
            return compressForVision(bytes)
        }
    }

    private fun parseDataUrl(ref: String): QuestionImage? {
        val match = DATA_URL_REGEX.find(ref) ?: return null
        val mime = match.groupValues[1]
        val base64 = match.groupValues[2].replace(Regex("\\s+"), "")
        val bytes = try {
            Base64.decode(base64, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            return null
        }
        // Undecodable data must not be forwarded to a vision model as if it were an image.
        return compressForVision(bytes)
    }

    /** Rejects non-image payloads (e.g. garbage base64) before they reach a vision model. */
    private fun looksLikeImage(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val gif = bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()
        val webp = bytes.size >= 12 &&
            String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        return png || jpeg || gif || webp
    }

    private fun compressForVision(bytes: ByteArray): QuestionImage? {
        if (bytes.isEmpty() || bytes.size > MAX_INPUT_BYTES) return null
        if (!looksLikeImage(bytes)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        if (max(width, height) <= MAX_EDGE_PX && bytes.size <= SMALL_IMAGE_BYTES) {
            val mime = if (bounds.outMimeType == "image/png") "image/png" else "image/jpeg"
            return QuestionImage(Base64.encodeToString(bytes, Base64.NO_WRAP), mime)
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(max(width, height)) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val scaled = if (max(decoded.width, decoded.height) > MAX_EDGE_PX) {
            val ratio = MAX_EDGE_PX.toFloat() / max(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).roundToInt().coerceAtLeast(1),
                (decoded.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return QuestionImage(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), "image/jpeg")
    }

    private fun sampleSizeFor(maxEdge: Int): Int {
        var sample = 1
        while (maxEdge / (sample * 2) >= MAX_EDGE_PX) sample *= 2
        return sample
    }

    private companion object {
        const val TAG = "NaijaPrepImageLoader"
        const val MAX_EDGE_PX = 1024
        const val SMALL_IMAGE_BYTES = 900_000
        const val MAX_INPUT_BYTES = 4 * 1024 * 1024
        const val JPEG_QUALITY = 82
        val DATA_URL_REGEX = Regex("^data:(image/[A-Za-z0-9.+-]+);base64,(.+)$", RegexOption.DOT_MATCHES_ALL)
    }
}
