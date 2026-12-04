package com.stlviewer3d.app.renderer

import com.stlviewer3d.app.model.Point3D
import com.stlviewer3d.app.model.SectionAxis
import com.stlviewer3d.app.model.SectionPlaneState
import com.stlviewer3d.app.model.StlMesh
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lancé de rayon 3D (Möller–Trumbore) pour la règle de mesure point-à-point au doigt,
 * tenant compte de la coupe transversale active (SectionPlane).
 */
object Raycaster3D {

    fun pickSurfacePoint(
        touchX: Float,
        touchY: Float,
        viewportWidth: Int,
        viewportHeight: Int,
        mvpMatrix: FloatArray,
        mesh: StlMesh,
        sectionPlane: SectionPlaneState
    ): Point3D? {
        if (viewportWidth <= 0 || viewportHeight <= 0 || mesh.triangleCount == 0) return null

        val invMvp = FloatArray(16)
        if (!MatrixMath.invert4x4(mvpMatrix, invMvp)) return null

        val ndcX = (2.0f * touchX / viewportWidth.toFloat()) - 1.0f
        val ndcY = 1.0f - (2.0f * touchY / viewportHeight.toFloat())

        val nearClip = floatArrayOf(ndcX, ndcY, -1.0f, 1.0f)
        val farClip = floatArrayOf(ndcX, ndcY, 1.0f, 1.0f)
        val nearWorld = FloatArray(4)
        val farWorld = FloatArray(4)

        MatrixMath.multiplyMV(nearWorld, invMvp, nearClip)
        MatrixMath.multiplyMV(farWorld, invMvp, farClip)

        if (abs(nearWorld[3]) < 1e-9f || abs(farWorld[3]) < 1e-9f) return null
        val ox = nearWorld[0] / nearWorld[3]
        val oy = nearWorld[1] / nearWorld[3]
        val oz = nearWorld[2] / nearWorld[3]

        val fx = farWorld[0] / farWorld[3]
        val fy = farWorld[1] / farWorld[3]
        val fz = farWorld[2] / farWorld[3]

        var dx = fx - ox
        var dy = fy - oy
        var dz = fz - oz
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-8f) return null
        dx /= len; dy /= len; dz /= len

        // Test rapide contre la boîte englobante du modèle
        if (!rayIntersectsAabb(ox, oy, oz, dx, dy, dz, mesh.minX, mesh.minY, mesh.minZ, mesh.maxX, mesh.maxY, mesh.maxZ)) {
            return null
        }

        val clipThreshold = computeSectionThreshold(mesh, sectionPlane)
        val clipSign = if (sectionPlane.inverted) -1f else 1f

        val verts = mesh.interleavedVertices
        val stride = StlMesh.FLOATS_PER_VERTEX
        val triCount = mesh.triangleCount
        val eps = 1e-6f

        var closestT = Float.POSITIVE_INFINITY
        var hitX = 0f
        var hitY = 0f
        var hitZ = 0f

        for (t in 0 until triCount) {
            val b0 = (t * 3) * stride
            val b1 = b0 + stride
            val b2 = b1 + stride

            val v0x = verts[b0]; val v0y = verts[b0 + 1]; val v0z = verts[b0 + 2]
            val v1x = verts[b1]; val v1y = verts[b1 + 1]; val v1z = verts[b1 + 2]
            val v2x = verts[b2]; val v2y = verts[b2 + 1]; val v2z = verts[b2 + 2]

            val e1x = v1x - v0x; val e1y = v1y - v0y; val e1z = v1z - v0z
            val e2x = v2x - v0x; val e2y = v2y - v0y; val e2z = v2z - v0z

            val hx = dy * e2z - dz * e2y
            val hy = dz * e2x - dx * e2z
            val hz = dx * e2y - dy * e2x

            val a = e1x * hx + e1y * hy + e1z * hz
            if (a > -eps && a < eps) continue

            val f = 1.0f / a
            val sx = ox - v0x; val sy = oy - v0y; val sz = oz - v0z
            val u = f * (sx * hx + sy * hy + sz * hz)
            if (u < 0.0f || u > 1.0f) continue

            val qx = sy * e1z - sz * e1y
            val qy = sz * e1x - sx * e1z
            val qz = sx * e1y - sy * e1x

            val v = f * (dx * qx + dy * qy + dz * qz)
            if (v < 0.0f || u + v > 1.0f) continue

            val distT = f * (e2x * qx + e2y * qy + e2z * qz)
            if (distT > eps && distT < closestT) {
                val px = ox + dx * distT
                val py = oy + dy * distT
                val pz = oz + dz * distT

                if (isClippedBySection(px, py, pz, sectionPlane.axis, clipThreshold, clipSign)) {
                    continue
                }

                closestT = distT
                hitX = px
                hitY = py
                hitZ = pz
            }
        }

        return if (closestT.isFinite()) Point3D(hitX, hitY, hitZ) else null
    }

    internal fun computeSectionThreshold(mesh: StlMesh, section: SectionPlaneState): Float {
        val frac = section.fraction.coerceIn(0f, 1f)
        return when (section.axis) {
            SectionAxis.NONE -> 0f
            SectionAxis.X -> mesh.minX + (mesh.maxX - mesh.minX) * frac
            SectionAxis.Y -> mesh.minY + (mesh.maxY - mesh.minY) * frac
            SectionAxis.Z -> mesh.minZ + (mesh.maxZ - mesh.minZ) * frac
        }
    }

    private fun isClippedBySection(
        x: Float,
        y: Float,
        z: Float,
        axis: SectionAxis,
        threshold: Float,
        sign: Float
    ): Boolean {
        val coord = when (axis) {
            SectionAxis.NONE -> return false
            SectionAxis.X -> x
            SectionAxis.Y -> y
            SectionAxis.Z -> z
        }
        return (coord - threshold) * sign > 0f
    }

    private fun rayIntersectsAabb(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Boolean {
        var tMin = Float.NEGATIVE_INFINITY
        var tMax = Float.POSITIVE_INFINITY

        fun slab(o: Float, d: Float, mn: Float, mx: Float): Boolean {
            val pad = (mx - mn) * 0.01f + 1e-3f
            val lo = mn - pad
            val hi = mx + pad
            if (abs(d) < 1e-8f) {
                return o in lo..hi
            }
            val invD = 1.0f / d
            var t0 = (lo - o) * invD
            var t1 = (hi - o) * invD
            if (t0 > t1) {
                val tmp = t0; t0 = t1; t1 = tmp
            }
            tMin = max(tMin, t0)
            tMax = min(tMax, t1)
            return tMax >= max(tMin, 0.0f)
        }

        return slab(ox, dx, minX, maxX) &&
            slab(oy, dy, minY, maxY) &&
            slab(oz, dz, minZ, maxZ)
    }
}
