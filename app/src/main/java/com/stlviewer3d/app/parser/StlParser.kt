package com.stlviewer3d.app.parser

import com.stlviewer3d.app.model.StlFormat
import com.stlviewer3d.app.model.StlMesh
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

class StlParseException(message: String) : Exception(message)

object StlParser {

    private const val MAX_TRIANGLES = 2_500_000

    fun parse(inputStream: InputStream, fileName: String): StlMesh {
        val bytes = inputStream.readBytes()
        return parse(bytes, fileName)
    }

    fun parse(bytes: ByteArray, fileName: String): StlMesh {
        if (bytes.isEmpty()) {
            throw StlParseException("Le fichier STL est vide.")
        }
        if (bytes.size < 15) {
            throw StlParseException("Fichier trop court pour être un modèle STL valide.")
        }

        val format = detectFormat(bytes)
        return when (format) {
            StlFormat.BINARY -> parseBinary(bytes, fileName)
            StlFormat.ASCII -> parseAscii(bytes, fileName)
        }
    }

    /**
     * Détecte de façon fiable si un fichier STL est Binaire ou ASCII,
     * y compris lorsque l'en-tête binaire de 80 octets commence par "solid".
     */
    fun detectFormat(bytes: ByteArray): StlFormat {
        if (bytes.size >= 84) {
            val triCountUnsigned = readUint32Le(bytes, 80)
            val expectedBinarySize = 84L + triCountUnsigned * 50L
            if (triCountUnsigned in 1..MAX_TRIANGLES.toLong() && expectedBinarySize == bytes.size.toLong()) {
                return StlFormat.BINARY
            }
        }

        // Vérifier la présence d'octets nuls ou non-imprimables dans le premier Ko
        val checkLen = min(bytes.size, 1024)
        var hasControlChars = false
        for (i in 0 until checkLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0 || (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D)) {
                hasControlChars = true
                break
            }
        }

        if (hasControlChars) {
            if (bytes.size >= 84) {
                return StlFormat.BINARY
            }
            throw StlParseException("Fichier binaire invalide ou tronqué.")
        }

        // Examiner l'aperçu texte pour confirmer la présence de mots-clés ASCII STL
        val preview = String(bytes, 0, min(bytes.size, 4096), Charsets.US_ASCII).lowercase()
        if (preview.contains("facet") && preview.contains("vertex")) {
            return StlFormat.ASCII
        }

        if (bytes.size >= 84) {
            val triCountUnsigned = readUint32Le(bytes, 80)
            val minRequiredSize = 84L + triCountUnsigned * 50L
            if (triCountUnsigned in 1..MAX_TRIANGLES.toLong() && bytes.size.toLong() >= minRequiredSize) {
                return StlFormat.BINARY
            }
        }

        throw StlParseException("Format STL non reconnu (ni STL binaire ni STL ASCII valide).")
    }

    private fun parseBinary(bytes: ByteArray, fileName: String): StlMesh {
        if (bytes.size < 84) {
            throw StlParseException("En-tête STL binaire incomplet.")
        }

        val rawTriCount = readUint32Le(bytes, 80)
        val availableTriangles = ((bytes.size - 84) / 50).toLong()
        val triCountLong = if (rawTriCount in 1..availableTriangles) {
            rawTriCount
        } else if (availableTriangles > 0 && rawTriCount > availableTriangles) {
            throw StlParseException(
                "Fichier STL binaire tronqué : $rawTriCount triangles annoncés mais seulement $availableTriangles présents."
            )
        } else {
            0L
        }

        if (triCountLong <= 0L) {
            throw StlParseException("Le modèle STL ne contient aucun triangle.")
        }
        if (triCountLong > MAX_TRIANGLES) {
            throw StlParseException(
                "Modèle trop volumineux ($triCountLong triangles, maximum supporté : $MAX_TRIANGLES)."
            )
        }

        val triCount = triCountLong.toInt()
        val floatsPerTri = 3 * StlMesh.FLOATS_PER_VERTEX
        val interleaved = FloatArray(triCount * floatsPerTri)

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var signedVolume6 = 0.0

        var byteOffset = 84
        var outIdx = 0

        for (i in 0 until triCount) {
            val fnx = buffer.getFloat(byteOffset)
            val fny = buffer.getFloat(byteOffset + 4)
            val fnz = buffer.getFloat(byteOffset + 8)

            val v0x = buffer.getFloat(byteOffset + 12)
            val v0y = buffer.getFloat(byteOffset + 16)
            val v0z = buffer.getFloat(byteOffset + 20)

            val v1x = buffer.getFloat(byteOffset + 24)
            val v1y = buffer.getFloat(byteOffset + 28)
            val v1z = buffer.getFloat(byteOffset + 32)

            val v2x = buffer.getFloat(byteOffset + 36)
            val v2y = buffer.getFloat(byteOffset + 40)
            val v2z = buffer.getFloat(byteOffset + 44)

            byteOffset += 50

            if (!isFinitePoint(v0x, v0y, v0z) || !isFinitePoint(v1x, v1y, v1z) || !isFinitePoint(v2x, v2y, v2z)) {
                continue
            }

            val normal = resolveNormal(fnx, fny, fnz, v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z)
            val nx = normal[0]
            val ny = normal[1]
            val nz = normal[2]

            outIdx = writeTriangle(
                interleaved, outIdx,
                v0x, v0y, v0z,
                v1x, v1y, v1z,
                v2x, v2y, v2z,
                nx, ny, nz
            )

            minX = minOf(minX, v0x, v1x, v2x)
            maxX = maxOf(maxX, v0x, v1x, v2x)
            minY = minOf(minY, v0y, v1y, v2y)
            maxY = maxOf(maxY, v0y, v1y, v2y)
            minZ = minOf(minZ, v0z, v1z, v2z)
            maxZ = maxOf(maxZ, v0z, v1z, v2z)

            signedVolume6 += signedTetraVolume6(v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z)
        }

        val validTriCount = outIdx / floatsPerTri
        if (validTriCount == 0) {
            throw StlParseException("Aucun triangle géométriquement valide trouvé dans ce fichier STL.")
        }

        val finalBuffer = if (outIdx == interleaved.size) interleaved else interleaved.copyOf(outIdx)

        return StlMesh(
            name = cleanDisplayName(fileName),
            format = StlFormat.BINARY,
            triangleCount = validTriCount,
            interleavedVertices = finalBuffer,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            minZ = minZ,
            maxZ = maxZ,
            volumeMm3 = abs(signedVolume6) / 6.0,
            fileSizeBytes = bytes.size.toLong()
        )
    }

    private fun parseAscii(bytes: ByteArray, fileName: String): StlMesh {
        val text = String(bytes, Charsets.UTF_8)
        val floatsPerTri = 3 * StlMesh.FLOATS_PER_VERTEX
        var capacityTris = maxOf(256, bytes.size / 180)
        var interleaved = FloatArray(capacityTris * floatsPerTri)
        var outIdx = 0

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var signedVolume6 = 0.0

        var curNx = 0f
        var curNy = 0f
        var curNz = 0f

        val verts = FloatArray(9)
        var vertCountInFacet = 0

        val len = text.length
        var idx = 0

        fun nextToken(): String? {
            while (idx < len && text[idx].isWhitespace()) {
                idx++
            }
            if (idx >= len) return null
            val start = idx
            while (idx < len && !text[idx].isWhitespace()) {
                idx++
            }
            return text.substring(start, idx)
        }

        fun parseFloatToken(tok: String?): Float? {
            if (tok == null) return null
            val normalized = if (',' in tok) tok.replace(',', '.') else tok
            return normalized.toFloatOrNull()
        }

        while (true) {
            val token = nextToken() ?: break
            when {
                token.equals("normal", ignoreCase = true) -> {
                    curNx = parseFloatToken(nextToken()) ?: 0f
                    curNy = parseFloatToken(nextToken()) ?: 0f
                    curNz = parseFloatToken(nextToken()) ?: 0f
                    vertCountInFacet = 0
                }
                token.equals("vertex", ignoreCase = true) -> {
                    val vx = parseFloatToken(nextToken())
                    val vy = parseFloatToken(nextToken())
                    val vz = parseFloatToken(nextToken())
                    if (vx != null && vy != null && vz != null && vertCountInFacet < 3) {
                        val base = vertCountInFacet * 3
                        verts[base] = vx
                        verts[base + 1] = vy
                        verts[base + 2] = vz
                        vertCountInFacet++

                        if (vertCountInFacet == 3) {
                            val v0x = verts[0]
                            val v0y = verts[1]
                            val v0z = verts[2]
                            val v1x = verts[3]
                            val v1y = verts[4]
                            val v1z = verts[5]
                            val v2x = verts[6]
                            val v2y = verts[7]
                            val v2z = verts[8]

                            if (isFinitePoint(v0x, v0y, v0z) &&
                                isFinitePoint(v1x, v1y, v1z) &&
                                isFinitePoint(v2x, v2y, v2z)
                            ) {
                                val currentTris = outIdx / floatsPerTri
                                if (currentTris >= MAX_TRIANGLES) {
                                    throw StlParseException(
                                        "Modèle ASCII trop volumineux (maximum supporté : $MAX_TRIANGLES triangles)."
                                    )
                                }
                                if (outIdx + floatsPerTri > interleaved.size) {
                                    capacityTris = minOf(MAX_TRIANGLES, capacityTris * 2)
                                    interleaved = interleaved.copyOf(capacityTris * floatsPerTri)
                                }

                                val normal = resolveNormal(
                                    curNx, curNy, curNz,
                                    v0x, v0y, v0z,
                                    v1x, v1y, v1z,
                                    v2x, v2y, v2z
                                )

                                outIdx = writeTriangle(
                                    interleaved, outIdx,
                                    v0x, v0y, v0z,
                                    v1x, v1y, v1z,
                                    v2x, v2y, v2z,
                                    normal[0], normal[1], normal[2]
                                )

                                minX = minOf(minX, v0x, v1x, v2x)
                                maxX = maxOf(maxX, v0x, v1x, v2x)
                                minY = minOf(minY, v0y, v1y, v2y)
                                maxY = maxOf(maxY, v0y, v1y, v2y)
                                minZ = minOf(minZ, v0z, v1z, v2z)
                                maxZ = maxOf(maxZ, v0z, v1z, v2z)

                                signedVolume6 += signedTetraVolume6(
                                    v0x, v0y, v0z,
                                    v1x, v1y, v1z,
                                    v2x, v2y, v2z
                                )
                            }
                            vertCountInFacet = 0
                        }
                    }
                }
            }
        }

        val triCount = outIdx / floatsPerTri
        if (triCount == 0) {
            throw StlParseException("Aucun triangle trouvé dans le fichier STL ASCII.")
        }

        return StlMesh(
            name = cleanDisplayName(fileName),
            format = StlFormat.ASCII,
            triangleCount = triCount,
            interleavedVertices = interleaved.copyOf(outIdx),
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            minZ = minZ,
            maxZ = maxZ,
            volumeMm3 = abs(signedVolume6) / 6.0,
            fileSizeBytes = bytes.size.toLong()
        )
    }

    private fun readUint32Le(bytes: ByteArray, offset: Int): Long {
        val b0 = bytes[offset].toLong() and 0xFFL
        val b1 = bytes[offset + 1].toLong() and 0xFFL
        val b2 = bytes[offset + 2].toLong() and 0xFFL
        val b3 = bytes[offset + 3].toLong() and 0xFFL
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun isFinitePoint(x: Float, y: Float, z: Float): Boolean {
        return x.isFinite() && y.isFinite() && z.isFinite()
    }

    private fun resolveNormal(
        fnx: Float, fny: Float, fnz: Float,
        v0x: Float, v0y: Float, v0z: Float,
        v1x: Float, v1y: Float, v1z: Float,
        v2x: Float, v2y: Float, v2z: Float
    ): FloatArray {
        // Calculer la normale géométrique (v1 - v0) x (v2 - v0)
        val e1x = v1x - v0x
        val e1y = v1y - v0y
        val e1z = v1z - v0z

        val e2x = v2x - v0x
        val e2y = v2y - v0y
        val e2z = v2z - v0z

        val cx = e1y * e2z - e1z * e2y
        val cy = e1z * e2x - e1x * e2z
        val cz = e1x * e2y - e1y * e2x
        val cLenSq = cx * cx + cy * cy + cz * cz

        if (fnx.isFinite() && fny.isFinite() && fnz.isFinite()) {
            val fLenSq = fnx * fnx + fny * fny + fnz * fnz
            if (fLenSq > 1e-10f) {
                val inv = 1.0f / sqrt(fLenSq)
                return floatArrayOf(fnx * inv, fny * inv, fnz * inv)
            }
        }

        if (cLenSq > 1e-20f) {
            val inv = 1.0f / sqrt(cLenSq)
            return floatArrayOf(cx * inv, cy * inv, cz * inv)
        }

        return floatArrayOf(0f, 0f, 1f)
    }

    private fun writeTriangle(
        out: FloatArray,
        startIdx: Int,
        v0x: Float, v0y: Float, v0z: Float,
        v1x: Float, v1y: Float, v1z: Float,
        v2x: Float, v2y: Float, v2z: Float,
        nx: Float, ny: Float, nz: Float
    ): Int {
        var i = startIdx
        // Sommet 0 -> barycentric (1, 0, 0)
        out[i++] = v0x; out[i++] = v0y; out[i++] = v0z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 1f; out[i++] = 0f

        // Sommet 1 -> barycentric (0, 1, 0)
        out[i++] = v1x; out[i++] = v1y; out[i++] = v1z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 0f; out[i++] = 1f

        // Sommet 2 -> barycentric (0, 0, 1) -> encodé (0, 0) car bz = 1 - bx - by
        out[i++] = v2x; out[i++] = v2y; out[i++] = v2z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 0f; out[i++] = 0f
        return i
    }

    private fun signedTetraVolume6(
        v0x: Float, v0y: Float, v0z: Float,
        v1x: Float, v1y: Float, v1z: Float,
        v2x: Float, v2y: Float, v2z: Float
    ): Double {
        val x0 = v0x.toDouble(); val y0 = v0y.toDouble(); val z0 = v0z.toDouble()
        val x1 = v1x.toDouble(); val y1 = v1y.toDouble(); val z1 = v1z.toDouble()
        val x2 = v2x.toDouble(); val y2 = v2y.toDouble(); val z2 = v2z.toDouble()
        return x0 * (y1 * z2 - z1 * y2) +
            y0 * (z1 * x2 - x1 * z2) +
            z0 * (x1 * y2 - y1 * x2)
    }

    private fun cleanDisplayName(rawName: String): String {
        val trimmed = rawName.trim()
        return if (trimmed.isEmpty()) "Modèle.stl" else trimmed
    }
}
