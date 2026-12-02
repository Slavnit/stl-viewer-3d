package com.stlviewer3d.app

import com.stlviewer3d.app.model.StlFormat
import com.stlviewer3d.app.parser.StlParseException
import com.stlviewer3d.app.parser.StlParser
import com.stlviewer3d.app.renderer.CameraController
import com.stlviewer3d.app.renderer.ViewPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StlParserAndCameraTest {

    @Test
    fun parseAsciiBox_computesExactDimensionsNormalsAndVolume() {
        // Pavé droit 10 x 20 x 30 mm (volume attendu = 6000 mm³), avec normales nulles à recalculer
        val asciiStl = """
            solid test_box
              facet normal 0 0 0
                outer loop
                  vertex 0 0 0
                  vertex 0 20 0
                  vertex 10 20 0
                endloop
              endfacet
              facet normal 0 0 0
                outer loop
                  vertex 0 0 0
                  vertex 10 20 0
                  vertex 10 0 0
                endloop
              endfacet
              facet normal 0 0 1
                outer loop
                  vertex 0 0 30
                  vertex 10 0 30
                  vertex 10 20 30
                endloop
              endfacet
              facet normal 0 0 1
                outer loop
                  vertex 0 0 30
                  vertex 10 20 30
                  vertex 0 20 30
                endloop
              endfacet
              facet normal 0 -1 0
                outer loop
                  vertex 0 0 0
                  vertex 10 0 0
                  vertex 10 0 30
                endloop
              endfacet
              facet normal 0 -1 0
                outer loop
                  vertex 0 0 0
                  vertex 10 0 30
                  vertex 0 0 30
                endloop
              endfacet
              facet normal 0 1 0
                outer loop
                  vertex 10 20 0
                  vertex 0 20 0
                  vertex 0 20 30
                endloop
              endfacet
              facet normal 0 1 0
                outer loop
                  vertex 10 20 0
                  vertex 0 20 30
                  vertex 10 20 30
                endloop
              endfacet
              facet normal -1 0 0
                outer loop
                  vertex 0 20 0
                  vertex 0 0 0
                  vertex 0 0 30
                endloop
              endfacet
              facet normal -1 0 0
                outer loop
                  vertex 0 20 0
                  vertex 0 0 30
                  vertex 0 20 30
                endloop
              endfacet
              facet normal 1 0 0
                outer loop
                  vertex 10 0 0
                  vertex 10 20 0
                  vertex 10 20 30
                endloop
              endfacet
              facet normal 1 0 0
                outer loop
                  vertex 10 0 0
                  vertex 10 20 30
                  vertex 10 0 30
                endloop
              endfacet
            endsolid test_box
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val mesh = StlParser.parse(asciiStl, "box.stl")
        assertEquals(StlFormat.ASCII, mesh.format)
        assertEquals(12, mesh.triangleCount)
        assertEquals(10f, mesh.sizeX, 1e-4f)
        assertEquals(20f, mesh.sizeY, 1e-4f)
        assertEquals(30f, mesh.sizeZ, 1e-4f)
        assertEquals(6000.0, mesh.volumeMm3, 1e-2)

        // Vérifier que la normale recalculée du premier triangle (0,0,0 -> 0,20,0 -> 10,20,0) pointe vers -Z
        val nz = mesh.interleavedVertices[5]
        assertEquals(-1f, nz, 1e-4f)
    }

    @Test
    fun parseBinaryWithSolidHeader_detectsBinaryCorrectly() {
        val bb = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN)
        val header = "solid binary_exported_from_cad".toByteArray(Charsets.US_ASCII)
        bb.put(header)
        bb.position(80)
        bb.putInt(1) // 1 triangle

        // Normal (0, 0, 1)
        bb.putFloat(0f); bb.putFloat(0f); bb.putFloat(1f)
        // V0, V1, V2
        bb.putFloat(0f); bb.putFloat(0f); bb.putFloat(0f)
        bb.putFloat(15f); bb.putFloat(0f); bb.putFloat(0f)
        bb.putFloat(0f); bb.putFloat(25f); bb.putFloat(0f)
        bb.putShort(0)

        val mesh = StlParser.parse(bb.array(), "solid_header_binary.stl")
        assertEquals(StlFormat.BINARY, mesh.format)
        assertEquals(1, mesh.triangleCount)
        assertEquals(15f, mesh.sizeX, 1e-4f)
        assertEquals(25f, mesh.sizeY, 1e-4f)
    }

    @Test
    fun parseBundledDemoAssets_succeeds() {
        val assetsDir = File("src/main/assets")
        if (assetsDir.exists()) {
            val mechBytes = File(assetsDir, "demo_mechanical_part.stl").readBytes()
            val mechMesh = StlParser.parse(mechBytes, "demo_mechanical_part.stl")
            assertEquals(StlFormat.BINARY, mechMesh.format)
            assertTrue(mechMesh.triangleCount > 500)
            assertEquals(60f, mechMesh.sizeX, 0.1f)

            val knotBytes = File(assetsDir, "demo_torus_knot.stl").readBytes()
            val knotMesh = StlParser.parse(knotBytes, "demo_torus_knot.stl")
            assertEquals(StlFormat.BINARY, knotMesh.format)
            assertEquals(6400, knotMesh.triangleCount)
        }
    }

    @Test(expected = StlParseException::class)
    fun parseInvalidData_throwsStlParseException() {
        StlParser.parse("not an stl file at all".toByteArray(), "bad.stl")
    }

    @Test
    fun cameraController_handlesTopBottomPresetsWithoutNaN() {
        val cam = CameraController()
        cam.frameModel(10f, -5f, 12f, radius = 30f)

        val viewMat = FloatArray(16)
        val projMat = FloatArray(16)

        for (preset in ViewPreset.entries) {
            cam.applyPreset(preset, recenter = true)
            // Avancer l'animation jusqu'à convergence
            repeat(60) {
                cam.stepAnimation(0.03f)
            }
            assertFalse(cam.stepAnimation(0.03f))
            cam.computeViewMatrix(viewMat)
            cam.computeProjectionMatrix(projMat, 1080, 2400)

            for (v in viewMat) assertTrue("NaN in viewMatrix for $preset", v.isFinite())
            for (v in projMat) assertTrue("NaN in projMatrix for $preset", v.isFinite())
        }

        // Vérifier le zoom borné
        val initialDist = cam.distance
        cam.zoomByScale(2.0f)
        assertTrue(cam.distance < initialDist)
        cam.zoomByScale(1000.0f)
        assertEquals(cam.minDistance, cam.distance, 1e-4f)
    }
}
