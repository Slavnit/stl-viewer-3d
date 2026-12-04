package com.stlviewer3d.app.model

import kotlin.math.abs
import kotlin.math.sqrt

enum class StlFormat(val label: String) {
    BINARY("STL Binaire"),
    ASCII("STL ASCII"),
    OBJ("Wavefront OBJ"),
    THREE_MF("Impression 3MF")
}

enum class RenderMode(val label: String) {
    SHADED("Plein"),
    SHADED_EDGES("Arêtes"),
    WIREFRAME("Fil de fer"),
    XRAY("Rayons X"),
    METALLIC("Métal"),
    CLAY("Argile"),
    OVERHANGS("Surplombs >45°")
}

enum class SectionAxis(val label: String) {
    NONE("Off"),
    X("Axe X"),
    Y("Axe Y"),
    Z("Axe Z")
}

data class SectionPlaneState(
    val axis: SectionAxis = SectionAxis.NONE,
    val fraction: Float = 0.5f,
    val inverted: Boolean = false
)

enum class PrintMaterial(
    val label: String,
    val densityGPerCm3: Double,
    val isResin: Boolean = false
) {
    PLA("PLA", 1.24),
    PETG("PETG", 1.27),
    ABS("ABS / ASA", 1.05),
    TPU("TPU", 1.21),
    RESIN("Résine SLA", 1.12, isResin = true)
}

data class Point3D(val x: Float, val y: Float, val z: Float)

data class MeasurementState(
    val enabled: Boolean = false,
    val pointA: Point3D? = null,
    val pointB: Point3D? = null
) {
    val distanceMm: Float?
        get() {
            val a = pointA ?: return null
            val b = pointB ?: return null
            val dx = b.x - a.x
            val dy = b.y - a.y
            val dz = b.z - a.z
            return sqrt(dx * dx + dy * dy + dz * dz)
        }

    val deltaX: Float
        get() = if (pointA != null && pointB != null) abs(pointB.x - pointA.x) else 0f

    val deltaY: Float
        get() = if (pointA != null && pointB != null) abs(pointB.y - pointA.y) else 0f

    val deltaZ: Float
        get() = if (pointA != null && pointB != null) abs(pointB.z - pointA.z) else 0f
}

data class MeshDiagnostics(
    val isWatertight: Boolean,
    val openEdges: Int,
    val nonManifoldEdges: Int
)

enum class ModelColorPreset(
    val label: String,
    val r: Float,
    val g: Float,
    val b: Float,
    val previewColorHex: Long
) {
    STUDIO_CYAN("Bleu Studio", 0.25f, 0.72f, 0.96f, 0xFF40B8F5),
    TITANIUM_SILVER("Titane", 0.76f, 0.80f, 0.86f, 0xFFC2CCDB),
    AMBER_GOLD("Ambre", 0.96f, 0.68f, 0.22f, 0xFFF5AD38),
    EMERALD_MINT("Émeraude", 0.20f, 0.83f, 0.60f, 0xFF34D399),
    CORAL_ORANGE("Corail", 0.96f, 0.42f, 0.36f, 0xFFF56B5C)
}

enum class DemoModel(
    val assetFileName: String,
    val displayTitle: String,
    val description: String
) {
    MECHANICAL_PART(
        assetFileName = "demo_mechanical_part.stl",
        displayTitle = "Pièce mécanique (Démo)",
        description = "Support asymétrique avec engrenage — idéal pour tester la coupe 3D, la règle mm et les vues CAO"
    ),
    TORUS_KNOT(
        assetFileName = "demo_torus_knot.stl",
        displayTitle = "Nœud torique 3D (Démo)",
        description = "Sculpture courbe à 6 400 triangles — idéale pour tester les matériaux Métal, Argile et Rayons X"
    )
}

/**
 * Maillage 3D prêt à être envoyé dans un VBO OpenGL ES.
 * Chaque sommet utilise 8 flottants entrelacés (32 octets alignés) :
 * [px, py, pz, nx, ny, nz, baryX, baryY] (avec baryZ = 1 - baryX - baryY).
 */
class StlMesh(
    val name: String,
    val format: StlFormat,
    val triangleCount: Int,
    val interleavedVertices: FloatArray,
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float,
    val volumeMm3: Double,
    val fileSizeBytes: Long,
    val surfaceAreaMm2: Double = 0.0,
    val overhangAreaMm2: Double = 0.0,
    val diagnostics: MeshDiagnostics? = null,
    val zipSiblingEntries: List<String> = emptyList()
) {
    val vertexCount: Int
        get() = triangleCount * 3

    val sizeX: Float
        get() = maxX - minX

    val sizeY: Float
        get() = maxY - minY

    val sizeZ: Float
        get() = maxZ - minZ

    val centerX: Float
        get() = (minX + maxX) * 0.5f

    val centerY: Float
        get() = (minY + maxY) * 0.5f

    val centerZ: Float
        get() = (minZ + maxZ) * 0.5f

    val boundingRadius: Float
        get() {
            val dx = sizeX * 0.5f
            val dy = sizeY * 0.5f
            val dz = sizeZ * 0.5f
            val r = sqrt(dx * dx + dy * dy + dz * dz)
            return if (r < 1e-4f) 1.0f else r
        }

    val overhangPercentage: Float
        get() = if (surfaceAreaMm2 > 1e-4) {
            ((overhangAreaMm2 / surfaceAreaMm2) * 100.0).toFloat().coerceIn(0f, 100f)
        } else {
            0f
        }

    companion object {
        const val FLOATS_PER_VERTEX = 8
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}
