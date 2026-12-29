package com.zeus.filemanager

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executor

class VaultActivity : AppCompatActivity() {

    private lateinit var vault: Vault
    private lateinit var listView: ListView
    private lateinit var executor: Executor
    private val reqPickFile = 2001

    // Pendentes de operação com biometria
    private var pendingAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = Vault(this)
        executor = ContextCompat.getMainExecutor(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply { text = "🔒 Cofre (Vault)"; textSize = 20f; setPadding(0, 0, 0, 16) }
        val addBtn = Button(this).apply { text = "＋ Adicionar arquivo" }
        val pinBtn = Button(this).apply { text = "⌨ Usar PIN (fallback)" }
        listView = ListView(this)
        root.addView(title); root.addView(addBtn); root.addView(pinBtn)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        addBtn.setOnClickListener { pickFile() }
        pinBtn.setOnClickListener { promptPin() }
        listView.setOnItemClickListener { _, _, pos, _ -> openEntry(pos) }
        refreshList()
    }

    // ---------- Bloqueio automático ao ir para background ----------
    override fun onPause() {
        super.onPause()
        vault.lock()
        refreshList()
    }

    // ---------- Biometria ----------
    private fun biometricPrompt(cryptoObject: BiometricPrompt.CryptoObject?, title: String, onSuccess: (BiometricPrompt.CryptoObject?) -> Unit) {
        val prompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess(result.cryptoObject)
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    toast("Biometria: $errString")
                }
                override fun onAuthenticationFailed() {
                    toast("Biometria não reconhecida")
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        if (cryptoObject != null) prompt.authenticate(info, cryptoObject)
        else prompt.authenticate(info)
    }

    // ---------- Adicionar arquivo (criptografar) ----------
    private fun pickFile() {
        if (!vault.isUnlocked) { promptBiometricOrPin { pickFileInternal() }; return }
        pickFileInternal()
    }

    private fun pickFileInternal() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }, reqPickFile)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqPickFile && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            val name = queryName(uri) ?: "arquivo"
            encryptAndSave(uri, name)
        }
    }

    private fun encryptAndSave(uri: android.net.Uri, name: String) {
        if (vault.unlockedWithBiometric || !vault.hasPin()) {
            // Precisa de cipher autenticada por biometria
            val cipher = vault.newEncryptCipher()
            biometricPrompt(BiometricPrompt.CryptoObject(cipher), "Autorize para criptografar") { crypto ->
                val c = crypto?.cryptoObject?.cipher ?: cipher
                Thread {
                    try {
                        vault.encryptFileWithCipher(uri, name, c)
                        runOnUiThread { refreshList(); toast("Adicionado ao cofre") }
                    } catch (e: Exception) { runOnUiThread { toast("Erro: ${e.message}") } }
                }.start()
            }
        } else {
            // Fallback PIN já desbloqueado
            Thread {
                try {
                    vault.encryptFileWithPin(uri, name)
                    runOnUiThread { refreshList(); toast("Adicionado ao cofre (PIN)") }
                } catch (e: Exception) { runOnUiThread { toast("Erro: ${e.message}") } }
            }.start()
        }
    }

    // ---------- Abrir arquivo (descriptografar) ----------
    private fun openEntry(pos: Int) {
        val vaultName = vault.listFiles()[pos]
        val original = vault.originalName(vaultName)
        val outFile = File(cacheDir, original)
        if (vault.unlockedWithBiometric) {
            // Precisa de cipher de descriptografia autenticada
            val inFile = File(filesDir, "vault/$vaultName")
            val iv = readIv(inFile)
            val cipher = vault.newDecryptCipher(iv)
            biometricPrompt(BiometricPrompt.CryptoObject(cipher), "Autorize para descriptografar") { crypto ->
                val c = crypto?.cryptoObject?.cipher ?: cipher
                Thread {
                    try {
                        vault.decryptFileWithCipher(vaultName, outFile, c)
                        runOnUiThread { openWithIntent(outFile, original) }
                    } catch (e: Exception) { runOnUiThread { toast("Erro: ${e.message}") } }
                }.start()
            }
        } else if (vault.isUnlocked) {
            Thread {
                try {
                    vault.decryptFileWithPin(vaultName, outFile)
                    runOnUiThread { openWithIntent(outFile, original) }
                } catch (e: Exception) { runOnUiThread { toast("Erro: ${e.message}") } }
            }.start()
        } else {
            promptBiometricOrPin { openEntry(pos) }
        }
    }

    private fun readIv(file: File): ByteArray {
        return file.inputStream().use { fis ->
            val iv = ByteArray(12)
            var read = 0
            while (read < iv.size) {
                val n = fis.read(iv, read, iv.size - read)
                if (n == -1) break
                read += n
            }
            iv
        }
    }

    private fun openWithIntent(file: File, name: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    // ---------- PIN fallback ----------
    private fun promptPin() {
        if (!vault.hasPin()) {
            val input = EditText(this).apply {
                hint = "Criar PIN (mín. 4 dígitos)"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Configurar PIN do cofre")
                .setView(input)
                .setPositiveButton("Ok") { _, _ ->
                    val pin = input.text.toString()
                    if (pin.length < 4) { toast("PIN mínimo 4 dígitos"); return@setPositiveButton }
                    vault.setupPin(pin)
                    toast("PIN configurado")
                }
                .show()
            return
        }
        val input = EditText(this).apply {
            hint = "PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Desbloquear com PIN")
            .setView(input)
            .setPositiveButton("Desbloquear") { _, _ ->
                if (vault.unlockWithPin(input.text.toString())) {
                    toast("Desbloqueado com PIN"); refreshList()
                } else toast("PIN incorreto")
            }
            .show()
    }

    // Autentica com biometria; se falhar/indisponível, oferece PIN.
    private fun promptBiometricOrPin(onSuccess: () -> Unit) {
        biometricPrompt(null, "Desbloquear cofre") { _ ->
            vault.markUnlockedWithBiometric()
            onSuccess()
            refreshList()
        }
    }

    private fun refreshList() {
        val names = vault.listFiles()
        val title = if (vault.isUnlocked) "🔓 Cofre desbloqueado" else "🔒 Cofre bloqueado"
        listView.adapter = ArrayAdapter(this,
            android.R.layout.simple_list_item_1,
            names.map { vault.originalName(it) })
    }

    private fun queryName(uri: android.net.Uri): String? {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
        }
        return name
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
