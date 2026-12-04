package com.stlviewer3d.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.StlMesh
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Génère en tâche de fond une miniature 3D isométrique ombrée (160x160) d'un maillage STL/OBJ/3MF
 * pour illustrer l'historique des fichiers récents sans nécessiter de contexte OpenGL secondaire.
 */
object ThumbnailGenerator {

    private class ProjectedTri(
        val depth: Float,
        val x0: Float, val y0: Float,
        val x1: Float, val y1: Float,
        val x2: Float, val y2: Float,
        val color: Int
    )

    fun renderThumbnail(
        mesh: StlMesh,
        preset: ModelColorPreset = ModelColorPreset.STUDIO_CYAN,
        sizePx: Int = 160
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(12, 18, 30))

        val triCount = mesh.triangleCount
        if (triCount <= 0) return bmp

        val maxSampledTris = 2200
        val step = max(1, triCount / maxSampledTris)
        val verts = mesh.interleavedVertices
        val stride = StlMesh.FLOATS_PER_VERTEX

        val yaw = Math.toRadians(-38.0).toFloat()
        val rx = Math.toRadians(-62.0).toFloat() // -90 + 28°
        val cyaw = cos(yaw); val syaw = sin(yaw)
        val crx = cos(rx); val srx = sin(rx)

        val cx = mesh.centerX
        val cy = mesh.centerY
        val cz = mesh.centerZ
        val scale = (sizePx * 0.40f) / mesh.boundingRadius.coerceAtLeast(1e-4f)
        val half = sizePx * 0.5f

        fun projectX(x: Float, y: Float): Float {
            val dx = x - cx
            val dy = y - cy
            val rxX = dx * cyaw - dy * syaw
            return half + rxX * scale
        }

        fun projectY(x: Float, y: Float, z: Float): Float {
            val dx = x - cx
            val dy = y - cy
            val dz = z - cz
            val rzY = dx * syaw + dy * cyaw
            val eyeY = rzY * crx - dz * srx
            return half - eyeY * scale
        }

        fun projectZ(x: Float, y: Float, z: Float): Float {
            val dx = x - cx
            val dy = y - cy
            val dz = z - cz
            val rzY = dx * syaw + dy * cyaw
            return rzY * srx + dz * crx
        }

        val projected = ArrayList<ProjectedTri>((triCount / step) + 2)
        var t = 0
        while (t < triCount) {
            val b0 = (t * 3) * stride
            val b1 = b0 + stride
            val b2 = b1 + stride

            val v0x = verts[b0]; val v0y = verts[b0 + 1]; val v0z = verts[b0 + 2]
            val v1x = verts[b1]; val v1y = verts[b1 + 1]; val v1z = verts[b1 + 2]
            val v2x = verts[b2]; val v2y = verts[b2 + 1]; val v2z = verts[b2 + 2]

            val nx = verts[b0 + 3]; val ny = verts[b0 + 4]; val nz = verts[b0 + 5]
            val rnx = nx * cyaw - ny * syaw
            val rny = nx * syaw + ny * cyaw
            val enx = rnx
            val eny = rny * crx - nz * srx
            val enz = rny * srx + nz * crx

            val sign = if (enz < 0f) -1f else 1f
            val snx = enx * sign; val sny = eny * sign; val snz = enz * sign

            // Éclairage directionnel studio
            val lDot = max(0f, snx * 0.48f + sny * 0.60f + snz * 0.64f)
            val fillDot = max(0f, -snx * 0.55f + sny * 0.25f + snz * 0.45f)
            val intensity = (0.24f + lDot * 0.68f + fillDot * 0.22f).coerceIn(0.15f, 1.15f)

            val rr = (preset.r * intensity * 255f).toInt().coerceIn(0, 255)
            val gg = (preset.g * intensity * 255f).toInt().coerceIn(0, 255)
            val bb = (preset.b * intensity * 255f).toInt().coerceIn(0, 255)

            val zAvg = (projectZ(v0x, v0y, v0z) + projectZ(v1x, v1y, v1z) + projectZ(v2x, v2y, v2z)) / 3f
            projected.add(
                ProjectedTri(
                    depth = zAvg,
                    x0 = projectX(v0x, v0y), y0 = projectY(v0x, v0y, v0z),
                    x1 = projectX(v1x, v1y), y1 = projectY(v1x, v1y, v1z),
                    x2 = projectX(v2x, v2y), y2 = projectY(v2x, v2y, v2z),
                    color = Color.rgb(rr, gg, bb)
                )
            )
            t += step
        }

        // Algorithme du peintre : du plus éloigné au plus proche
        projected.sortBy { it.depth }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = if (step > 1) 1.2f else 0.6f
        }
        val path = Path()
        for (tri in projected) {
            paint.color = tri.color
            path.reset()
            path.moveTo(tri.x0, tri.y0)
            path.lineTo(tri.x1, tri.y1)
            path.lineTo(tri.x2, tri.y2)
            path.close()
            canvas.drawPath(path, paint)
        }

        // Léger cadre fin
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(65, 148, 163, 184)
        }
        canvas.drawRect(1f, 1f, sizePx - 1f, sizePx - 1f, borderPaint)

        // Surlignage spéculaire discret en haut
        val _unused = sqrt(1f)
        return bmp
    }
}
