package com.zeus.filemanager

import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.SceneView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class Model3DViewerActivity : AppCompatActivity() {

    private var glSurfaceView: GLSurfaceView? = null
    private var sceneView: SceneView? = null
    private var renderer: MeshRenderer? = null

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var pinchStartDist = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val path = intent.getStringExtra("path") ?: run {
            finish()
            return
        }
        val file = File(path)
        val ext = file.extension.lowercase()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val infoText = TextView(this).apply {
            text = "Carregando modelo 3D..."
            textSize = 12f
            setPadding(16, 8, 16, 8)
        }
        container.addView(infoText)

        setContentView(container)
        title = file.name

        when (ext) {
            "glb", "gltf" -> setupSceneView(file, container, infoText)
            "obj", "stl", "ply" -> setupMeshView(file, container, infoText)
            "fbx" -> infoText.text = "FBX nao suportado ainda. Use OBJ, STL, PLY ou GLB."
            else -> infoText.text = "Formato nao suportado: .$ext"
        }
    }

    private fun setupSceneView(file: File, container: LinearLayout, infoText: TextView) {
        try {
            val sceneView = SceneView(this)
            sceneView.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            )
            container.addView(sceneView)
            this.sceneView = sceneView

            // SceneView carrega GLB automaticamente via source
            val uri = android.net.Uri.fromFile(file)
            sceneView.source = android.widget.SceneView.Source.Model(uri)
            infoText.text = "GLB: ${file.name} (${file.length() / 1024} KB)"
        } catch (e: Exception) {
            infoText.text = "Erro ao carregar GLB: ${e.message}"
        }
    }

    private fun setupMeshView(file: File, container: LinearLayout, infoText: TextView) {
        val mesh = Model3DParser.parse(file)
        if (mesh == null) {
            infoText.text = "Erro ao parsear modelo."
            return
        }

        infoText.text = "Vertices: ${mesh.vertexCount}, Faces: ${mesh.faceCount}"

        val glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            )
        }
        container.addView(glView)
        glSurfaceView = glView

        renderer = MeshRenderer(this, mesh)
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        glView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                    lastTouchY = event.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount == 1) {
                        val dx = event.x - lastTouchX
                        val dy = event.y - lastTouchY
                        renderer?.setRotation(dx, dy)
                        lastTouchX = event.x
                        lastTouchY = event.y
                    } else if (event.pointerCount == 2) {
                        val dx = event.getX(0) - event.getX(1)
                        val dy = event.getY(0) - event.getY(1)
                        val dist = kotlin.math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                        if (pinchStartDist > 0) {
                            renderer?.setZoom(dist / pinchStartDist)
                        }
                        pinchStartDist = dist
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount == 2) {
                        val dx = event.getX(0) - event.getX(1)
                        val dy = event.getY(0) - event.getY(1)
                        pinchStartDist = kotlin.math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    pinchStartDist = 0f
                    true
                }
                else -> false
            }
        }
    }

    override fun onPause() {
        super.onPause()
        glSurfaceView?.onPause()
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView?.onResume()
    }
}
