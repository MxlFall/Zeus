package com.zeus.filemanager

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Cofre com criptografia AES-GCM usando Android Keystore.
class Vault(private val context: Context) {

    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val keyAlias = "zeus_vault_key"
    private val dir: File = File(context.filesDir, "vault").apply { mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        if (!keyStore.containsAlias(keyAlias)) {
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        }
        return keyStore.getKey(keyAlias, null) as SecretKey
    }

    private fun cipher(mode: Int, iv: ByteArray? = null): Cipher {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (mode == Cipher.ENCRYPT_MODE) {
            c.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        } else {
            c.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        }
        return c
    }

    // Criptografa um arquivo e salva no vault. Retorna o nome do arquivo no vault.
    fun encryptFile(srcUri: android.net.Uri, displayName: String): String {
        val c = cipher(Cipher.ENCRYPT_MODE)
        val iv = c.iv
        val input = context.contentResolver.openInputStream(srcUri) ?: error("Não foi possível ler o arquivo")
        val outName = Base64.encodeToString(displayName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        val outFile = File(dir, outName)
        outFile.outputStream().use { fos ->
            fos.write(iv)
            val buffer = ByteArray(8192)
            val cipherOut = javax.crypto.CipherOutputStream(fos, c)
            input.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    cipherOut.write(buffer, 0, read)
                }
            }
            cipherOut.close()
        }
        return outName
    }

    // Descriptografa um arquivo do vault para um File de saída.
    fun decryptFile(vaultName: String, outFile: File) {
        val inFile = File(dir, vaultName)
        inFile.inputStream().use { fis ->
            // Lê o IV (12 bytes) manualmente para compatibilidade com minSdk 26
            val iv = ByteArray(12)
            var read = 0
            while (read < iv.size) {
                val n = fis.read(iv, read, iv.size - read)
                if (n == -1) error("IV incompleto no vault")
                read += n
            }
            val c = cipher(Cipher.DECRYPT_MODE, iv)
            val cipherIn = javax.crypto.CipherInputStream(fis, c)
            outFile.outputStream().use { fos -> cipherIn.copyTo(fos) }
        }
    }

    fun listFiles(): List<String> = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()

    fun delete(vaultName: String) {
        File(dir, vaultName).delete()
    }

    // Decodifica o nome original a partir do nome no vault.
    fun originalName(vaultName: String): String = try {
        String(Base64.decode(vaultName, Base64.URL_SAFE or Base64.NO_WRAP))
    } catch (e: Exception) { vaultName }
}
