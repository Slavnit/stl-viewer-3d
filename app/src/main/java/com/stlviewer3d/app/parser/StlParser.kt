package com.stlviewer3d.app.parser

import com.stlviewer3d.app.model.StlFormat
import com.stlviewer3d.app.model.StlMesh
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

class StlParseException(message: String) : Exception(message)

object StlParser {

    private const val MAX_TRIANGLES = 2_500_000
    private const val OVERHANG_NZ_THRESHOLD = -0.70710677f // -cos(45°)

    fun parse(
        inputStream: InputStream,
        fileName: String,
        totalBytesHint: Long = -1L,
        preferredZipEntry: String? = null,
        onProgress: ((Int) -> Unit)? = null
    ): StlMesh {
        val buffered = if (inputStream is BufferedInputStream) inputStream else BufferedInputStream(inputStream, 65536)
        buffered.mark(4096)
        val probe = ByteArray(4096)
        var probeLen = 0
        while (probeLen < probe.size) {
            val r = buffered.read(probe, probeLen, probe.size - probeLen)
            if (r <= 0) break
            probeLen += r
        }
        if (probeLen == 0) {
            throw StlParseException("Le fichier 3D est vide.")
        }
        buffered.reset()

        // Détection d'archive ZIP ou .3MF (signature PK\x03\x04)
        if (probeLen >= 4 &&
            probe[0] == 0x50.toByte() &&
            probe[1] == 0x4B.toByte() &&
            probe[2] == 0x03.toByte() &&
            probe[3] == 0x04.toByte()
        ) {
            val allBytes = readStreamWithProgress(buffered, totalBytesHint, onProgress, maxPercent = 35)
            return parseZipOr3mfContainer(allBytes, fileName, preferredZipEntry, onProgress)
        }

        val lowerName = fileName.lowercase()
        if (lowerName.endsWith(".obj") || looksLikeObj(probe, probeLen)) {
            val allBytes = readStreamWithProgress(buffered, totalBytesHint, onProgress, maxPercent = 25)
            return ObjAndThreeMfParser.parseObj(allBytes, fileName, onProgress)
        }

        // Streaming direct pour les gros fichiers STL binaires
        if (probeLen >= 84 && looksLikeBinaryStlHeader(probe, probeLen, totalBytesHint)) {
            return parseBinaryStreaming(buffered, fileName, totalBytesHint, onProgress)
        }

        val allBytes = readStreamWithProgress(buffered, totalBytesHint, onProgress, maxPercent = 30)
        return parse(allBytes, fileName, preferredZipEntry, onProgress)
    }

    fun parse(
        bytes: ByteArray,
        fileName: String,
        preferredZipEntry: String? = null,
        onProgress: ((Int) -> Unit)? = null
    ): StlMesh {
        if (bytes.isEmpty()) {
            throw StlParseException("Le fichier est vide.")
        }
        if (bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        ) {
            return parseZipOr3mfContainer(bytes, fileName, preferredZipEntry, onProgress)
        }

        if (fileName.lowercase().endsWith(".obj") || looksLikeObj(bytes, min(bytes.size, 4096))) {
            return ObjAndThreeMfParser.parseObj(bytes, fileName, onProgress)
        }

        if (bytes.size < 15) {
            throw StlParseException("Fichier trop court pour être un modèle 3D valide.")
        }

        return when (detectFormat(bytes)) {
            StlFormat.BINARY -> parseBinary(bytes, fileName, onProgress)
            StlFormat.ASCII -> parseAscii(bytes, fileName, onProgress)
            else -> throw StlParseException("Format 3D non supporté.")
        }
    }

    private fun parseZipOr3mfContainer(
        zipBytes: ByteArray,
        containerName: String,
        preferredEntry: String?,
        onProgress: ((Int) -> Unit)?
    ): StlMesh {
        var has3mfModel = false
        val supportedEntries = ArrayList<String>()
        val extractedEntries = LinkedHashMap<String, ByteArray>()

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val lower = entry.name.lowercase()
                    if (lower.endsWith(".model")) {
                        has3mfModel = true
                    } else if (
                        !entry.name.contains("__MACOSX") &&
                        (lower.endsWith(".stl") || lower.endsWith(".obj") || lower.endsWith(".3mf"))
                    ) {
                        supportedEntries.add(entry.name)
                        extractedEntries[entry.name] = zis.readBytes()
                    }
                }
                zis.closeEntry()
            }
        }

        if (has3mfModel && supportedEntries.isEmpty()) {
            return ObjAndThreeMfParser.parse3mf(zipBytes, containerName, onProgress)
        }

        if (supportedEntries.isEmpty()) {
            if (containerName.lowercase().endsWith(".3mf")) {
                return ObjAndThreeMfParser.parse3mf(zipBytes, containerName, onProgress)
            }
            throw StlParseException("Aucun fichier .stl, .3mf ou .obj trouvé dans cette archive ZIP.")
        }

        val chosenEntry = if (preferredEntry != null && extractedEntries.containsKey(preferredEntry)) {
            preferredEntry
        } else {
            supportedEntries.first()
        }
        val entryBytes = extractedEntries[chosenEntry]
            ?: throw StlParseException("Impossible d'extraire $chosenEntry de l'archive ZIP.")

        val shortEntryName = chosenEntry.substringAfterLast('/')
        val baseMesh = parse(entryBytes, shortEntryName, null, onProgress)

        return StlMesh(
            name = shortEntryName,
            format = baseMesh.format,
            triangleCount = baseMesh.triangleCount,
            interleavedVertices = baseMesh.interleavedVertices,
            minX = baseMesh.minX,
            maxX = baseMesh.maxX,
            minY = baseMesh.minY,
            maxY = baseMesh.maxY,
            minZ = baseMesh.minZ,
            maxZ = baseMesh.maxZ,
            volumeMm3 = baseMesh.volumeMm3,
            fileSizeBytes = entryBytes.size.toLong(),
            surfaceAreaMm2 = baseMesh.surfaceAreaMm2,
            overhangAreaMm2 = baseMesh.overhangAreaMm2,
            diagnostics = baseMesh.diagnostics,
            zipSiblingEntries = if (supportedEntries.size > 1) supportedEntries else emptyList()
        )
    }

    fun detectFormat(bytes: ByteArray): StlFormat {
        if (bytes.size >= 84) {
            val triCountUnsigned = readUint32Le(bytes, 80)
            val expectedBinarySize = 84L + triCountUnsigned * 50L
            if (triCountUnsigned in 1..MAX_TRIANGLES.toLong() && expectedBinarySize == bytes.size.toLong()) {
                return StlFormat.BINARY
            }
        }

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

        throw StlParseException("Format STL non reconnu (ni STL binaire, ni ASCII, ni OBJ/3MF).")
    }

    private fun looksLikeObj(probe: ByteArray, len: Int): Boolean {
        for (i in 0 until len) {
            val b = probe[i].toInt() and 0xFF
            if (b == 0) return false
        }
        val preview = String(probe, 0, len, Charsets.US_ASCII)
        var hasV = false
        var hasF = false
        for (raw in preview.lineSequence()) {
            val t = raw.trimStart()
            if (t.startsWith("v ")) hasV = true
            else if (t.startsWith("f ")) hasF = true
            if (hasV && hasF) return true
        }
        return false
    }

    private fun looksLikeBinaryStlHeader(probe: ByteArray, probeLen: Int, totalBytesHint: Long): Boolean {
        if (probeLen < 84) return false
        val triCount = readUint32Le(probe, 80)
        if (triCount !in 1..MAX_TRIANGLES.toLong()) return false
        if (totalBytesHint > 0 && 84L + triCount * 50L == totalBytesHint) return true

        for (i in 0 until probeLen) {
            val b = probe[i].toInt() and 0xFF
            if (b == 0) return true
        }
        return false
    }

    private fun parseBinaryStreaming(
        stream: InputStream,
        fileName: String,
        totalBytesHint: Long,
        onProgress: ((Int) -> Unit)?
    ): StlMesh {
        val header = ByteArray(84)
        if (readFully(stream, header, 84) < 84) {
            throw StlParseException("En-tête STL binaire incomplet.")
        }

        val rawTriCount = readUint32Le(header, 80)
        if (rawTriCount <= 0L || rawTriCount > MAX_TRIANGLES) {
            throw StlParseException("Nombre de triangles invalide ($rawTriCount).")
        }

        val triCount = rawTriCount.toInt()
        val floatsPerTri = 3 * StlMesh.FLOATS_PER_VERTEX
        val interleaved = FloatArray(triCount * floatsPerTri)

        val batchTris = 2048
        val batchBytes = ByteArray(batchTris * 50)
        val bb = ByteBuffer.wrap(batchBytes).order(ByteOrder.LITTLE_ENDIAN)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var signedVolume6 = 0.0
        var surfaceArea = 0.0
        var overhangArea = 0.0

        var remainingTris = triCount
        var processedTris = 0
        var outIdx = 0
        var totalReadBytes = 84L
        var lastPct = -1

        while (remainingTris > 0) {
            val toReadTris = min(remainingTris, batchTris)
            val neededBytes = toReadTris * 50
            val actualBytes = readFully(stream, batchBytes, neededBytes)
            val actualTris = actualBytes / 50
            if (actualTris == 0) break

            totalReadBytes += actualBytes
            var offset = 0
            for (i in 0 until actualTris) {
                val fnx = bb.getFloat(offset)
                val fny = bb.getFloat(offset + 4)
                val fnz = bb.getFloat(offset + 8)

                val v0x = bb.getFloat(offset + 12)
                val v0y = bb.getFloat(offset + 16)
                val v0z = bb.getFloat(offset + 20)

                val v1x = bb.getFloat(offset + 24)
                val v1y = bb.getFloat(offset + 28)
                val v1z = bb.getFloat(offset + 32)

                val v2x = bb.getFloat(offset + 36)
                val v2y = bb.getFloat(offset + 40)
                val v2z = bb.getFloat(offset + 44)
                offset += 50

                if (!isFinitePoint(v0x, v0y, v0z) || !isFinitePoint(v1x, v1y, v1z) || !isFinitePoint(v2x, v2y, v2z)) {
                    continue
                }

                val metrics = computeNormalAndArea(fnx, fny, fnz, v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z)
                val nx = metrics[0]; val ny = metrics[1]; val nz = metrics[2]
                val area = metrics[3].toDouble()

                outIdx = appendInterleavedTriangle(
                    interleaved, outIdx,
                    v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z,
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
                signedVolume6 += computeSignedTetraVolume6(v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z)
            }

            remainingTris -= actualTris
            processedTris += actualTris
            if (onProgress != null) {
                val pct = ((processedTris * 92L) / triCount).toInt()
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress(pct)
                }
            }
            if (actualTris < toReadTris) {
                throw StlParseException(
                    "Fichier STL binaire tronqué : $triCount triangles annoncés mais seulement $processedTris présents."
                )
            }
        }

        val validTriCount = outIdx / floatsPerTri
        if (validTriCount == 0) {
            throw StlParseException("Aucun triangle géométriquement valide dans ce fichier STL.")
        }

        val finalBuffer = if (outIdx == interleaved.size) interleaved else interleaved.copyOf(outIdx)
        val maxSpan = maxOf(maxX - minX, maxY - minY, maxZ - minZ)
        val diag = MeshAnalyzer.analyze(finalBuffer, validTriCount, minX, minY, minZ, maxSpan)
        onProgress?.invoke(100)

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
            fileSizeBytes = if (totalBytesHint > 0) totalBytesHint else totalReadBytes,
            surfaceAreaMm2 = surfaceArea,
            overhangAreaMm2 = overhangArea,
            diagnostics = diag
        )
    }

    private fun parseBinary(
        bytes: ByteArray,
        fileName: String,
        onProgress: ((Int) -> Unit)?
    ): StlMesh {
        if (bytes.size < 84) {
            throw StlParseException("En-tête STL binaire incomplet.")
        }
        val rawTriCount = readUint32Le(bytes, 80)
        val availableTriangles = ((bytes.size - 84) / 50).toLong()
        if (availableTriangles > 0 && rawTriCount > availableTriangles) {
            throw StlParseException(
                "Fichier STL binaire tronqué : $rawTriCount triangles annoncés mais seulement $availableTriangles présents."
            )
        }
        if (rawTriCount <= 0L || availableTriangles <= 0L) {
            throw StlParseException("Le modèle STL ne contient aucun triangle.")
        }
        return parseBinaryStreaming(ByteArrayInputStream(bytes), fileName, bytes.size.toLong(), onProgress)
    }

    private fun parseAscii(
        bytes: ByteArray,
        fileName: String,
        onProgress: ((Int) -> Unit)?
    ): StlMesh {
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
        var surfaceArea = 0.0
        var overhangArea = 0.0

        var curNx = 0f
        var curNy = 0f
        var curNz = 0f

        val verts = FloatArray(9)
        var vertCountInFacet = 0

        val len = text.length.coerceAtLeast(1)
        var idx = 0
        var lastPct = -1

        fun nextToken(): String? {
            while (idx < text.length && text[idx].isWhitespace()) idx++
            if (idx >= text.length) return null
            val start = idx
            while (idx < text.length && !text[idx].isWhitespace()) idx++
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
                            val v0x = verts[0]; val v0y = verts[1]; val v0z = verts[2]
                            val v1x = verts[3]; val v1y = verts[4]; val v1z = verts[5]
                            val v2x = verts[6]; val v2y = verts[7]; val v2z = verts[8]

                            if (isFinitePoint(v0x, v0y, v0z) &&
                                isFinitePoint(v1x, v1y, v1z) &&
                                isFinitePoint(v2x, v2y, v2z)
                            ) {
                                val currentTris = outIdx / floatsPerTri
                                if (currentTris >= MAX_TRIANGLES) {
                                    throw StlParseException("Modèle ASCII trop volumineux.")
                                }
                                if (outIdx + floatsPerTri > interleaved.size) {
                                    capacityTris = minOf(MAX_TRIANGLES, capacityTris * 2)
                                    interleaved = interleaved.copyOf(capacityTris * floatsPerTri)
                                }

                                val metrics = computeNormalAndArea(
                                    curNx, curNy, curNz,
                                    v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z
                                )
                                val nx = metrics[0]; val ny = metrics[1]; val nz = metrics[2]
                                val area = metrics[3].toDouble()

                                outIdx = appendInterleavedTriangle(
                                    interleaved, outIdx,
                                    v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z,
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
                                signedVolume6 += computeSignedTetraVolume6(
                                    v0x, v0y, v0z, v1x, v1y, v1z, v2x, v2y, v2z
                                )

                                if (onProgress != null && (currentTris and 0x3FF) == 0) {
                                    val pct = 30 + ((idx * 62L) / len).toInt()
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress(pct)
                                    }
                                }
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

        val trimmed = interleaved.copyOf(outIdx)
        val maxSpan = maxOf(maxX - minX, maxY - minY, maxZ - minZ)
        val diag = MeshAnalyzer.analyze(trimmed, triCount, minX, minY, minZ, maxSpan)
        onProgress?.invoke(100)

        return StlMesh(
            name = cleanDisplayName(fileName),
            format = StlFormat.ASCII,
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

    private fun readStreamWithProgress(
        stream: InputStream,
        totalBytesHint: Long,
        onProgress: ((Int) -> Unit)?,
        maxPercent: Int
    ): ByteArray {
        val out = ByteArrayOutputStream(if (totalBytesHint in 1..32_000_000) totalBytesHint.toInt() else 65536)
        val buf = ByteArray(65536)
        var readSoFar = 0L
        var lastPct = -1
        while (true) {
            val r = stream.read(buf)
            if (r < 0) break
            out.write(buf, 0, r)
            readSoFar += r
            if (onProgress != null && totalBytesHint > 0) {
                val pct = ((readSoFar * maxPercent) / totalBytesHint).toInt().coerceIn(0, maxPercent)
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress(pct)
                }
            }
        }
        return out.toByteArray()
    }

    private fun readFully(stream: InputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val r = stream.read(buffer, total, length - total)
            if (r <= 0) break
            total += r
        }
        return total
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

    /**
     * Retourne [nx, ny, nz, areaMm2].
     */
    internal fun computeNormalAndArea(
        fnx: Float, fny: Float, fnz: Float,
        v0x: Float, v0y: Float, v0z: Float,
        v1x: Float, v1y: Float, v1z: Float,
        v2x: Float, v2y: Float, v2z: Float
    ): FloatArray {
        val e1x = v1x - v0x
        val e1y = v1y - v0y
        val e1z = v1z - v0z

        val e2x = v2x - v0x
        val e2y = v2y - v0y
        val e2z = v2z - v0z

        val cx = e1y * e2z - e1z * e2y
        val cy = e1z * e2x - e1x * e2z
        val cz = e1x * e2y - e1y * e2x
        val crossLen = sqrt(cx * cx + cy * cy + cz * cz)
        val area = crossLen * 0.5f

        if (fnx.isFinite() && fny.isFinite() && fnz.isFinite()) {
            val fLenSq = fnx * fnx + fny * fny + fnz * fnz
            if (fLenSq > 1e-10f) {
                val inv = 1.0f / sqrt(fLenSq)
                return floatArrayOf(fnx * inv, fny * inv, fnz * inv, area)
            }
        }

        if (crossLen > 1e-10f) {
            val inv = 1.0f / crossLen
            return floatArrayOf(cx * inv, cy * inv, cz * inv, area)
        }

        return floatArrayOf(0f, 0f, 1f, 0f)
    }

    internal fun appendInterleavedTriangle(
        out: FloatArray,
        startIdx: Int,
        v0x: Float, v0y: Float, v0z: Float,
        v1x: Float, v1y: Float, v1z: Float,
        v2x: Float, v2y: Float, v2z: Float,
        nx: Float, ny: Float, nz: Float
    ): Int {
        var i = startIdx
        out[i++] = v0x; out[i++] = v0y; out[i++] = v0z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 1f; out[i++] = 0f

        out[i++] = v1x; out[i++] = v1y; out[i++] = v1z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 0f; out[i++] = 1f

        out[i++] = v2x; out[i++] = v2y; out[i++] = v2z
        out[i++] = nx; out[i++] = ny; out[i++] = nz
        out[i++] = 0f; out[i++] = 0f
        return i
    }

    internal fun computeSignedTetraVolume6(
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
