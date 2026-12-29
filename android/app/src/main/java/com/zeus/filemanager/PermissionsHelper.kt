package com.zeus.filemanager

import android.Manifest
import android.content.ActivityNotFoundException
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
// DOIS FLUXOS DE ACESSO A ARQUIVOS (separados de propósito):
//
//  1) SAF / DocumentFile (RECENDADO para navegação e ações de arquivo)
//     - Usa intents do sistema (ACTION_OPEN_DOCUMENT_TREE etc.).
//     - NÃO requer MANAGE_EXTERNAL_STORAGE nem READ_EXTERNAL_STORAGE.
//     - O acesso é granted pelo usuário via seletor do sistema.
//     - Usado pelo MainActivity para navegar pastas e copiar/mover/renomear/excluir.
//
//  2) MANAGE_EXTERNAL_STORAGE (acesso direto a java.io.File / Environment)
//     - Permissão "especial": não é dialog de runtime; requer configuração
//       do usuário na tela de "Permitir acesso a todos os arquivos".
//     - Necessário APENAS para operações que usan caminhos diretos do sistema
//       de arquivos (fora do SAF). Evite depender dela para o fluxo principal.
//
// Outros fluxos:
//  - Mídia: READ_MEDIA_IMAGES/VIDEO/AUDIO (API 33+) ou READ_EXTERNAL_STORAGE (legado)
//  - Notificações: POST_NOTIFICATIONS (API 33+)
//  - Bluetooth: BLUETOOTH_SCAN/CONNECT (API 31+)
class PermissionsHelper(private val activity: ComponentActivity) {

    // ---------- Mídia ----------
    private val mediaLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } && grants.isNotEmpty()
        mediaCallback?.invoke(granted); mediaCallback = null
    }
    private var mediaCallback: ((Boolean) -> Unit)? = null

    // ---------- Notificações ----------
    private val notificationLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationCallback?.invoke(granted); notificationCallback = null
    }
    private var notificationCallback: ((Boolean) -> Unit)? = null

    // ---------- Bluetooth ----------
    private val bluetoothLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it } && grants.isNotEmpty()
        bluetoothCallback?.invoke(granted); bluetoothCallback = null
    }
    private var bluetoothCallback: ((Boolean) -> Unit)? = null

    // ================= FLUXO 1: SAF / DocumentFile =================
    // SAF não exige permissão de storage em runtime: o acesso é concedido
    // pelo seletor do sistema via Intent. Este método documenta/garante isso.
    fun safAvailable(): Boolean = true

    // ================= FLUXO 2: MANAGE_EXTERNAL_STORAGE =================
    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
        android.os.Environment.isExternalStorageManager()

    /** Redireciona para a tela de configuração de acesso completo a arquivos.
     *  Não bloqueia o app: em caso de falha, apenas retorna false. */
    fun requestAllFilesAccess(): Boolean {
        if (hasAllFilesAccess()) return true
        return try {
            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:${activity.packageName}")
            activity.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    // ================= Mídia =================
    fun hasMediaPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            has(Manifest.permission.READ_MEDIA_IMAGES) &&
            has(Manifest.permission.READ_MEDIA_VIDEO) &&
            has(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            has(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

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

    // ================= Notificações =================
    fun hasNotificationsPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        has(Manifest.permission.POST_NOTIFICATIONS)

    fun requestNotifications(onResult: (granted: Boolean) -> Unit) {
        if (hasNotificationsPermission()) { onResult(true); return }
        notificationCallback = onResult
        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ================= Bluetooth =================
    fun hasBluetoothPermissions(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT))

    fun requestBluetoothPermissions(onResult: (granted: Boolean) -> Unit) {
        if (hasBluetoothPermissions()) { onResult(true); return }
        bluetoothCallback = onResult
        bluetoothLauncher.launch(arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ))
    }

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED
}
