package com.stlviewer3d.app.parser

import com.stlviewer3d.app.model.MeshDiagnostics
import com.stlviewer3d.app.model.StlMesh
import java.util.Arrays
import kotlin.math.roundToLong

/**
 * Diagnostic rapide d'étanchéité (Watertight / Manifold) sans allocation massive d'objets :
 * quantifie les sommets sur une grille fine et trie un tableau primitif d'arêtes 64 bits.
 */
object MeshAnalyzer {

    private const val MAX_ANALYZABLE_TRIANGLES = 350_000

    fun analyze(
        interleavedVertices: FloatArray,
        triangleCount: Int,
        minX: Float,
        minY: Float,
        minZ: Float,
        maxSpan: Float
    ): MeshDiagnostics? {
        if (triangleCount <= 0 || triangleCount > MAX_ANALYZABLE_TRIANGLES) {
            return null
        }

        val scale = if (maxSpan > 1e-5f) 1_000_000.0 / maxSpan.toDouble() else 10_000.0
        val vertexCount = triangleCount * 3

        // Encoder chaque sommet quantifié sur 63 bits (21 bits par axe)
        val packedVertices = LongArray(vertexCount)
        val sortedUnique = LongArray(vertexCount)
        val stride = StlMesh.FLOATS_PER_VERTEX

        for (v in 0 until vertexCount) {
            val base = v * stride
            val qx = (((interleavedVertices[base] - minX) * scale).roundToLong()).coerceIn(0L, 0x1FFFFFL)
            val qy = (((interleavedVertices[base + 1] - minY) * scale).roundToLong()).coerceIn(0L, 0x1FFFFFL)
            val qz = (((interleavedVertices[base + 2] - minZ) * scale).roundToLong()).coerceIn(0L, 0x1FFFFFL)
            val key = (qx shl 42) or (qy shl 21) or qz
            packedVertices[v] = key
            sortedUnique[v] = key
        }

        Arrays.sort(sortedUnique)
        var uniqueCount = 0
        for (i in 0 until vertexCount) {
            if (i == 0 || sortedUnique[i] != sortedUnique[i - 1]) {
                sortedUnique[uniqueCount++] = sortedUnique[i]
            }
        }

        // Construire les 3 arêtes non orientées (minId, maxId) de chaque triangle
        val edges = LongArray(triangleCount * 3)
        var edgeCount = 0
        for (t in 0 until triangleCount) {
            val vBase = t * 3
            val id0 = Arrays.binarySearch(sortedUnique, 0, uniqueCount, packedVertices[vBase])
            val id1 = Arrays.binarySearch(sortedUnique, 0, uniqueCount, packedVertices[vBase + 1])
            val id2 = Arrays.binarySearch(sortedUnique, 0, uniqueCount, packedVertices[vBase + 2])

            if (id0 == id1 || id1 == id2 || id2 == id0) continue

            edges[edgeCount++] = packUndirectedEdge(id0, id1)
            edges[edgeCount++] = packUndirectedEdge(id1, id2)
            edges[edgeCount++] = packUndirectedEdge(id2, id0)
        }

        if (edgeCount == 0) {
            return MeshDiagnostics(isWatertight = false, openEdges = 0, nonManifoldEdges = 0)
        }

        Arrays.sort(edges, 0, edgeCount)

        var openEdges = 0
        var nonManifoldEdges = 0
        var idx = 0
        while (idx < edgeCount) {
            val current = edges[idx]
            var runLen = 1
            idx++
            while (idx < edgeCount && edges[idx] == current) {
                runLen++
                idx++
            }
            if (runLen == 1) {
                openEdges++
            } else if (runLen > 2) {
                nonManifoldEdges++
            }
        }

        return MeshDiagnostics(
            isWatertight = (openEdges == 0 && nonManifoldEdges == 0),
            openEdges = openEdges,
            nonManifoldEdges = nonManifoldEdges
        )
    }

    private fun packUndirectedEdge(a: Int, b: Int): Long {
        val lo = minOf(a, b).toLong() and 0xFFFFFFFFL
        val hi = maxOf(a, b).toLong() and 0xFFFFFFFFL
        return (lo shl 32) or hi
    }
}
