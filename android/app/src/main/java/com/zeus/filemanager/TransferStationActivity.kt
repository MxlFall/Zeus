package com.zeus.filemanager

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// Interface do File Transfer Station: inicia/para o servidor HTTP local e
// mostra o endereço para acessar pelo browser na rede local.
class TransferStationActivity : AppCompatActivity() {

    private lateinit var server: FileTransferServer
    private lateinit var statusTv: TextView
    private lateinit var pathEt: EditText
    private var currentRoot: File = File(android.os.Environment.getExternalStorageDirectory(), "ZeusShare")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = FileTransferServer(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply { text = "📡 File Transfer Station"; textSize = 20f; setPadding(0,0,0,12) }
        pathEt = EditText(this).apply {
            setText(currentRoot.absolutePath)
            hint = "Diretório a compartilhar"
        }
        val toggleBtn = Button(this).apply { text = "▶ Iniciar servidor" }
        statusTv = TextView(this).apply { setPadding(0, 12, 0, 0); textSize = 14f }

        root.addView(title); root.addView(pathEt); root.addView(toggleBtn); root.addView(statusTv)
        setContentView(root)

        toggleBtn.setOnClickListener {
            if (server.isRunning) {
                server.stop()
                toggleBtn.text = "▶ Iniciar servidor"
                statusTv.text = "Servidor parado."
            } else {
                currentRoot = File(pathEt.text.toString())
                server.start(currentRoot)
                if (server.isRunning) {
                    toggleBtn.text = "⏹ Parar servidor"
                    statusTv.text = "Servidor ativo em http://<IP-do-dispositivo>:${server.port}/\n" +
                        "Diretório: ${currentRoot.absolutePath}"
                } else {
                    statusTv.text = "Erro: ${server.errorMessage}"
                }
            }
        }
    }

    override fun onDestroy() {
        server.stop()
        super.onDestroy()
    }
}
