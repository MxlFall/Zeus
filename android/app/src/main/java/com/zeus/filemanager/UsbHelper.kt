package com.zeus.filemanager

import android.content.Context
import android.hardware.usb.UsbManager

// Helper USB OTG: detecta devices USB conectados (pendrives, etc.)
// e gerencia permissões de acesso. O acesso completo a arquivos de um
// device USB mass storage requer implementation do protocolo USB e é
// tratado separadamente; aqui fornecemos a detection e o gerenciamiento.
class UsbHelper(private val context: Context) {

    data class UsbDeviceInfo(val name: String, val manufacturer: String, val product: String)

    private val usbManager by lazy {
        context.getSystemService(Context.USB_SERVICE) as UsbManager
    }

    // Lista devices USB atualmente conectados.
    fun getConnectedDevices(): List<UsbDeviceInfo> {
        return try {
            usbManager.deviceList.values.map { dev ->
                UsbDeviceInfo(
                    name = dev.deviceName,
                    manufacturer = dev.manufacturerName ?: "",
                    product = dev.productName ?: ""
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun isUsbAccessAllowed(): Boolean {
        // USB host mode está disponível na maioria dos devices Android.
        return context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST)
    }
}
