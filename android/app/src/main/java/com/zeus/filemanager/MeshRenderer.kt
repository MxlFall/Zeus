package com.zeus.filemanager

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Renderer OpenGL ES 2.0 para malhas 3D simples.
 * Suporta rotacao por touch e zoom por pinch.
 */
class MeshRenderer(private val context: Context, private val mesh: Model3DParser.Mesh) : GLSurfaceView.Renderer {

    private var width = 1
    private var height = 1

    private var rotationX = 0f
    private var rotationY = 0f
    private var zoom = 1f

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var vertexBuffer: FloatBuffer? = null
    private var indexBuffer: java.nio.ShortBuffer? = null
    private var normalBuffer: FloatBuffer? = null

    private var program = 0
    private var positionHandle = 0
    private var normalHandle = 0
    private var mvpHandle = 0

    private val vertexShaderCode = """
        uniform mat4 uMVPMatrix;
        attribute vec4 aPosition;
        attribute vec3 aNormal;
        varying vec3 vNormal;
        void main() {
            gl_Position = uMVPMatrix * aPosition;
            vNormal = aNormal;
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        precision mediump float;
        varying vec3 vNormal;
        void main() {
            vec3 lightDir = normalize(vec3(0.5, 0.5, 1.0));
            float diffuse = max(dot(normalize(vNormal), lightDir), 0.2);
            gl_FragColor = vec4(vec3(0.4, 0.6, 0.9) * diffuse, 1.0);
        }
    """.trimIndent()

    init {
        // Converte mesh para buffers
        vertexBuffer = ByteBuffer.allocateDirect(mesh.vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(mesh.vertices); position(0) }

        normalBuffer = mesh.normals?.let {
            ByteBuffer.allocateDirect(it.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(it); position(0) }
        }

        // Converte faces para short indices (max 65K vertices)
        val maxIndex = mesh.faces.maxOrNull() ?: 0
        indexBuffer = if (maxIndex < 65536) {
            ByteBuffer.allocateDirect(mesh.faces.size * 2)
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
                .apply {
                    mesh.faces.forEach { putShort(it.toShort()) }
                    position(0)
                }
        } else {
            null
        }
    }

    fun setRotation(dx: Float, dy: Float) {
        rotationY += dx * 0.5f
        rotationX += dy * 0.5f
    }

    fun setZoom(factor: Float) {
        zoom = (zoom * factor).coerceIn(0.1f, 10f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.1f, 0.1f, 0.15f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vertexShader)
            GLES20.glAttachShader(it, fragmentShader)
            GLES20.glLinkProgram(it)
        }

        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        normalHandle = GLES20.glGetAttribLocation(program, "aNormal")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
        GLES20.glViewport(0, 0, w, h)
        val ratio = w.toFloat() / h
        Matrix.frustumM(projectionMatrix, 0, -ratio, ratio, -1f, 1f, 3f, 7f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Model matrix: rotacao + zoom + translacao
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, -4f / zoom)
        Matrix.rotateM(modelMatrix, 0, rotationX, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rotationY, 0f, 1f, 0f)

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, mvpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)

        // Vertices
        vertexBuffer?.let { buf ->
            GLES20.glEnableVertexAttribArray(positionHandle)
            GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 12, buf)
        }

        // Normais (se disponivel)
        if (normalBuffer != null && normalHandle >= 0) {
            GLES20.glEnableVertexAttribArray(normalHandle)
            GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, 12, normalBuffer)
        } else {
            GLES20.glDisableVertexAttribArray(normalHandle)
        }

        // Desenha
        indexBuffer?.let { buf ->
            GLES20.glDrawElements(
                GLES20.GL_TRIANGLES,
                mesh.faces.size,
                GLES20.GL_UNSIGNED_SHORT,
                buf
            )
        }
    }

    private fun loadShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }
}
