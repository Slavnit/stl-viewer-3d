package com.stlviewer3d.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.stlviewer3d.app.model.MeasurementState
import com.stlviewer3d.app.model.StlMesh
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Exporte une capture HD du rendu 3D annotée avec un cartouche technique CAO
 * (nom du modèle, dimensions X×Y×Z mm, triangles, volume et mesure 3D éventuelle)
 * puis ouvre le menu de partage Android (WhatsApp, Gmail, Drive, Discord…).
 */
object ScreenshotExporter {

    fun annotateAndShare(
        context: Context,
        glBitmap: Bitmap,
        mesh: StlMesh?,
        measurement: MeasurementState
    ) {
        val annotated = glBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(annotated)

        val w = annotated.width.toFloat()
        val h = annotated.height.toFloat()
        val margin = (w * 0.032f).coerceAtLeast(16f)
        val bannerHeight = (h * 0.10f).coerceIn(96f, 165f)

        val cardRect = RectF(margin, h - bannerHeight - margin, w - margin, h - margin)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(218, 15, 23, 42)
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 56, 189, 248)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(cardRect, 24f, 24f, bgPaint)
        canvas.drawRoundRect(cardRect, 24f, 24f, strokePaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(241, 245, 249)
            textSize = (bannerHeight * 0.28f).coerceIn(24f, 42f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 163, 184)
            textSize = (bannerHeight * 0.20f).coerceIn(18f, 30f)
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(56, 189, 248)
            textSize = (bannerHeight * 0.19f).coerceIn(17f, 28f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        val padX = margin + 24f
        val titleY = cardRect.top + bannerHeight * 0.42f
        val subY = cardRect.top + bannerHeight * 0.76f

        val modelTitle = mesh?.name ?: "STL Viewer 3D"
        canvas.drawText(modelTitle, padX, titleY, titlePaint)

        val details = if (mesh != null) {
            val base = String.format(
                Locale.US,
                "Dimensions : %.2f × %.2f × %.2f mm  •  %,d triangles  •  %.2f cm³",
                mesh.sizeX,
                mesh.sizeY,
                mesh.sizeZ,
                mesh.triangleCount,
                mesh.volumeMm3 / 1000.0
            ).replace(',', ' ')
            val dist = measurement.distanceMm
            if (dist != null) {
                base + String.format(Locale.US, "  •  Mesure A–B : %.2f mm", dist)
            } else {
                base
            }
        } else {
            "Aperçu 3D"
        }
        canvas.drawText(details, padX, subY, subPaint)
        canvas.drawText("STL Viewer 3D", cardRect.right - 24f, titleY, badgePaint)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        exportDir.listFiles()?.forEach { it.delete() }
        val outFile = File(exportDir, "STL_Viewer_3D_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            annotated.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, modelTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(shareIntent, "Partager la capture 3D").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}
