package com.zeus.filemanager

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

// Helper de permissões em tempo de execução (runtime), compatível com
// minSdk 32 (Android 12) e targetSdk 36 (Android 16).
//
// Fluxos:
//  - Mídia: READ_MEDIA_IMAGES/VIDEO/AUDIO (API 33+) ou READ_EXTERNAL_STORAGE (legado)
//  - Acesso completo a arquivos: MANAGE_EXTERNAL_STORAGE (tela de configuração)
//  - Notificações: POST_NOTIFICATIONS (API 33+)
//  - Bluetooth: BLUETOOTH_SCAN/CONNECT (API 31+)
class PermissionsHelper(private val activity: ComponentActivity) {

    // ---------- Mídia (imagens, vídeos, áudio) ----------
    private val mediaLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } && grants.isNotEmpty()
        mediaCallback?.invoke(granted)
        mediaCallback = null
    }
    private var mediaCallback: ((Boolean) -> Unit)? = null

    // ---------- Notificações ----------
    private val notificationLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationCallback?.invoke(granted)
        notificationCallback = null
    }
    private var notificationCallback: ((Boolean) -> Unit)? = null

    // ---------- Bluetooth ----------
    private val bluetoothLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } && grants.isNotEmpty()
        bluetoothCallback?.invoke(granted)
        bluetoothCallback = null
    }
    private var bluetoothCallback: ((Boolean) -> Unit)? = null

    // ---------- Verificações ----------

    fun hasMediaPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            has(Manifest.permission.READ_MEDIA_IMAGES) &&
            has(Manifest.permission.READ_MEDIA_VIDEO) &&
            has(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            has(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasNotificationsPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        has(Manifest.permission.POST_NOTIFICATIONS)

    fun hasBluetoothPermissions(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT))

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
        android.os.Environment.isExternalStorageManager()

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    // ---------- Solicitações em runtime ----------

    /** Solicita permissão de mídia. API 33+: READ_MEDIA_*; legado: READ_EXTERNAL_STORAGE. */
    fun requestMediaPermissions(onResult: (granted: Boolean) -> Unit) {
        if (hasMediaPermissions()) { onResult(true); return }
        mediaCallback = onResult
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        mediaLauncher.launch(perms)
    }

    /** Solicita permissão de notificações (API 33+). */
    fun requestNotifications(onResult: (granted: Boolean) -> Unit) {
        if (hasNotificationsPermission()) { onResult(true); return }
        notificationCallback = onResult
        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Solicita permissões de Bluetooth (API 31+). */
    fun requestBluetoothPermissions(onResult: (granted: Boolean) -> Unit) {
        if (hasBluetoothPermissions()) { onResult(true); return }
        bluetoothCallback = onResult
        bluetoothLauncher.launch(arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ))
    }

    /**
     * Acesso completo a arquivos (MANAGE_EXTERNAL_STORAGE) é uma permissão
     * "especial": não pode ser solicitada via dialog de runtime. Redireciona
     * para a tela de configuração do sistema.
     */
    fun requestAllFilesAccess() {
        if (hasAllFilesAccess()) return
        val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        intent.data = Uri.parse("package:${activity.packageName}")
        activity.startActivity(intent)
    }
}
