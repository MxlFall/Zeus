package com.zeus.filemanager

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context

// Base de contas para integração cloud futura (GET_ACCOUNTS).
// Lista as contas disponíveis no dispositivo para uso em integrações de nuvem
// (Google, etc.). Não realiza autenticação — apenas leitura das contas.
class AccountsHelper(private val context: Context) {

    data class DeviceAccount(val name: String, val type: String)

    // Lista as contas do dispositivo. Retorna lista vazia se não houver contas
    // ou se a permissão GET_ACCOUNTS não for concedida (Android 13+ restrita).
    fun getAccounts(): List<DeviceAccount> {
        return try {
            val manager = AccountManager.get(context)
            manager.getAccounts().map { acc -> DeviceAccount(acc.name, acc.type) }
        } catch (e: SecurityException) {
            emptyList() // permissão negada
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun hasGetAccountsPermission(): Boolean {
        return try {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.GET_ACCOUNTS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) { false }
    }
}
