package com.zeus.filemanager

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile

// Serviço em primeiro plano para operações longas (ZIP recursivo, cópia/mover
// grandes, transferências). Mantém o processo ativo com WAKE_LOCK, mostra
// notificação de progresso e suporta cancelamento seguro.
//
// Actions (via Intent extras):
//   ACTION_ZIP_FOLDER  — compacta recursivamente um DocumentFile tree (extra TREE_URI)
//   ACTION_COPY        — copia um arquivo SAF para outro (extras SRC_URI, DEST_URI)
//   ACTION_CANCEL      — cancela a operação em andamento
class TransferService : Service() {

    companion object {
        const val ACTION_ZIP_FOLDER = "com.zeus.filemanager.action.ZIP_FOLDER"
        const val ACTION_COPY = "com.zeus.filemanager.action.COPY"
        const val ACTION_CANCEL = "com.zeus.filemanager.action.CANCEL"
        const val EXTRA_TREE_URI = "tree_uri"
        const val EXTRA_SRC_URI = "src_uri"
        const val EXTRA_DEST_URI = "dest_uri"
        const val EXTRA_NAME = "name"
        const val CHANNEL_ID = "zeus_transfer"
        const val NOTIFICATION_ID = 1001
    }

    private val binder = LocalBinder()
    inner class LocalBinder : Binder() { fun getService() = this@TransferService }

    private var wakeLock: PowerManager.WakeLock? = null
    private var cancelled = false
    private var worker: Thread? = null
    private var currentNotification: Notification? = null

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> cancelOperation()
            ACTION_ZIP_FOLDER -> startZipFolder(intent)
            ACTION_COPY -> startCopy(intent)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    // ---------- Notificação ----------
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Transferências Zeus",
                NotificationManager.IMPORTANCE_LOW
            )
            val pm = getSystemService(NotificationManager::class.java)
            pm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(progress: Int, text: String): Notification {
        val cancelIntent = Intent(this, TransferService::class.java).apply { action = ACTION_CANCEL }
        val cancelPending = PendingIntent.getService(
            this, 0, cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Zeus")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, false)
            .addAction(0, "Cancelar", cancelPending)
            .build()
    }

    private fun updateProgress(progress: Int, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val notification = buildNotification(progress, text)
        currentNotification = notification
        nm?.notify(NOTIFICATION_ID, notification)
    }

    // ---------- WAKE_LOCK ----------
    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zeus:Transfer").apply { acquire() }
    }
    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    // ---------- Operações ----------
    private fun startZipFolder(intent: Intent) {
        val treeUri = intent.getStringExtra(EXTRA_TREE_URI) ?: run { stopSelf(); return }
        val name = intent.getStringExtra(EXTRA_NAME) ?: "pasta"
        startForeground(NOTIFICATION_ID, buildNotification(0, "Compactando $name..."))
        acquireWakeLock()
        cancelled = false
        worker = Thread {
            try {
                val tree = DocumentFile.fromTreeUri(this, android.net.Uri.parse(treeUri))
                    ?: error("Não foi possível acessar a pasta")
                val downloadDir = getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                val outDir = downloadDir ?: cacheDir
                outDir.mkdirs()
                val outFile = java.io.File(outDir, "zeus-$name-${System.currentTimeMillis()}.zip")
                zipRecursive(tree, outFile, name) { done, total ->
                    if (!cancelled) updateProgress(done, "Compactando: $done/$total")
                }
                if (cancelled) {
                    outFile.delete()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    showCompletedNotification(outFile)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            } catch (e: Exception) {
                updateProgress(0, "Erro: ${e.message}")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } finally {
                releaseWakeLock()
            }
        }
        worker?.start()
    }

    private fun startCopy(intent: Intent) {
        val srcUri = intent.getStringExtra(EXTRA_SRC_URI) ?: run { stopSelf(); return }
        val destUri = intent.getStringExtra(EXTRA_DEST_URI) ?: run { stopSelf(); return }
        val name = intent.getStringExtra(EXTRA_NAME) ?: "arquivo"
        startForeground(NOTIFICATION_ID, buildNotification(0, "Copiando $name..."))
        acquireWakeLock()
        cancelled = false
        worker = Thread {
            try {
                val src = DocumentFile.fromSingleUri(this, android.net.Uri.parse(srcUri))
                    ?: error("Origem inválida")
                val dest = DocumentFile.fromSingleUri(this, android.net.Uri.parse(destUri))
                    ?: error("Destino inválido")
                contentResolver.openInputStream(src.uri)?.use { input ->
                    contentResolver.openOutputStream(dest.uri)?.use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        val size = src.length()
                        while (true) {
                            if (cancelled) break
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            total += read
                            if (size > 0) updateProgress((total * 100 / size).toInt(), "Copiando: $name")
                        }
                    }
                }
                updateProgress(100, "Cópia concluída: $name")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } catch (e: Exception) {
                updateProgress(0, "Erro: ${e.message}")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } finally {
                releaseWakeLock()
            }
        }
        worker?.start()
    }

    // Notificação de conclusão (não persistente) com o caminho do arquivo.
    private fun showCompletedNotification(file: java.io.File) {
        val nm = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Zeus")
            .setContentText("Concluído: ${file.name}")
            .setSmallIcon(R.drawable.ic_launcher)
            .setAutoCancel(true)
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("Arquivo salvo em: ${file.absolutePath}"))
            .build()
        nm?.notify(NOTIFICATION_ID + 1, notification)
    }

    private fun cancelOperation() {
        cancelled = true
        worker?.interrupt()
        updateProgress(0, "Cancelando...")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ZIP recursivo de um DocumentFile tree para um File de saída.
    private fun zipRecursive(dir: DocumentFile, outFile: java.io.File, rootName: String,
                             onProgress: (Int, Int) -> Unit) {
        val files = mutableListOf<DocumentFile>()
        collectFiles(dir, files)
        val total = files.size
        java.util.zip.ZipOutputStream(outFile.outputStream()).use { zos ->
            files.forEachIndexed { idx, f ->
                if (cancelled) return
                val entryName = rootName + "/" + f.name
                zos.putNextEntry(java.util.zip.ZipEntry(entryName))
                contentResolver.openInputStream(f.uri)?.use { it.copyTo(zos) }
                zos.closeEntry()
                onProgress(idx + 1, total)
            }
        }
    }

    private fun collectFiles(dir: DocumentFile, out: MutableList<DocumentFile>) {
        dir.listFiles().forEach { f ->
            if (f.isDirectory) collectFiles(f, out) else out.add(f)
        }
    }

    override fun onDestroy() {
        cancelled = true
        worker?.interrupt()
        releaseWakeLock()
        super.onDestroy()
    }
}
