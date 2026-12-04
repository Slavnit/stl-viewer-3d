package com.stlviewer3d.app.renderer

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.stlviewer3d.app.model.Point3D
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Vue OpenGL ES interactive gérant :
 * - 1 doigt (glissement) : rotation orbitale 360° fluide
 * - 1 doigt (appui court en mode Règle 3D) : sélection d'un point 3D par raycasting
 * - 2 doigts : zoom par pincement + déplacement latéral (pan) simultanés
 * - Double-tap : recentrage fluide
 */
class StlSurfaceView(context: Context) : GLSurfaceView(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    var onCameraAnglesChangedUi: ((Float, Float) -> Unit)? = null
    var onMeasurementPointPicked: ((Point3D?) -> Unit)? = null

    val cameraController = CameraController()
    val stlRenderer = StlGlRenderer(
        camera = cameraController,
        onRequestRender = { requestRender() },
        onCameraAnglesChanged = { yaw, pitch ->
            mainHandler.post {
                onCameraAnglesChangedUi?.invoke(yaw, pitch)
            }
        }
    )

    private var activePointerCount = 0
    private var downX = 0f
    private var downY = 0f
    private var downTimeMs = 0L
    private var movedBeyondSlop = false
    private var hadMultiTouchInGesture = false

    private var lastSingleX = 0f
    private var lastSingleY = 0f
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var lastPinchDist = 0f

    private val doubleTapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!stlRenderer.measurementState.enabled) {
                    cameraController.resetToIsoSmooth()
                    requestRender()
                    return true
                }
                return false
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(MultisampleFallbackConfigChooser())
        setRenderer(stlRenderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        doubleTapDetector.onTouchEvent(event)

        val pointerCount = event.pointerCount
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cameraController.isUserTouching = true
                activePointerCount = 1
                downX = event.getX(0)
                downY = event.getY(0)
                downTimeMs = event.eventTime
                movedBeyondSlop = false
                hadMultiTouchInGesture = false
                lastSingleX = downX
                lastSingleY = downY
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerCount >= 2) {
                    hadMultiTouchInGesture = true
                    movedBeyondSlop = true
                    activePointerCount = 2
                    lastMidX = (event.getX(0) + event.getX(1)) * 0.5f
                    lastMidY = (event.getY(0) + event.getY(1)) * 0.5f
                    lastPinchDist = distanceBetweenPointers(event)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (pointerCount == 1 && activePointerCount == 1) {
                    val x = event.getX(0)
                    val y = event.getY(0)
                    if (!movedBeyondSlop && hypot(x - downX, y - downY) > touchSlopPx) {
                        movedBeyondSlop = true
                    }
                    val dx = x - lastSingleX
                    val dy = y - lastSingleY
                    lastSingleX = x
                    lastSingleY = y

                    if (movedBeyondSlop && (dx != 0f || dy != 0f)) {
                        cameraController.orbitByPixels(dx, dy, height)
                        requestRender()
                    }
                } else if (pointerCount >= 2) {
                    hadMultiTouchInGesture = true
                    movedBeyondSlop = true
                    if (activePointerCount < 2) {
                        activePointerCount = 2
                        lastMidX = (event.getX(0) + event.getX(1)) * 0.5f
                        lastMidY = (event.getY(0) + event.getY(1)) * 0.5f
                        lastPinchDist = distanceBetweenPointers(event)
                    } else {
                        val midX = (event.getX(0) + event.getX(1)) * 0.5f
                        val midY = (event.getY(0) + event.getY(1)) * 0.5f
                        val pinchDist = distanceBetweenPointers(event)

                        val dMidX = midX - lastMidX
                        val dMidY = midY - lastMidY
                        lastMidX = midX
                        lastMidY = midY

                        var changed = false
                        if (dMidX != 0f || dMidY != 0f) {
                            cameraController.panByPixels(dMidX, dMidY, height)
                            changed = true
                        }
                        if (lastPinchDist > 8f && pinchDist > 8f) {
                            val scale = pinchDist / lastPinchDist
                            if (abs(scale - 1f) > 0.001f) {
                                cameraController.zoomByScale(scale)
                                changed = true
                            }
                        }
                        lastPinchDist = pinchDist

                        if (changed) {
                            requestRender()
                        }
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val upIndex = event.actionIndex
                val remainingCount = pointerCount - 1
                if (remainingCount == 1) {
                    val survivorIdx = if (upIndex == 0) 1 else 0
                    lastSingleX = event.getX(survivorIdx)
                    lastSingleY = event.getY(survivorIdx)
                    activePointerCount = 1
                } else if (remainingCount >= 2) {
                    var idx0 = -1
                    var idx1 = -1
                    for (i in 0 until pointerCount) {
                        if (i == upIndex) continue
                        if (idx0 == -1) idx0 = i else if (idx1 == -1) idx1 = i
                    }
                    if (idx0 != -1 && idx1 != -1) {
                        lastMidX = (event.getX(idx0) + event.getX(idx1)) * 0.5f
                        lastMidY = (event.getY(idx0) + event.getY(idx1)) * 0.5f
                        lastPinchDist = hypot(
                            event.getX(idx1) - event.getX(idx0),
                            event.getY(idx1) - event.getY(idx0)
                        )
                    }
                    activePointerCount = 2
                }
            }

            MotionEvent.ACTION_UP -> {
                cameraController.isUserTouching = false
                activePointerCount = 0
                val tapDuration = event.eventTime - downTimeMs
                if (stlRenderer.measurementState.enabled &&
                    !movedBeyondSlop &&
                    !hadMultiTouchInGesture &&
                    tapDuration < 350L
                ) {
                    val tapX = event.x
                    val tapY = event.y
                    val hit = stlRenderer.pickPointOnModel(tapX, tapY)
                    onMeasurementPointPicked?.invoke(hit)
                    requestRender()
                } else if (cameraController.isTurntable) {
                    requestRender()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                cameraController.isUserTouching = false
                activePointerCount = 0
                if (cameraController.isTurntable) {
                    requestRender()
                }
            }
        }
        return true
    }

    private fun distanceBetweenPointers(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return hypot(dx, dy)
    }

    private class MultisampleFallbackConfigChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val msaaSpec = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 4,
                EGL10.EGL_NONE
            )

            val numConfig = IntArray(1)
            if (egl.eglChooseConfig(display, msaaSpec, null, 0, numConfig) && numConfig[0] > 0) {
                val configs = arrayOfNulls<EGLConfig>(numConfig[0])
                if (egl.eglChooseConfig(display, msaaSpec, configs, numConfig[0], numConfig)) {
                    configs.firstOrNull()?.let { return it }
                }
            }

            val fallbackSpec = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            )
            egl.eglChooseConfig(display, fallbackSpec, null, 0, numConfig)
            val fallbackConfigs = arrayOfNulls<EGLConfig>(numConfig[0].coerceAtLeast(1))
            egl.eglChooseConfig(display, fallbackSpec, fallbackConfigs, fallbackConfigs.size, numConfig)
            return fallbackConfigs.firstOrNull()
                ?: throw IllegalStateException("Aucune configuration OpenGL ES 2.0 disponible.")
        }
    }
}
