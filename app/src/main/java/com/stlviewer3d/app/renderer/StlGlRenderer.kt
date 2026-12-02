package com.stlviewer3d.app.renderer

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.RenderMode
import com.stlviewer3d.app.model.StlMesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

class StlGlRenderer(
    val camera: CameraController,
    private val onRequestRender: () -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    var renderMode: RenderMode = RenderMode.SHADED

    @Volatile
    var colorPreset: ModelColorPreset = ModelColorPreset.STUDIO_CYAN

    @Volatile
    var showGridAndAxes: Boolean = true

    private val meshLock = Any()
    private var currentMesh: StlMesh? = null
    private var meshNeedsUpload: Boolean = false

    private var viewportWidth: Int = 1
    private var viewportHeight: Int = 1

    private var meshProgram: Int = 0
    private var lineProgram: Int = 0

    private var meshVboId: Int = 0
    private var uploadedVertexCount: Int = 0

    private var gridVboId: Int = 0
    private var gridVertexCount: Int = 0

    // Mesh shader locations
    private var uMvpLoc = -1
    private var uViewLoc = -1
    private var uNormalMatLoc = -1
    private var uBaseColorLoc = -1
    private var uRenderModeLoc = -1
    private var aPosLoc = -1
    private var aNormalLoc = -1
    private var aBaryLoc = -1

    // Line shader locations
    private var uLineMvpLoc = -1
    private var aLinePosLoc = -1
    private var aLineColorLoc = -1

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val normalMatrix3 = FloatArray(9)

    private var lastFrameNano: Long = 0L

    fun setMesh(mesh: StlMesh, resetCamera: Boolean = true) {
        synchronized(meshLock) {
            currentMesh = mesh
            meshNeedsUpload = true
        }
        if (resetCamera) {
            camera.frameModel(
                cx = mesh.centerX,
                cy = mesh.centerY,
                cz = mesh.centerZ,
                radius = mesh.boundingRadius,
                resetOrientation = true
            )
        }
        onRequestRender()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Thème sombre Studio (#090D16) pour faire ressortir les reliefs 3D
        GLES20.glClearColor(0.035f, 0.051f, 0.086f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        meshVboId = 0
        gridVboId = 0
        uploadedVertexCount = 0
        gridVertexCount = 0

        meshProgram = buildProgram(MESH_VERTEX_SHADER, MESH_FRAGMENT_SHADER)
        uMvpLoc = GLES20.glGetUniformLocation(meshProgram, "uMVP")
        uViewLoc = GLES20.glGetUniformLocation(meshProgram, "uView")
        uNormalMatLoc = GLES20.glGetUniformLocation(meshProgram, "uNormalMat")
        uBaseColorLoc = GLES20.glGetUniformLocation(meshProgram, "uBaseColor")
        uRenderModeLoc = GLES20.glGetUniformLocation(meshProgram, "uRenderMode")

        aPosLoc = GLES20.glGetAttribLocation(meshProgram, "aPosition")
        aNormalLoc = GLES20.glGetAttribLocation(meshProgram, "aNormal")
        aBaryLoc = GLES20.glGetAttribLocation(meshProgram, "aBary")

        lineProgram = buildProgram(LINE_VERTEX_SHADER, LINE_FRAGMENT_SHADER)
        uLineMvpLoc = GLES20.glGetUniformLocation(lineProgram, "uMVP")
        aLinePosLoc = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        aLineColorLoc = GLES20.glGetAttribLocation(lineProgram, "aColor")

        synchronized(meshLock) {
            if (currentMesh != null) {
                meshNeedsUpload = true
            }
        }
        lastFrameNano = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dtSec = if (lastFrameNano == 0L) 0.016f else ((now - lastFrameNano) * 1e-9f)
        lastFrameNano = now

        val animating = camera.stepAnimation(dtSec)

        var meshToUpload: StlMesh? = null
        synchronized(meshLock) {
            if (meshNeedsUpload) {
                meshToUpload = currentMesh
                meshNeedsUpload = false
            }
        }
        if (meshToUpload != null) {
            uploadMeshToGpu(meshToUpload!!)
            uploadGridToGpu(meshToUpload!!)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        camera.computeViewMatrix(viewMatrix)
        camera.computeProjectionMatrix(projMatrix, viewportWidth, viewportHeight)
        MatrixMath.multiplyMM(mvpMatrix, projMatrix, viewMatrix)
        MatrixMath.extractUpper3x3(viewMatrix, normalMatrix3)

        if (showGridAndAxes && gridVboId != 0 && gridVertexCount > 0) {
            drawGridAndAxes()
        }

        if (meshVboId != 0 && uploadedVertexCount > 0) {
            drawMesh()
        }

        if (animating) {
            onRequestRender()
        }
    }

    private fun drawGridAndAxes() {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(lineProgram)
        GLES20.glUniformMatrix4fv(uLineMvpLoc, 1, false, mvpMatrix, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVboId)
        val stride = 7 * 4 // [x, y, z, r, g, b, a]

        GLES20.glEnableVertexAttribArray(aLinePosLoc)
        GLES20.glVertexAttribPointer(aLinePosLoc, 3, GLES20.GL_FLOAT, false, stride, 0)

        GLES20.glEnableVertexAttribArray(aLineColorLoc)
        GLES20.glVertexAttribPointer(aLineColorLoc, 4, GLES20.GL_FLOAT, false, stride, 3 * 4)

        GLES20.glLineWidth(1.5f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridVertexCount)

        GLES20.glDisableVertexAttribArray(aLinePosLoc)
        GLES20.glDisableVertexAttribArray(aLineColorLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawMesh() {
        GLES20.glUseProgram(meshProgram)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uViewLoc, 1, false, viewMatrix, 0)
        GLES20.glUniformMatrix3fv(uNormalMatLoc, 1, false, normalMatrix3, 0)

        val preset = colorPreset
        GLES20.glUniform3f(uBaseColorLoc, preset.r, preset.g, preset.b)

        val modeInt = when (renderMode) {
            RenderMode.SHADED -> 0
            RenderMode.SHADED_EDGES -> 1
            RenderMode.WIREFRAME -> 2
        }
        GLES20.glUniform1i(uRenderModeLoc, modeInt)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, meshVboId)
        val stride = StlMesh.STRIDE_BYTES

        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, stride, 0)

        GLES20.glEnableVertexAttribArray(aNormalLoc)
        GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, stride, 3 * 4)

        GLES20.glEnableVertexAttribArray(aBaryLoc)
        GLES20.glVertexAttribPointer(aBaryLoc, 2, GLES20.GL_FLOAT, false, stride, 6 * 4)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, uploadedVertexCount)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aNormalLoc)
        GLES20.glDisableVertexAttribArray(aBaryLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun uploadMeshToGpu(mesh: StlMesh) {
        if (meshVboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(meshVboId), 0)
            meshVboId = 0
        }

        val vboOut = IntArray(1)
        GLES20.glGenBuffers(1, vboOut, 0)
        meshVboId = vboOut[0]

        val data = mesh.interleavedVertices
        val floatBuffer = createFloatBuffer(data)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, meshVboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            data.size * 4,
            floatBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        uploadedVertexCount = mesh.vertexCount
    }

    private fun uploadGridToGpu(mesh: StlMesh) {
        if (gridVboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(gridVboId), 0)
            gridVboId = 0
        }

        val maxFootprint = maxOf(mesh.sizeX, mesh.sizeY, mesh.boundingRadius * 1.4f).coerceAtLeast(1f)
        val rawStep = maxFootprint / 8f
        val mag = 10.0.pow(floor(log10(rawStep.toDouble()))).toFloat().coerceAtLeast(0.01f)
        val norm = rawStep / mag
        val step = when {
            norm < 2f -> 1f * mag
            norm < 5f -> 2f * mag
            else -> 5f * mag
        }

        val halfCount = ceil((maxFootprint * 0.85f) / step).toInt().coerceIn(4, 14)
        val halfSpan = halfCount * step
        val cx = mesh.centerX
        val cy = mesh.centerY
        val baseZ = mesh.minZ - mesh.boundingRadius * 0.004f

        val lines = ArrayList<Float>((halfCount * 4 + 10) * 14)
        fun addLine(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            r: Float, g: Float, b: Float, a: Float
        ) {
            lines.add(x0); lines.add(y0); lines.add(z0)
            lines.add(r); lines.add(g); lines.add(b); lines.add(a)
            lines.add(x1); lines.add(y1); lines.add(z1)
            lines.add(r); lines.add(g); lines.add(b); lines.add(a)
        }

        for (i in -halfCount..halfCount) {
            val offset = i * step
            val isMajor = (i % 5 == 0)
            val alpha = if (isMajor) 0.34f else 0.16f
            val col = if (isMajor) 0.34f else 0.24f

            // Lignes parallèles à X (sauf l'axe central X qui sera coloré)
            if (i != 0) {
                addLine(cx - halfSpan, cy + offset, baseZ, cx + halfSpan, cy + offset, baseZ, col, col * 1.15f, col * 1.35f, alpha)
                addLine(cx + offset, cy - halfSpan, baseZ, cx + offset, cy + halfSpan, baseZ, col, col * 1.15f, col * 1.35f, alpha)
            } else {
                // Partie négative des axes en gris clair discret
                addLine(cx - halfSpan, cy, baseZ, cx, cy, baseZ, 0.35f, 0.42f, 0.52f, 0.35f)
                addLine(cx, cy - halfSpan, baseZ, cx, cy, baseZ, 0.35f, 0.42f, 0.52f, 0.35f)
            }
        }

        // Axes colorés X (Rouge), Y (Vert), Z (Bleu) depuis le centre du plateau
        val axisLenZ = maxOf(mesh.sizeZ * 1.15f, halfSpan * 0.65f)
        addLine(cx, cy, baseZ, cx + halfSpan, cy, baseZ, 0.96f, 0.38f, 0.38f, 0.85f) // +X
        addLine(cx, cy, baseZ, cx, cy + halfSpan, baseZ, 0.28f, 0.86f, 0.52f, 0.85f) // +Y
        addLine(cx, cy, baseZ, cx, cy, baseZ + axisLenZ, 0.30f, 0.72f, 0.98f, 0.85f) // +Z

        val array = FloatArray(lines.size)
        for (i in lines.indices) array[i] = lines[i]

        val vboOut = IntArray(1)
        GLES20.glGenBuffers(1, vboOut, 0)
        gridVboId = vboOut[0]
        gridVertexCount = array.size / 7

        val floatBuffer = createFloatBuffer(array)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            array.size * 4,
            floatBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data)
        fb.position(0)
        return fb
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val MESH_VERTEX_SHADER = """
            uniform mat4 uMVP;
            uniform mat4 uView;
            uniform mat3 uNormalMat;

            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aBary;

            varying vec3 vEyePos;
            varying vec3 vEyeNormal;
            varying vec3 vBary;

            void main() {
                vec4 eyePos4 = uView * vec4(aPosition, 1.0);
                vEyePos = eyePos4.xyz;
                vEyeNormal = uNormalMat * aNormal;
                vBary = vec3(aBary.x, aBary.y, 1.0 - aBary.x - aBary.y);
                gl_Position = uMVP * vec4(aPosition, 1.0);
            }
        """

        private const val MESH_FRAGMENT_SHADER = """
            #extension GL_OES_standard_derivatives : enable
            precision mediump float;

            uniform vec3 uBaseColor;
            uniform int uRenderMode;

            varying vec3 vEyePos;
            varying vec3 vEyeNormal;
            varying vec3 vBary;

            void main() {
                vec3 V = normalize(-vEyePos);
                vec3 N = normalize(vEyeNormal);
                if (dot(N, V) < 0.0) {
                    N = -N;
                }

                // Éclairage Studio 3 points en espace caméra
                vec3 keyDir = normalize(vec3(0.52, 0.65, 0.75));
                vec3 fillDir = normalize(vec3(-0.68, 0.22, 0.48));
                vec3 rimDir = normalize(vec3(0.0, -0.60, -0.55));

                float keyDiff = max(dot(N, keyDir), 0.0);
                float fillDiff = max(dot(N, fillDir), 0.0);
                float rimDiff = max(dot(N, rimDir), 0.0);

                // Spéculaire Blinn-Phong subtil pour révéler les arêtes et courbures
                vec3 H = normalize(keyDir + V);
                float spec = pow(max(dot(N, H), 0.0), 34.0) * 0.28;

                // Ambiance hémisphérique légère haut/bas
                float hemi = 0.5 * N.y + 0.5;
                vec3 ambient = uBaseColor * mix(0.16, 0.28, hemi);

                vec3 litColor = ambient
                    + uBaseColor * (keyDiff * 0.68 + fillDiff * 0.26 * vec3(0.88, 0.94, 1.0) + rimDiff * 0.14)
                    + vec3(spec);

                if (uRenderMode == 0) {
                    gl_FragColor = vec4(clamp(litColor, 0.0, 1.0), 1.0);
                    return;
                }

                #ifdef GL_OES_standard_derivatives
                vec3 fw = fwidth(vBary);
                vec3 smoothBary = smoothstep(vec3(0.0), fw * 1.35, vBary);
                float edgeFactor = 1.0 - min(min(smoothBary.x, smoothBary.y), smoothBary.z);
                #else
                float minB = min(min(vBary.x, vBary.y), vBary.z);
                float edgeFactor = 1.0 - smoothstep(0.015, 0.045, minB);
                #endif

                if (uRenderMode == 1) {
                    vec3 edgeColor = uBaseColor * 0.18 + vec3(0.04, 0.06, 0.10);
                    vec3 combined = mix(litColor, edgeColor, edgeFactor * 0.78);
                    gl_FragColor = vec4(clamp(combined, 0.0, 1.0), 1.0);
                } else {
                    if (edgeFactor < 0.14) {
                        discard;
                    }
                    vec3 wireCol = mix(uBaseColor * 0.75, vec3(0.82, 0.94, 1.0), 0.35);
                    gl_FragColor = vec4(wireCol, 1.0);
                }
            }
        """

        private const val LINE_VERTEX_SHADER = """
            uniform mat4 uMVP;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying vec4 vColor;

            void main() {
                vColor = aColor;
                gl_Position = uMVP * vec4(aPosition, 1.0);
            }
        """

        private const val LINE_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec4 vColor;

            void main() {
                gl_FragColor = vColor;
            }
        """
    }
}
