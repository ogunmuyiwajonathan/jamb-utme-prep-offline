package com.example

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.AndroidQuestionImageLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/**
 * Covers the v1.2.0 diagram-vision fix: asset paths from the question bank must be read
 * from the APK and sent as real base64 image data, and a missing image must fail quietly
 * (null) so the caller can fall back to a text-only explanation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuestionImageLoaderTest {

    private fun pngBase64(): String {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF336699.toInt())
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    @Test
    fun `bundled question diagram asset loads as base64 image data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = AndroidQuestionImageLoader(context)

        val image = loader.load("images/jambpro_physics_ebaab3256addb049.jpg")

        assertNotNull("the chamber-G diagram asset should be readable from the APK", image)
        assertTrue(image!!.base64.length > 100)
        assertTrue(image.mimeType == "image/jpeg" || image.mimeType == "image/png")
        assertTrue(image.dataUrl().startsWith("data:${image.mimeType};base64,"))
    }

    @Test
    fun `missing asset returns null instead of a path string`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = AndroidQuestionImageLoader(context)

        assertNull(loader.load("images/this_diagram_does_not_exist_12345.jpg"))
        assertNull(loader.load("   "))
    }

    @Test
    fun `data url input is decoded to real image data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = AndroidQuestionImageLoader(context)
        val png = pngBase64()

        val image = loader.load("data:image/png;base64,$png")

        assertNotNull(image)
        assertTrue(image!!.base64.isNotBlank())
        assertTrue(image.mimeType == "image/png" || image.mimeType == "image/jpeg")
    }

    @Test
    fun `garbage data url returns null`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = AndroidQuestionImageLoader(context)

        // Undecodable bytes must not be passed to a vision model as if they were a valid image.
        assertNull(loader.load("data:image/png;base64,not-really-an-image"))
        assertNull(loader.load("data:image/png;base64,"))
    }
}
