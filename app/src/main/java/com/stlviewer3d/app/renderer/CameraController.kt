package com.stlviewer3d.app.renderer

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tan

enum class ViewPreset(val label: String, val yawDeg: Float, val pitchDeg: Float) {
    ISO("Iso", -38f, 28f),
    FRONT("Face", 0f, 0f),
    TOP("Dessus", 0f, 90f),
    RIGHT("Droite", -90f, 0f),
    LEFT("Gauche", 90f, 0f),
    BACK("Arrière", 180f, 0f),
    BOTTOM("Dessous", 0f, -90f)
}

/**
 * Contrôleur de caméra orbitale 3D (Perspective & Orthographique CAO) sans blocage de cardan,
 * avec transitions fluides et mode présentation Turntable.
 */
class CameraController {

    companion object {
        const val FOV_Y_DEG = 45f
        private const val MIN_PITCH_DEG = -90f
        private const val MAX_PITCH_DEG = 90f
        private const val ORBIT_SENSITIVITY_DEG_PER_HEIGHT = 210f
        private const val TURNTABLE_SPEED_DEG_PER_SEC = 28f
    }

    var centerX: Float = 0f
        private set
    var centerY: Float = 0f
        private set
    var centerZ: Float = 0f
        private set
    var boundingRadius: Float = 25f
        private set

    var yawDeg: Float = ViewPreset.ISO.yawDeg
        private set
    var pitchDeg: Float = ViewPreset.ISO.pitchDeg
        private set
    var distance: Float = 75f
        private set
    var panX: Float = 0f
        private set
    var panY: Float = 0f
        private set

    @Volatile
    var isOrthographic: Boolean = false

    @Volatile
    var isTurntable: Boolean = false

    @Volatile
    var isUserTouching: Boolean = false

    private var targetYawDeg: Float = yawDeg
    private var targetPitchDeg: Float = pitchDeg
    private var targetDistance: Float = distance
    private var targetPanX: Float = 0f
    private var targetPanY: Float = 0f
    private var isAnimating: Boolean = false

    private val matCenterTranslate = FloatArray(16)
    private val matRotZ = FloatArray(16)
    private val matRotX = FloatArray(16)
    private val matCameraTranslate = FloatArray(16)
    private val matTemp1 = FloatArray(16)
    private val matTemp2 = FloatArray(16)

    val minDistance: Float
        get() = (boundingRadius * 0.25f).coerceAtLeast(0.05f)

    val maxDistance: Float
        get() = (boundingRadius * 18.0f).coerceAtLeast(10.0f)

    val defaultDistance: Float
        get() {
            val halfFovRad = Math.toRadians((FOV_Y_DEG * 0.5f).toDouble()).toFloat()
            return (boundingRadius / tan(halfFovRad) * 1.32f).coerceIn(minDistance, maxDistance)
        }

    @Synchronized
    fun frameModel(cx: Float, cy: Float, cz: Float, radius: Float, resetOrientation: Boolean = true) {
        centerX = cx
        centerY = cy
        centerZ = cz
        boundingRadius = radius.coerceAtLeast(0.01f)

        val dist = defaultDistance
        if (resetOrientation) {
            yawDeg = ViewPreset.ISO.yawDeg
            pitchDeg = ViewPreset.ISO.pitchDeg
        }
        distance = dist
        panX = 0f
        panY = 0f

        targetYawDeg = yawDeg
        targetPitchDeg = pitchDeg
        targetDistance = distance
        targetPanX = 0f
        targetPanY = 0f
        isAnimating = false
    }

    @Synchronized
    fun applyPreset(preset: ViewPreset, recenter: Boolean = true) {
        val deltaYaw = shortestAngleDelta(yawDeg, preset.yawDeg)
        targetYawDeg = yawDeg + deltaYaw
        targetPitchDeg = preset.pitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
        if (recenter) {
            targetDistance = defaultDistance
            targetPanX = 0f
            targetPanY = 0f
        }
        isAnimating = true
    }

    @Synchronized
    fun recenterSmooth() {
        targetDistance = defaultDistance
        targetPanX = 0f
        targetPanY = 0f
        isAnimating = true
    }

    @Synchronized
    fun resetToIsoSmooth() {
        applyPreset(ViewPreset.ISO, recenter = true)
    }

    @Synchronized
    fun orbitByPixels(dxPx: Float, dyPx: Float, viewportHeightPx: Int) {
        isAnimating = false
        val refSize = viewportHeightPx.coerceAtLeast(200).toFloat()
        val degPerPx = ORBIT_SENSITIVITY_DEG_PER_HEIGHT / refSize

        yawDeg = normalizeAngle(yawDeg + dxPx * degPerPx)
        pitchDeg = (pitchDeg + dyPx * degPerPx).coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)

        targetYawDeg = yawDeg
        targetPitchDeg = pitchDeg
    }

    @Synchronized
    fun panByPixels(dxPx: Float, dyPx: Float, viewportHeightPx: Int) {
        isAnimating = false
        val h = viewportHeightPx.coerceAtLeast(1).toFloat()
        val halfFovRad = Math.toRadians((FOV_Y_DEG * 0.5f).toDouble()).toFloat()
        val visibleWorldHeight = 2.0f * distance * tan(halfFovRad)
        val worldPerPixel = visibleWorldHeight / h

        val maxPan = boundingRadius * 4.0f
        panX = (panX + dxPx * worldPerPixel).coerceIn(-maxPan, maxPan)
        panY = (panY - dyPx * worldPerPixel).coerceIn(-maxPan, maxPan)

        targetPanX = panX
        targetPanY = panY
    }

    @Synchronized
    fun zoomByScale(pinchScaleFactor: Float) {
        if (pinchScaleFactor <= 0.01f || !pinchScaleFactor.isFinite()) return
        isAnimating = false
        distance = (distance / pinchScaleFactor).coerceIn(minDistance, maxDistance)
        targetDistance = distance
    }

    @Synchronized
    fun zoomStep(zoomIn: Boolean) {
        val factor = if (zoomIn) 0.78f else 1.28f
        targetDistance = (targetDistance * factor).coerceIn(minDistance, maxDistance)
        isAnimating = true
    }

    @Synchronized
    fun getAnglesSnapshot(): Pair<Float, Float> = Pair(yawDeg, pitchDeg)

    @Synchronized
    fun stepAnimation(dtSeconds: Float): Boolean {
        val clampedDt = dtSeconds.coerceIn(0.001f, 0.08f)
        var needsNextFrame = false

        if (isAnimating) {
            val alpha = (1.0f - exp((-14.0f * clampedDt).toDouble()).toFloat()).coerceIn(0.05f, 1.0f)

            yawDeg += (targetYawDeg - yawDeg) * alpha
            pitchDeg += (targetPitchDeg - pitchDeg) * alpha
            distance += (targetDistance - distance) * alpha
            panX += (targetPanX - panX) * alpha
            panY += (targetPanY - panY) * alpha

            val done = abs(targetYawDeg - yawDeg) < 0.08f &&
                abs(targetPitchDeg - pitchDeg) < 0.08f &&
                abs(targetDistance - distance) < boundingRadius * 0.001f &&
                abs(targetPanX - panX) < boundingRadius * 0.001f &&
                abs(targetPanY - panY) < boundingRadius * 0.001f

            if (done) {
                yawDeg = normalizeAngle(targetYawDeg)
                targetYawDeg = yawDeg
                pitchDeg = targetPitchDeg
                distance = targetDistance
                panX = targetPanX
                panY = targetPanY
                isAnimating = false
            } else {
                needsNextFrame = true
            }
        } else if (isTurntable && !isUserTouching) {
            yawDeg = normalizeAngle(yawDeg + TURNTABLE_SPEED_DEG_PER_SEC * clampedDt)
            targetYawDeg = yawDeg
            needsNextFrame = true
        }

        return needsNextFrame
    }

    @Synchronized
    fun computeViewMatrix(outView: FloatArray) {
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val rxRad = Math.toRadians((-90.0 + pitchDeg.toDouble())).toFloat()

        MatrixMath.setTranslateM(matCenterTranslate, -centerX, -centerY, -centerZ)
        MatrixMath.setRotateZM(matRotZ, yawRad)
        MatrixMath.setRotateXM(matRotX, rxRad)
        MatrixMath.setTranslateM(matCameraTranslate, panX, panY, -distance)

        MatrixMath.multiplyMM(matTemp1, matRotZ, matCenterTranslate)
        MatrixMath.multiplyMM(matTemp2, matRotX, matTemp1)
        MatrixMath.multiplyMM(outView, matCameraTranslate, matTemp2)
    }

    @Synchronized
    fun computeProjectionMatrix(outProj: FloatArray, widthPx: Int, heightPx: Int) {
        val aspect = if (heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else 1f
        if (isOrthographic) {
            val halfFovRad = Math.toRadians((FOV_Y_DEG * 0.5f).toDouble()).toFloat()
            val halfHeight = (distance * tan(halfFovRad)).coerceAtLeast(0.01f)
            val halfWidth = halfHeight * aspect
            val near = -boundingRadius * 10.0f - distance
            val far = distance + boundingRadius * 12.0f + 10.0f
            MatrixMath.orthoM(outProj, -halfWidth, halfWidth, -halfHeight, halfHeight, near, far)
        } else {
            val near = maxOf(
                boundingRadius * 0.005f,
                (distance - boundingRadius * 2.5f).coerceAtLeast(boundingRadius * 0.02f)
            )
            val far = distance + boundingRadius * 8.0f + 10.0f
            MatrixMath.perspectiveM(outProj, FOV_Y_DEG, aspect, near, maxOf(far, near + 1f))
        }
    }

    private fun normalizeAngle(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        var diff = (toDeg - fromDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return diff
    }
}
