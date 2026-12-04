package com.stlviewer3d.app.parser

import com.stlviewer3d.app.model.StlFormat
import com.stlviewer3d.app.model.StlMesh
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Parseurs dédiés pour les fichiers Wavefront .OBJ et les archives d'impression 3D .3MF.
 */
object ObjAndThreeMfParser {

    private const val MAX_TRIANGLES = 2_500_000
    private const val OVERHANG_NZ_THRESHOLD = -0.70710677f // -cos(45°)

    fun parseObj(
        bytes: ByteArray,
        fileName: String,
        onProgress: ((Int) -> Unit)? = null
    ): StlMesh {
        val text = String(bytes, Charsets.UTF_8)
        val lines = text.lineSequence().toList()
        if (lines.isEmpty()) {
            throw StlParseException("Le fichier OBJ est vide.")
        }

        var posCap = 1024 * 3
        var positions = FloatArray(posCap)
        var posCount = 0

        var normCap = 1024 * 3
        var normals = FloatArray(normCap)
        var normCount = 0

        val floatsPerTri = 3 * StlMesh.FLOATS_PER_VERTEX
        var triCap = 1024
        var interleaved = FloatArray(triCap * floatsPerTri)
        var outIdx = 0

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var signedVolume6 = 0.0
        var surfaceArea = 0.0
        var overhangArea = 0.0

        val totalLines = lines.size.coerceAtLeast(1)
        var lastReportedPct = -1

        val faceVertIndices = IntArray(64)
        val faceNormIndices = IntArray(64)

        for ((lineIdx, rawLine) in lines.withIndex()) {
            if (onProgress != null && (lineIdx and 0x3FF) == 0) {
                val pct = ((lineIdx * 95L) / totalLines).toInt()
                if (pct != lastReportedPct) {
                    lastReportedPct = pct
                    onProgress(pct)
                }
            }

            val line = rawLine.substringBefore('#').trim()
            if (line.length < 2) continue

            when {
                line.startsWith("v ") || line.startsWith("v\t") -> {
                    val parts = splitWhitespace(line)
                    if (parts.size >= 4) {
                        val x = parts[1].toFloatOrNull() ?: continue
                        val y = parts[2].toFloatOrNull() ?: continue
                        val z = parts[3].toFloatOrNull() ?: continue
                        if (posCount * 3 + 3 > positions.size) {
                            posCap *= 2
                            positions = positions.copyOf(posCap)
                        }
                        val b = posCount * 3
                        positions[b] = x
                        positions[b + 1] = y
                        positions[b + 2] = z
                        posCount++
                    }
                }

                line.startsWith("vn ") || line.startsWith("vn\t") -> {
                    val parts = splitWhitespace(line)
                    if (parts.size >= 4) {
                        val nx = parts[1].toFloatOrNull() ?: continue
                        val ny = parts[2].toFloatOrNull() ?: continue
                        val nz = parts[3].toFloatOrNull() ?: continue
                        if (normCount * 3 + 3 > normals.size) {
                            normCap *= 2
                            normals = normals.copyOf(normCap)
                        }
                        val b = normCount * 3
                        normals[b] = nx
                        normals[b + 1] = ny
                        normals[b + 2] = nz
                        normCount++
                    }
                }

                line.startsWith("f ") || line.startsWith("f\t") -> {
                    val parts = splitWhitespace(line)
                    val cornerCount = (parts.size - 1).coerceAtMost(faceVertIndices.size)
                    if (cornerCount < 3) continue

                    var validCorners = 0
                    for (c in 0 until cornerCount) {
                        val spec = parts[c + 1]
                        val slash1 = spec.indexOf('/')
                        val vStr = if (slash1 == -1) spec else spec.substring(0, slash1)
                        val rawV = vStr.toIntOrNull() ?: continue
                        val resolvedV = if (rawV > 0) rawV - 1 else posCount + rawV
                        if (resolvedV !in 0 until posCount) continue

                        var resolvedN = -1
                        if (slash1 != -1) {
                            val slash2 = spec.indexOf('/', slash1 + 1)
                            if (slash2 != -1 && slash2 + 1 < spec.length) {
                                val rawN = spec.substring(slash2 + 1).toIntOrNull()
                                if (rawN != null) {
                                    val rn = if (rawN > 0) rawN - 1 else normCount + rawN
                                    if (rn in 0 until normCount) resolvedN = rn
                                }
                            }
                        }

                        faceVertIndices[validCorners] = resolvedV
                        faceNormIndices[validCorners] = resolvedN
                        validCorners++
                    }

                    // Triangulation en éventail (supporte triangles, quads et polygones)
                    val i0 = faceVertIndices[0] * 3
                    val v0x = positions[i0]
                    val v0y = positions[i0 + 1]
                    val v0z = positions[i0 + 2]

                    for (k in 1 until validCorners - 1) {
                        val i1 = faceVertIndices[k] * 3
                        val i2 = faceVertIndices[k + 1] * 3
                        val v1x = positions[i1]; val v1y = positions[i1 + 1]; val v1z = positions[i1 + 2]
                        val v2x = positions[i2]; val v2y = positions[i2 + 1]; val v2z = positions[i2 + 2]

                        val currentTris = outIdx / floatsPerTri
                        if (currentTris >= MAX_TRIANGLES) {
                            throw StlParseException("Modèle OBJ trop volumineux.")
                        }
                        if (outIdx + floatsPerTri > interleaved.size) {
                            triCap = minOf(MAX_TRIANGLES, triCap * 2)
                            interleaved = interleaved.copyOf(triCap * floatsPerTri)
                        }

                        var fnx = 0f; var fny = 0f; var fnz = 0f
                        val nIdx = faceNormIndices[0]
                        if (nIdx >= 0) {
                            val nb = nIdx * 3
                            fnx = normals[nb]; fny = normals[nb + 1]; fnz = normals[nb + 2]
                        }

                        val metrics = StlParser.computeNormalAndArea(
                            fnx, fny, fnz,
                            v0x, v0y, v0z,
                            v1x, v1y, v1z,
                            v2x, v2y, v2z
                        )
                        val nx = metrics[0]; val ny = metrics[1]; val nz = metrics[2]
                        val area = metrics[3].toDouble()

                        outIdx = StlParser.appendInterleavedTriangle(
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

                        surfaceArea += area
                        if (nz < OVERHANG_NZ_THRESHOLD && v0z > minZ + 0.05f) {
                            overhangArea += area
                        }
                        signedVolume6 += StlParser.computeSignedTetraVolume6(
                            v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z
                        )
                    }
                }
            }
        }

        val triCount = outIdx / floatsPerTri
        if (triCount == 0) {
            throw StlParseException(" aucune face 3D trouvée dans ce fichier OBJ.")
        }

        val trimmed = interleaved.copyOf(outIdx)
        val maxSpan = maxOf(maxX - minX, maxY - minY, maxZ - minZ)
        val diag = MeshAnalyzer.analyze(trimmed, triCount, minX, minY, minZ, maxSpan)
        onProgress?.invoke(100)

        return StlMesh(
            name = fileName.ifBlank { "Modèle.obj" },
            format = StlFormat.OBJ,
            triangleCount = triCount,
            interleavedVertices = trimmed,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            minZ = minZ,
            maxZ = maxZ,
            volumeMm3 = abs(signedVolume6) / 6.0,
            fileSizeBytes = bytes.size.toLong(),
            surfaceAreaMm2 = surfaceArea,
            overhangAreaMm2 = overhangArea,
            diagnostics = diag
        )
    }

    /**
     * Parse un fichier .3MF (conteneur ZIP contenant un ou plusieurs fichiers XML .model).
     */
    fun parse3mf(
        bytes: ByteArray,
        fileName: String,
        onProgress: ((Int) -> Unit)? = null
    ): StlMesh {
        val modelXmlContents = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && entry.name.lowercase().endsWith(".model")) {
                    modelXmlContents.add(String(zis.readBytes(), Charsets.UTF_8))
                }
                zis.closeEntry()
            }
        }

        if (modelXmlContents.isEmpty()) {
            throw StlParseException("Archive .3mf invalide (aucun fichier .model trouvé).")
        }

        val floatsPerTri = 3 * StlMesh.FLOATS_PER_VERTEX
        var triCap = 2048
        var interleaved = FloatArray(triCap * floatsPerTri)
        var outIdx = 0

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var signedVolume6 = 0.0
        var surfaceArea = 0.0
        var overhangArea = 0.0

        val vertexTagRegex = Regex("""<vertex\b[^>]*>""", RegexOption.IGNORE_CASE)
        val triangleTagRegex = Regex("""<triangle\b[^>]*>""", RegexOption.IGNORE_CASE)
        val meshBlockRegex = Regex("""<mesh\b[^>]*>(.*?)</mesh>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        for ((xmlIdx, xml) in modelXmlContents.withIndex()) {
            onProgress?.invoke(((xmlIdx * 80) / modelXmlContents.size.coerceAtLeast(1)).coerceIn(5, 85))

            for (meshMatch in meshBlockRegex.findAll(xml)) {
                val meshContent = meshMatch.groupValues[1]

                var posCap = 1024 * 3
                var positions = FloatArray(posCap)
                var posCount = 0

                for (vMatch in vertexTagRegex.findAll(meshContent)) {
                    val tag = vMatch.value
                    val vx = extractXmlFloatAttr(tag, "x") ?: continue
                    val vy = extractXmlFloatAttr(tag, "y") ?: continue
                    val vz = extractXmlFloatAttr(tag, "z") ?: continue
                    if (posCount * 3 + 3 > positions.size) {
                        posCap *= 2
                        positions = positions.copyOf(posCap)
                    }
                    val b = posCount * 3
                    positions[b] = vx
                    positions[b + 1] = vy
                    positions[b + 2] = vz
                    posCount++
                }

                if (posCount < 3) continue

                for (tMatch in triangleTagRegex.findAll(meshContent)) {
                    val tag = tMatch.value
                    val i0 = extractXmlIntAttr(tag, "v1") ?: continue
                    val i1 = extractXmlIntAttr(tag, "v2") ?: continue
                    val i2 = extractXmlIntAttr(tag, "v3") ?: continue
                    if (i0 !in 0 until posCount || i1 !in 0 until posCount || i2 !in 0 until posCount) continue

                    val b0 = i0 * 3; val b1 = i1 * 3; val b2 = i2 * 3
                    val v0x = positions[b0]; val v0y = positions[b0 + 1]; val v0z = positions[b0 + 2]
                    val v1x = positions[b1]; val v1y = positions[b1 + 1]; val v1z = positions[b1 + 2]
                    val v2x = positions[b2]; val v2y = positions[b2 + 1]; val v2z = positions[b2 + 2]

                    val currentTris = outIdx / floatsPerTri
                    if (currentTris >= MAX_TRIANGLES) {
                        throw StlParseException("Modèle 3MF trop volumineux.")
                    }
                    if (outIdx + floatsPerTri > interleaved.size) {
                        triCap = minOf(MAX_TRIANGLES, triCap * 2)
                        interleaved = interleaved.copyOf(triCap * floatsPerTri)
                    }

                    val metrics = StlParser.computeNormalAndArea(
                        0f, 0f, 0f,
                        v0x, v0y, v0z,
                        v1x, v1y, v1z,
                        v2x, v2y, v2z
                    )
                    val nx = metrics[0]; val ny = metrics[1]; val nz = metrics[2]
                    val area = metrics[3].toDouble()

                    outIdx = StlParser.appendInterleavedTriangle(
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

                    surfaceArea += area
                    if (nz < OVERHANG_NZ_THRESHOLD) {
                        overhangArea += area
                    }
                    signedVolume6 += StlParser.computeSignedTetraVolume6(
                        v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z
                    )
                }
            }
        }

        val triCount = outIdx / floatsPerTri
        if (triCount == 0) {
            throw StlParseException("Aucun maillage triangulaire trouvé dans ce fichier .3mf.")
        }

        val trimmed = interleaved.copyOf(outIdx)
        val maxSpan = maxOf(maxX - minX, maxY - minY, maxZ - minZ)
        val diag = MeshAnalyzer.analyze(trimmed, triCount, minX, minY, minZ, maxSpan)
        onProgress?.invoke(100)

        return StlMesh(
            name = fileName.ifBlank { "Modèle.3mf" },
            format = StlFormat.THREE_MF,
            triangleCount = triCount,
            interleavedVertices = trimmed,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            minZ = minZ,
            maxZ = maxZ,
            volumeMm3 = abs(signedVolume6) / 6.0,
            fileSizeBytes = bytes.size.toLong(),
            surfaceAreaMm2 = surfaceArea,
            overhangAreaMm2 = overhangArea,
            diagnostics = diag
        )
    }

    private fun splitWhitespace(s: String): List<String> {
        val res = ArrayList<String>(6)
        var i = 0
        val n = s.length
        while (i < n) {
            while (i < n && s[i].isWhitespace()) i++
            if (i >= n) break
            val start = i
            while (i < n && !s[i].isWhitespace()) i++
            res.add(s.substring(start, i))
        }
        return res
    }

    private fun extractXmlFloatAttr(tag: String, attrName: String): Float? {
        val raw = extractXmlAttr(tag, attrName) ?: return null
        return raw.toFloatOrNull()
    }

    private fun extractXmlIntAttr(tag: String, attrName: String): Int? {
        val raw = extractXmlAttr(tag, attrName) ?: return null
        return raw.toIntOrNull()
    }

    private fun extractXmlAttr(tag: String, attrName: String): String? {
        val len = tag.length
        var idx = 0
        while (idx < len) {
            val found = tag.indexOf(attrName, idx, ignoreCase = true)
            if (found == -1) return null
            val beforeOk = found == 0 || tag[found - 1].isWhitespace()
            val afterPos = found + attrName.length
            if (beforeOk && afterPos < len) {
                var eq = afterPos
                while (eq < len && tag[eq].isWhitespace()) eq++
                if (eq < len && tag[eq] == '=') {
                    var q = eq + 1
                    while (q < len && tag[q].isWhitespace()) q++
                    if (q < len && (tag[q] == '"' || tag[q] == '\'')) {
                        val quoteChar = tag[q]
                        val endQ = tag.indexOf(quoteChar, q + 1)
                        if (endQ != -1) {
                            return tag.substring(q + 1, endQ).trim()
                        }
                    }
                }
            }
            idx = afterPos
        }
        return null
    }
}
