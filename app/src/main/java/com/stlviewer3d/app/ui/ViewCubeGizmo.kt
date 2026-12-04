package com.stlviewer3d.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stlviewer3d.app.renderer.ViewPreset
import kotlin.math.cos
import kotlin.math.sin

private class CubeFaceDef(
    val label: String,
    val preset: ViewPreset,
    val normal: FloatArray,
    val corners: Array<FloatArray>,
    val baseColor: Int
)

private val CUBE_FACES = listOf(
    CubeFaceDef(
        label = "HAUT",
        preset = ViewPreset.TOP,
        normal = floatArrayOf(0f, 0f, 1f),
        corners = arrayOf(
            floatArrayOf(-1f, -1f, 1f),
            floatArrayOf(1f, -1f, 1f),
            floatArrayOf(1f, 1f, 1f),
            floatArrayOf(-1f, 1f, 1f)
        ),
        baseColor = 0xFF1E3A5F.toInt()
    ),
    CubeFaceDef(
        label = "BAS",
        preset = ViewPreset.BOTTOM,
        normal = floatArrayOf(0f, 0f, -1f),
        corners = arrayOf(
            floatArrayOf(-1f, 1f, -1f),
            floatArrayOf(1f, 1f, -1f),
            floatArrayOf(1f, -1f, -1f),
            floatArrayOf(-1f, -1f, -1f)
        ),
        baseColor = 0xFF162235.toInt()
    ),
    CubeFaceDef(
        label = "FACE",
        preset = ViewPreset.FRONT,
        normal = floatArrayOf(0f, -1f, 0f),
        corners = arrayOf(
            floatArrayOf(-1f, -1f, -1f),
            floatArrayOf(1f, -1f, -1f),
            floatArrayOf(1f, -1f, 1f),
            floatArrayOf(-1f, -1f, 1f)
        ),
        baseColor = 0xFF1E293B.toInt()
    ),
    CubeFaceDef(
        label = "ARR.",
        preset = ViewPreset.BACK,
        normal = floatArrayOf(0f, 1f, 0f),
        corners = arrayOf(
            floatArrayOf(1f, 1f, -1f),
            floatArrayOf(-1f, 1f, -1f),
            floatArrayOf(-1f, 1f, 1f),
            floatArrayOf(1f, 1f, 1f)
        ),
        baseColor = 0xFF1B2537.toInt()
    ),
    CubeFaceDef(
        label = "DR.",
        preset = ViewPreset.RIGHT,
        normal = floatArrayOf(1f, 0f, 0f),
        corners = arrayOf(
            floatArrayOf(1f, -1f, -1f),
            floatArrayOf(1f, 1f, -1f),
            floatArrayOf(1f, 1f, 1f),
            floatArrayOf(1f, -1f, 1f)
        ),
        baseColor = 0xFF283548.toInt()
    ),
    CubeFaceDef(
        label = "GAU.",
        preset = ViewPreset.LEFT,
        normal = floatArrayOf(-1f, 0f, 0f),
        corners = arrayOf(
            floatArrayOf(-1f, 1f, -1f),
            floatArrayOf(-1f, -1f, -1f),
            floatArrayOf(-1f, -1f, 1f),
            floatArrayOf(-1f, 1f, 1f)
        ),
        baseColor = 0xFF233042.toInt()
    )
)

private class ProjectedCubeFace(
    val def: CubeFaceDef,
    val depthZ: Float,
    val normalZ: Float,
    val screenPts: Array<Offset>
)

@Composable
fun ViewCubeGizmo(
    yawDeg: Float,
    pitchDeg: Float,
    size: Dp = 74.dp,
    onSelectPreset: (ViewPreset) -> Unit
) {
    Canvas(
        modifier = Modifier
            .size(size)
            .pointerInput(yawDeg, pitchDeg) {
                detectTapGestures { tapOffset ->
                    val faces = projectVisibleFaces(
                        yawDeg = yawDeg,
                        pitchDeg = pitchDeg,
                        widthPx = this.size.width.toFloat(),
                        heightPx = this.size.height.toFloat()
                    )
                    // Tester de la face la plus proche à la plus éloignée
                    for (face in faces.asReversed()) {
                        if (pointInQuad(tapOffset, face.screenPts)) {
                            onSelectPreset(face.def.preset)
                            break
                        }
                    }
                }
            }
    ) {
        val visibleFaces = projectVisibleFaces(yawDeg, pitchDeg, this.size.width, this.size.height)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(226, 232, 240)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = this.textSize.coerceAtLeast(this@Canvas.size.width * 0.135f)
        }

        val path = Path()
        for (face in visibleFaces) {
            path.reset()
            path.moveTo(face.screenPts[0].x, face.screenPts[0].y)
            path.lineTo(face.screenPts[1].x, face.screenPts[1].y)
            path.lineTo(face.screenPts[2].x, face.screenPts[2].y)
            path.lineTo(face.screenPts[3].x, face.screenPts[3].y)
            path.close()

            val shade = (0.65f + 0.45f * face.normalZ).coerceIn(0.55f, 1.15f)
            val base = face.def.baseColor
            val r = (((base ushr 16) and 0xFF) * shade).toInt().coerceIn(0, 255)
            val g = (((base ushr 8) and 0xFF) * shade).toInt().coerceIn(0, 255)
            val b = ((base and 0xFF) * shade).toInt().coerceIn(0, 255)

            drawPath(path = path, color = Color(android.graphics.Color.argb(230, r, g, b)))
            drawPath(
                path = path,
                color = Color(0xFF38BDF8).copy(alpha = 0.65f),
                style = Stroke(width = 1.6f)
            )

            if (face.normalZ > 0.34f) {
                val cx = (face.screenPts[0].x + face.screenPts[1].x + face.screenPts[2].x + face.screenPts[3].x) * 0.25f
                val cy = (face.screenPts[0].y + face.screenPts[1].y + face.screenPts[2].y + face.screenPts[3].y) * 0.25f
                textPaint.alpha = ((face.normalZ * 255f).toInt()).coerceIn(130, 255)
                drawContext.canvas.nativeCanvas.drawText(
                    face.def.label,
                    cx,
                    cy + textPaint.textSize * 0.35f,
                    textPaint
                )
            }
        }
    }
}

private fun projectVisibleFaces(
    yawDeg: Float,
    pitchDeg: Float,
    widthPx: Float,
    heightPx: Float
): List<ProjectedCubeFace> {
    val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
    val rxRad = Math.toRadians((-90.0 + pitchDeg.toDouble())).toFloat()
    val cy = cos(yawRad); val sy = sin(yawRad)
    val cx = cos(rxRad); val sx = sin(rxRad)

    fun transform(v: FloatArray): FloatArray {
        val x1 = v[0] * cy - v[1] * sy
        val y1 = v[0] * sy + v[1] * cy
        val z1 = v[2]
        val y2 = y1 * cx - z1 * sx
        val z2 = y1 * sx + z1 * cx
        return floatArrayOf(x1, y2, z2)
    }

    val halfW = widthPx * 0.5f
    val halfH = heightPx * 0.5f
    val scale = minOf(widthPx, heightPx) * 0.27f

    val out = ArrayList<ProjectedCubeFace>(4)
    for (face in CUBE_FACES) {
        val tn = transform(face.normal)
        if (tn[2] <= 0.03f) continue

        var zSum = 0f
        val pts = Array(4) { idx ->
            val tv = transform(face.corners[idx])
            zSum += tv[2]
            // Légère perspective pour un rendu naturel
            val persp = 1.0f / (1.0f - tv[2] * 0.12f)
            Offset(
                x = halfW + tv[0] * scale * persp,
                y = halfH - tv[1] * scale * persp
            )
        }
        out.add(ProjectedCubeFace(face, zSum * 0.25f, tn[2], pts))
    }

    out.sortBy { it.depthZ }
    return out
}

private fun pointInQuad(p: Offset, quad: Array<Offset>): Boolean {
    var positive = 0
    var negative = 0
    for (i in 0 until 4) {
        val a = quad[i]
        val b = quad[(i + 1) % 4]
        val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
        if (cross > 0f) positive++ else if (cross < 0f) negative++
    }
    return positive == 0 || negative == 0
}
