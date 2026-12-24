package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Brand palette for the shared progress image. This is drawn with [Canvas] and shared as a
 * PNG outside the app, so there is no Compose theme context here: the card is intentionally
 * theme-independent and keeps its own fixed colours (white title on dark green >= 10:1).
 */
private const val CARD_BACKGROUND = "#0B3D2E"
private const val CARD_TITLE = "#FFFFFF"
private const val CARD_BODY = "#DCEFCB"
private const val CARD_ACCENT = "#F5C542"

/** Renders a simple, theme-neutral progress card to a PNG and shares it. */
object ProgressShareCard {

    fun share(
        context: Context,
        studentName: String,
        latestScore: Int,
        targetScore: Int,
        streakDays: Int
    ) {
        val bitmap = Bitmap.createBitmap(1080, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor(CARD_BACKGROUND))

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(CARD_TITLE)
            textSize = 64f
            isFakeBoldText = true
        }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(CARD_BODY)
            textSize = 42f
        }
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(CARD_ACCENT)
            textSize = 96f
            isFakeBoldText = true
        }

        canvas.drawText("NaijaPrep — JAMB UTME Progress", 80f, 130f, title)
        canvas.drawText("Hi, ${studentName.ifBlank { "Student" }}", 80f, 210f, body)
        canvas.drawText("Latest mock: $latestScore / 400", 80f, 290f, body)
        canvas.drawText("Target: $targetScore / 400", 80f, 360f, body)
        canvas.drawText("$streakDays-day study streak", 80f, 430f, body)
        canvas.drawText("$latestScore", 80f, 590f, accent)
        canvas.drawText("/ 400", 360f, 590f, body)

        val file = File(context.cacheDir, "naijaprep_progress.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "My JAMB prep progress on NaijaPrep: $latestScore/400 toward $targetScore!")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share progress"))
    }
}
