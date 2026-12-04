package com.stlviewer3d.app.renderer

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Opérations matricielles 4x4 (ordre colonne-majeure OpenGL ES) sans dépendance Android native,
 * incluant projection perspective, projection orthographique CAO et inversion 4x4 pour le raycasting 3D.
 */
object MatrixMath {

    fun setIdentityM(m: FloatArray) {
        for (i in 0 until 16) m[i] = 0f
        m[0] = 1f
        m[5] = 1f
        m[10] = 1f
        m[15] = 1f
    }

    fun setTranslateM(m: FloatArray, tx: Float, ty: Float, tz: Float) {
        setIdentityM(m)
        m[12] = tx
        m[13] = ty
        m[14] = tz
    }

    fun setRotateXM(m: FloatArray, angleRad: Float) {
        setIdentityM(m)
        val c = cos(angleRad)
        val s = sin(angleRad)
        m[5] = c
        m[6] = s
        m[9] = -s
        m[10] = c
    }

    fun setRotateZM(m: FloatArray, angleRad: Float) {
        setIdentityM(m)
        val c = cos(angleRad)
        val s = sin(angleRad)
        m[0] = c
        m[1] = s
        m[4] = -s
        m[5] = c
    }

    fun perspectiveM(
        m: FloatArray,
        fovYDeg: Float,
        aspect: Float,
        near: Float,
        far: Float
    ) {
        val fovRad = Math.toRadians(fovYDeg.toDouble()).toFloat()
        val f = 1.0f / tan(fovRad * 0.5f)
        val rangeInv = 1.0f / (near - far)

        for (i in 0 until 16) m[i] = 0f
        m[0] = f / aspect.coerceAtLeast(0.05f)
        m[5] = f
        m[10] = (near + far) * rangeInv
        m[11] = -1.0f
        m[14] = 2.0f * near * far * rangeInv
    }

    fun orthoM(
        m: FloatArray,
        left: Float,
        right: Float,
        bottom: Float,
        top: Float,
        near: Float,
        far: Float
    ) {
        val rl = (right - left).let { if (abs(it) < 1e-6f) 1e-6f else it }
        val tb = (top - bottom).let { if (abs(it) < 1e-6f) 1e-6f else it }
        val fn = (far - near).let { if (abs(it) < 1e-6f) 1e-6f else it }

        for (i in 0 until 16) m[i] = 0f
        m[0] = 2.0f / rl
        m[5] = 2.0f / tb
        m[10] = -2.0f / fn
        m[12] = -(right + left) / rl
        m[13] = -(top + bottom) / tb
        m[14] = -(far + near) / fn
        m[15] = 1.0f
    }

    fun multiplyMM(out: FloatArray, lhs: FloatArray, rhs: FloatArray) {
        val tmp = FloatArray(16)
        for (col in 0 until 4) {
            val rhsColBase = col * 4
            val r0 = rhs[rhsColBase]
            val r1 = rhs[rhsColBase + 1]
            val r2 = rhs[rhsColBase + 2]
            val r3 = rhs[rhsColBase + 3]
            for (row in 0 until 4) {
                tmp[rhsColBase + row] =
                    lhs[row] * r0 +
                        lhs[4 + row] * r1 +
                        lhs[8 + row] * r2 +
                        lhs[12 + row] * r3
            }
        }
        tmp.copyInto(out, 0, 0, 16)
    }

    fun multiplyMV(outVec4: FloatArray, m: FloatArray, inVec4: FloatArray) {
        val x = inVec4[0]; val y = inVec4[1]; val z = inVec4[2]; val w = inVec4[3]
        outVec4[0] = m[0] * x + m[4] * y + m[8] * z + m[12] * w
        outVec4[1] = m[1] * x + m[5] * y + m[9] * z + m[13] * w
        outVec4[2] = m[2] * x + m[6] * y + m[10] * z + m[14] * w
        outVec4[3] = m[3] * x + m[7] * y + m[11] * z + m[15] * w
    }

    fun extractUpper3x3(m4: FloatArray, out3: FloatArray) {
        out3[0] = m4[0]; out3[1] = m4[1]; out3[2] = m4[2]
        out3[3] = m4[4]; out3[4] = m4[5]; out3[5] = m4[6]
        out3[6] = m4[8]; out3[7] = m4[9]; out3[8] = m4[10]
    }

    fun invert4x4(m: FloatArray, invOut: FloatArray): Boolean {
        val inv = FloatArray(16)
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] +
            m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] -
            m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] +
            m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] -
            m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]

        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] -
            m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] +
            m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] -
            m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] +
            m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]

        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] +
            m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] -
            m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] +
            m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] -
            m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]

        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] -
            m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] +
            m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] -
            m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] +
            m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]

        val det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (abs(det) < 1e-12f) return false

        val invDet = 1.0f / det
        for (i in 0 until 16) {
            invOut[i] = inv[i] * invDet
        }
        return true
    }
}
