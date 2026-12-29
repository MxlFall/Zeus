package com.zeus.filemanager

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbEndpoint

/**
 * Helper USB OTG com acesso completo:
 * - Deteccao de devices
 * - Solicitacao de permissao
 * - Abertura de conexao
 * - Informacoes detalhadas (vendor, product, interfaces, endpoints)
 */
class UsbHelper(private val context: Context) {

    data class UsbDeviceInfo(
        val name: String,
        val manufacturer: String,
        val product: String,
        val vendorId: Int,
        val productId: Int,
        val deviceClass: Int,
        val interfaceCount: Int,
        val hasPermission: Boolean
    )

    data class InterfaceInfo(
        val id: Int,
        val interfaceClass: Int,
        val interfaceSubclass: Int,
        val interfaceProtocol: Int,
        val endpointCount: Int
    )

    companion object {
        const val ACTION_USB_PERMISSION = "com.zeus.filemanager.USB_PERMISSION"
    }

    private val usbManager by lazy {
        context.getSystemService(Context.USB_SERVICE) as UsbManager
    }

    fun isUsbHostSupported(): Boolean {
        return context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST)
    }

    fun getRawDevices(): List<UsbDevice> {
        return try {
            usbManager.deviceList.values.toList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getDeviceInfo(device: UsbDevice): UsbDeviceInfo {
        return UsbDeviceInfo(
            name = device.deviceName,
            manufacturer = device.manufacturerName ?: "",
            product = device.productName ?: "",
            vendorId = device.vendorId,
            productId = device.productId,
            deviceClass = device.deviceClass,
            interfaceCount = device.interfaceCount,
            hasPermission = usbManager.hasPermission(device)
        )
    }

    fun getConnectedDevices(): List<UsbDeviceInfo> {
        return getRawDevices().map { getDeviceInfo(it) }
    }

    fun getInterfaces(device: UsbDevice): List<InterfaceInfo> {
        val result = mutableListOf<InterfaceInfo>()
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            result.add(InterfaceInfo(
                id = intf.id,
                interfaceClass = intf.interfaceClass,
                interfaceSubclass = intf.interfaceSubclass,
                interfaceProtocol = intf.interfaceProtocol,
                endpointCount = intf.endpointCount
            ))
        }
        return result
    }

    fun requestPermission(device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION)
        val pendingIntent = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_MUTABLE
        )
        usbManager.requestPermission(device, pendingIntent)
    }

    fun openDevice(device: UsbDevice): android.hardware.usb.UsbDeviceConnection? {
        if (!usbManager.hasPermission(device)) return null
        return usbManager.openDevice(device)
    }

    fun isMassStorage(device: UsbDevice): Boolean {
        // Classe 0x08 = Mass Storage
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == 0x08) return true
        }
        return device.deviceClass == 0x08
    }

    fun isMtpDevice(device: UsbDevice): Boolean {
        // Classe 0x06 = Imaging, subclass 0x01 = Picture Transfer Protocol (PTP/MTP)
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == 0x06 && intf.interfaceSubclass == 0x01) return true
        }
        return false
    }

    fun getDeviceType(device: UsbDevice): String {
        return when {
            isMtpDevice(device) -> "MTP/PTP (camera, telefone)"
            isMassStorage(device) -> "Mass Storage (pendrive, HD)"
            device.deviceClass == 0x03 -> "HID (keyboard, mouse)"
            device.deviceClass == 0x02 -> "Communications (modem)"
            device.deviceClass == 0x0A -> "CDC Data"
            else -> "Outros (classe 0x${device.deviceClass.toString(16)})"
        }
    }
}
