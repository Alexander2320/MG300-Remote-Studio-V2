package com.mg300studio.app.usb

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager

/** Solo enumera (no abre ni reclama interfaces, para no quitarle el puerto al servicio MIDI). */
object UsbDiagnostics {
    fun report(context: Context): String {
        val usb = context.getSystemService(UsbManager::class.java)
            ?: return "Este teléfono no ofrece USB Host."
        val devices = usb.deviceList.values
        if (devices.isEmpty()) {
            return "Android no ve ningún dispositivo USB.\n" +
                "Revisa: OTG activado en Ajustes, cable de datos y pedalera encendida."
        }
        return devices.joinToString("\n\n") { d ->
            val interfaces = (0 until d.interfaceCount).map { d.getInterface(it) }
            val midi = interfaces.any {
                it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == 3
            }
            val pedal = d.vendorId == 0x1FC9 && d.productId == 0x8260
            "${d.productName ?: d.deviceName}\n" +
                "ID %04x:%04x · %d interfaces\n".format(d.vendorId, d.productId, d.interfaceCount) +
                "Interfaz MIDI: ${if (midi) "sí" else "no"}" +
                if (pedal) "\nCoincide con la MG-300 MKII conocida" else ""
        }
    }
}
