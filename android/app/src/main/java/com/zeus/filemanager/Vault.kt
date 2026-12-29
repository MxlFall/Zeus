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
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Cofre com criptografia AES-GCM usando Android Keystore.
// DOIS métodos de desbloqueio:
//  1) BIOMETRIA — chave no Keystore com setUserAuthenticationRequired(true);
//     descriptografia exige BiometricPrompt (CryptoObject autenticado).
//  2) PIN/senha (fallback) — chave derivada via PBKDF2 a partir do PIN.
class Vault(private val context: Context) {

    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val biometricAlias = "zeus_vault_biometric"
    private val dir: File = File(context.filesDir, "vault").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("zeus_vault", Context.MODE_PRIVATE)

    // Estado de desbloqueio
    var isUnlocked: Boolean = false
        private set
    var unlockedWithBiometric: Boolean = false
        private set
    private var pinKey: SecretKey? = null // chave derivada de PIN (fallback)

    // ---------- Chaves ----------

    // Chave protegida por biometria no Android Keystore.
    fun getBiometricKey(): SecretKey {
        if (!keyStore.containsAlias(biometricAlias)) {
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                biometricAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
            generator.init(spec)
            generator.generateKey()
        }
        return keyStore.getKey(biometricAlias, null) as SecretKey
    }

    // Chave derivada de PIN (PBKDF2).
    private fun derivePinKey(pin: String, salt: ByteArray): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(pin.toCharArray(), salt, 100_000, 256)
        val tmp = factory.generateSecret(spec)
        return SecretKeySpec(tmp.encoded, "AES")
    }

    // ---------- Criptografia com Cipher autenticada (biometria) ----------

    fun newDecryptCipher(iv: ByteArray): Cipher {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, getBiometricKey(), GCMParameterSpec(128, iv))
        return c
    }

    fun newEncryptCipher(): Cipher {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, getBiometricKey())
        return c
    }

    fun encryptFileWithCipher(srcUri: android.net.Uri, displayName: String, cipher: Cipher): String {
        val iv = cipher.iv
        val input = context.contentResolver.openInputStream(srcUri) ?: error("Não foi possível ler o arquivo")
        val outName = Base64.encodeToString(displayName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        val outFile = File(dir, outName)
        outFile.outputStream().use { fos ->
            fos.write(iv)
            val cipherOut = javax.crypto.CipherOutputStream(fos, cipher)
            input.use { input ->
                val buffer = ByteArray(8192)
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

    fun decryptFileWithCipher(vaultName: String, outFile: File, cipher: Cipher) {
        val inFile = File(dir, vaultName)
        inFile.inputStream().use { fis ->
            val iv = ByteArray(12)
            var read = 0
            while (read < iv.size) {
                val n = fis.read(iv, read, iv.size - read)
                if (n == -1) error("IV incompleto")
                read += n
            }
            val cipherIn = javax.crypto.CipherInputStream(fis, cipher)
            outFile.outputStream().use { fos -> cipherIn.copyTo(fos) }
        }
    }

    // ---------- Fallback PIN ----------

    // Configura o PIN: gera salt aleatório e almacena hash para verificação.
    fun setupPin(pin: String) {
        val randomSalt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("pin_salt", Base64.encodeToString(randomSalt, Base64.NO_WRAP))
            .putString("pin_hash", sha256Hex(randomSalt + pin.toByteArray()))
            .apply()
    }

    fun hasPin(): Boolean = prefs.contains("pin_hash")

    fun getPinSaltB64(): String? = prefs.getString("pin_salt", null)

    // Verifica PIN e, se correto, deriva a chave para fallback.
    fun unlockWithPin(pin: String): Boolean {
        val saltB64 = prefs.getString("pin_salt", null) ?: return false
        val expectedHash = prefs.getString("pin_hash", null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val attempt = sha256Hex(salt + pin.toByteArray())
        if (attempt != expectedHash) return false
        pinKey = derivePinKey(pin, salt)
        isUnlocked = true
        unlockedWithBiometric = false
        return true
    }

    // Criptografa/descriptografa com a chave de PIN (fallback).
    fun encryptFileWithPin(srcUri: android.net.Uri, displayName: String): String {
        val key = pinKey ?: error("PIN não desbloqueado")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        val iv = c.iv
        val input = context.contentResolver.openInputStream(srcUri) ?: error("Não foi possível ler")
        val outName = Base64.encodeToString(displayName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        val outFile = File(dir, outName)
        outFile.outputStream().use { fos ->
            fos.write(iv)
            val cipherOut = javax.crypto.CipherOutputStream(fos, c)
            input.use { input ->
                val buffer = ByteArray(8192)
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

    fun decryptFileWithPin(vaultName: String, outFile: File) {
        val key = pinKey ?: error("PIN não desbloqueado")
        val inFile = File(dir, vaultName)
        inFile.inputStream().use { fis ->
            val iv = ByteArray(12)
            var read = 0
            while (read < iv.size) {
                val n = fis.read(iv, read, iv.size - read)
                if (n == -1) error("IV incompleto")
                read += n
            }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val cipherIn = javax.crypto.CipherInputStream(fis, c)
            outFile.outputStream().use { fos -> cipherIn.copyTo(fos) }
        }
    }

    // Marca desbloqueio por biometria (após BiometricPrompt bem-sucedido).
    fun markUnlockedWithBiometric() {
        isUnlocked = true
        unlockedWithBiometric = true
        pinKey = null
    }

    fun lock() {
        isUnlocked = false
        unlockedWithBiometric = false
        pinKey = null
    }

    fun listFiles(): List<String> = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()

    fun delete(vaultName: String) { File(dir, vaultName).delete() }

    fun originalName(vaultName: String): String = try {
        String(Base64.decode(vaultName, Base64.NO_WRAP or Base64.URL_SAFE))
    } catch (e: Exception) { vaultName }

    private fun sha256Hex(data: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
