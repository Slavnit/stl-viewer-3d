package com.stlviewer3d.app

import com.stlviewer3d.app.model.SectionAxis
import com.stlviewer3d.app.model.SectionPlaneState
import com.stlviewer3d.app.model.StlFormat
import com.stlviewer3d.app.parser.StlParseException
import com.stlviewer3d.app.parser.StlParser
import com.stlviewer3d.app.renderer.CameraController
import com.stlviewer3d.app.renderer.MatrixMath
import com.stlviewer3d.app.renderer.Raycaster3D
import com.stlviewer3d.app.renderer.ViewPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StlParserAndCameraTest {

    private fun createClosedAsciiBoxStl(): ByteArray = """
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

    @Test
    fun parseAsciiBox_computesExactDimensionsVolumeAndWatertightDiagnostics() {
        val mesh = StlParser.parse(createClosedAsciiBoxStl(), "box.stl")
        assertEquals(StlFormat.ASCII, mesh.format)
        assertEquals(12, mesh.triangleCount)
        assertEquals(10f, mesh.sizeX, 1e-4f)
        assertEquals(20f, mesh.sizeY, 1e-4f)
        assertEquals(30f, mesh.sizeZ, 1e-4f)
        assertEquals(6000.0, mesh.volumeMm3, 1e-2)
        assertEquals(2200.0, mesh.surfaceAreaMm2, 1e-2)

        assertNotNull(mesh.diagnostics)
        assertTrue(mesh.diagnostics!!.isWatertight)
        assertEquals(0, mesh.diagnostics!!.openEdges)
    }

    @Test
    fun parseBinaryWithSolidHeader_detectsBinaryAndOpenEdges() {
        val bb = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN)
        val header = "solid binary_exported_from_cad".toByteArray(Charsets.US_ASCII)
        bb.put(header)
        bb.position(80)
        bb.putInt(1)

        bb.putFloat(0f); bb.putFloat(0f); bb.putFloat(1f)
        bb.putFloat(0f); bb.putFloat(0f); bb.putFloat(0f)
        bb.putFloat(15f); bb.putFloat(0f); bb.putFloat(0f)
        bb.putFloat(0f); bb.putFloat(25f); bb.putFloat(0f)
        bb.putShort(0)

        val mesh = StlParser.parse(bb.array(), "solid_header_binary.stl")
        assertEquals(StlFormat.BINARY, mesh.format)
        assertEquals(1, mesh.triangleCount)
        assertFalse(mesh.diagnostics!!.isWatertight)
        assertEquals(3, mesh.diagnostics!!.openEdges)
    }

    @Test
    fun parseObjQuadAndTriangles_succeeds() {
        val objText = """
            # Cube partiel avec face quad
            v 0 0 0
            v 12 0 0
            v 12 8 0
            v 0 8 0
            v 0 0 5
            f 1 2 3 4
            f 1 2 5
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val mesh = StlParser.parse(objText, "sample.obj")
        assertEquals(StlFormat.OBJ, mesh.format)
        assertEquals(3, mesh.triangleCount) // 2 issus du quad + 1 triangle
        assertEquals(12f, mesh.sizeX, 1e-4f)
        assertEquals(8f, mesh.sizeY, 1e-4f)
        assertEquals(5f, mesh.sizeZ, 1e-4f)
    }

    @Test
    fun parse3mfArchive_succeeds() {
        val modelXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <model unit="millimeter">
              <resources>
                <object id="1" type="model">
                  <mesh>
                    <vertices>
                      <vertex x="0" y="0" z="0" />
                      <vertex x="20" y="0" z="0" />
                      <vertex x="0" y="30" z="0" />
                      <vertex x="0" y="0" z="40" />
                    </vertices>
                    <triangles>
                      <triangle v1="0" v2="2" v3="1" />
                      <triangle v1="0" v2="1" v3="3" />
                      <triangle v1="1" v2="2" v3="3" />
                      <triangle v1="2" v2="0" v3="3" />
                    </triangles>
                  </mesh>
                </object>
              </resources>
            </model>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("3D/3dmodel.model"))
            zos.write(modelXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val mesh = StlParser.parse(baos.toByteArray(), "tetra.3mf")
        assertEquals(StlFormat.THREE_MF, mesh.format)
        assertEquals(4, mesh.triangleCount)
        assertTrue(mesh.diagnostics!!.isWatertight)
        assertEquals(4000.0, mesh.volumeMm3, 1.0) // (20 * 30 * 40) / 6 = 4000
    }

    @Test
    fun parseZipWithMultipleStls_listsSiblingsAndSwitchesEntries() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("pack/part_a.stl"))
            zos.write(createClosedAsciiBoxStl())
            zos.closeEntry()

            val secondStl = """
                solid tri2
                  facet normal 0 0 1
                    outer loop
                      vertex 0 0 0
                      vertex 42 0 0
                      vertex 0 10 0
                    endloop
                  endfacet
                endsolid tri2
            """.trimIndent().toByteArray()
            zos.putNextEntry(ZipEntry("pack/part_b.stl"))
            zos.write(secondStl)
            zos.closeEntry()
        }

        val zipBytes = baos.toByteArray()
        val first = StlParser.parse(zipBytes, "bundle.zip")
        assertEquals("part_a.stl", first.name)
        assertEquals(2, first.zipSiblingEntries.size)

        val second = StlParser.parse(zipBytes, "bundle.zip", preferredZipEntry = "pack/part_b.stl")
        assertEquals("part_b.stl", second.name)
        assertEquals(42f, second.sizeX, 1e-4f)
    }

    @Test
    fun raycaster3D_picksTopAndSectionedInteriorSurface() {
        val mesh = StlParser.parse(createClosedAsciiBoxStl(), "box.stl")
        val cam = CameraController()
        cam.frameModel(mesh.centerX, mesh.centerY, mesh.centerZ, mesh.boundingRadius)
        cam.applyPreset(ViewPreset.TOP, recenter = true)
        repeat(80) { cam.stepAnimation(0.03f) }
        cam.isOrthographic = true

        val view = FloatArray(16)
        val proj = FloatArray(16)
        val mvp = FloatArray(16)
        cam.computeViewMatrix(view)
        cam.computeProjectionMatrix(proj, 1000, 1000)
        MatrixMath.multiplyMM(mvp, proj, view)

        // Sans coupe : un clic au centre (500, 500) touche le sommet Z = 30 mm
        val topHit = Raycaster3D.pickSurfacePoint(
            500f, 500f, 1000, 1000, mvp, mesh, SectionPlaneState()
        )
        assertNotNull(topHit)
        assertEquals(30f, topHit!!.z, 1e-2f)

        // Avec coupe Z à 50% (éliminant Z > 15 mm) : le rayon traverse le toit coupé et touche le fond Z = 0 mm !
        val interiorHit = Raycaster3D.pickSurfacePoint(
            500f, 500f, 1000, 1000, mvp, mesh,
            SectionPlaneState(axis = SectionAxis.Z, fraction = 0.5f, inverted = false)
        )
        assertNotNull(interiorHit)
        assertEquals(0f, interiorHit!!.z, 1e-2f)
    }

    @Test
    fun parseBundledDemoAssets_succeeds() {
        val assetsDir = File("src/main/assets")
        if (assetsDir.exists()) {
            val mechBytes = File(assetsDir, "demo_mechanical_part.stl").readBytes()
            val mechMesh = StlParser.parse(mechBytes, "demo_mechanical_part.stl")
            assertEquals(StlFormat.BINARY, mechMesh.format)
            assertTrue(mechMesh.triangleCount > 500)

            val knotBytes = File(assetsDir, "demo_torus_knot.stl").readBytes()
            val knotMesh = StlParser.parse(knotBytes, "demo_torus_knot.stl")
            assertEquals(6400, knotMesh.triangleCount)
        }
    }

    @Test(expected = StlParseException::class)
    fun parseInvalidData_throwsStlParseException() {
        StlParser.parse("not an stl file at all".toByteArray(), "bad.stl")
    }
}
