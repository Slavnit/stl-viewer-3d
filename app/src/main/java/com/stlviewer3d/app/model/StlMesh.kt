package com.stlviewer3d.app.model

enum class StlFormat(val label: String) {
    BINARY("STL Binaire"),
    ASCII("STL ASCII")
}

enum class RenderMode(val label: String) {
    SHADED("Plein"),
    SHADED_EDGES("Arêtes"),
    WIREFRAME("Fil de fer")
}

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
        description = "Support asymétrique avec engrenage — idéal pour tester les vues Face, Dessus, Droite et Iso"
    ),
    TORUS_KNOT(
        assetFileName = "demo_torus_knot.stl",
        displayTitle = "Nœud torique 3D (Démo)",
        description = "Sculpture courbe à 6 400 triangles — idéale pour tester l'ombrage et la rotation 360°"
    )
}

/**
 * Représente un maillage 3D STL prêt à être envoyé dans un VBO OpenGL ES.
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
    val fileSizeBytes: Long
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
            val r = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
            return if (r < 1e-4f) 1.0f else r
        }

    companion object {
        const val FLOATS_PER_VERTEX = 8
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}
