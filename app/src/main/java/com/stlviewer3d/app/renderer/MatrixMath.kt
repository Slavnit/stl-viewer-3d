package com.stlviewer3d.app.renderer

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Opérations matricielles 4x4 (ordre colonne-majeure OpenGL ES) sans dépendance Android native,
 * permettant des tests unitaires JVM rapides et un comportement déterministe.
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

    /**
     * Multiplie deux matrices 4x4 colonne-majeures : out = lhs * rhs.
     */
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

    fun extractUpper3x3(m4: FloatArray, out3: FloatArray) {
        out3[0] = m4[0]; out3[1] = m4[1]; out3[2] = m4[2]
        out3[3] = m4[4]; out3[4] = m4[5]; out3[5] = m4[6]
        out3[6] = m4[8]; out3[7] = m4[9]; out3[8] = m4[10]
    }
}
