package com.mg300studio.app.midi

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.mg300studio.midi.StreamSplitter
import java.io.IOException

/**
 * Conexión con la API MIDI de Android, con detección y reconexión automáticas.
 * Todos los callbacks llegan al hilo principal.
 * Ojo con los nombres de Android: el "input port" del dispositivo es por donde ESCRIBIMOS.
 */
class MidiTransport(
    context: Context,
    private val onOpen: (String) -> Unit,
    private val onClose: () -> Unit,
    private val onMessage: (ByteArray) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val manager: MidiManager? = context.getSystemService(MidiManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val splitter = StreamSplitter()
    private var device: MidiDevice? = null
    private var toPedal: MidiInputPort? = null
    private var fromPedal: MidiOutputPort? = null
    private var deviceId = -1
    private var opening = false
    private var started = false

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) = connect()
        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            if (info.id == deviceId) close()
        }
    }

    private val receiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            val copy = msg.copyOfRange(offset, offset + count)
            handler.post { if (device != null) splitter.feed(copy).forEach(onMessage) }
        }
    }

    @Suppress("DEPRECATION")
    fun devices(): List<MidiDeviceInfo> {
        val m = manager ?: return emptyList()
        return if (Build.VERSION.SDK_INT >= 33) {
            m.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        } else {
            m.devices.toList()
        }
    }

    fun name(info: MidiDeviceInfo): String =
        listOfNotNull(
            info.properties.getString(MidiDeviceInfo.PROPERTY_NAME),
            info.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT),
        ).distinct().joinToString(" · ")

    @Suppress("DEPRECATION")
    fun start() {
        val m = manager ?: return onError("Este teléfono no ofrece la API MIDI")
        if (!started) {
            started = true
            if (Build.VERSION.SDK_INT >= 33) {
                m.registerDeviceCallback(
                    MidiManager.TRANSPORT_MIDI_BYTE_STREAM, { r -> handler.post(r) }, callback,
                )
            } else {
                m.registerDeviceCallback(callback, handler)
            }
        }
        connect()
    }

    fun connect() {
        val m = manager ?: return
        if (device != null || opening) return
        val info = devices().firstOrNull {
            val n = name(it).uppercase()
            ("MG-300" in n || "MG300" in n) && it.inputPortCount > 0 && it.outputPortCount > 0
        } ?: return
        opening = true
        m.openDevice(info, { opened ->
            opening = false
            if (opened == null) {
                onError("Android no pudo abrir el dispositivo MIDI")
                return@openDevice
            }
            val input = opened.openInputPort(0)
            val output = opened.openOutputPort(0)
            if (input == null || output == null) {
                opened.close()
                onError("Puerto MIDI ocupado: cierra otras apps MIDI y pulsa Reconectar")
                return@openDevice
            }
            device = opened
            toPedal = input
            fromPedal = output
            deviceId = info.id
            splitter.reset()
            output.connect(receiver)
            onOpen(name(info))
        }, handler)
    }

    fun send(msg: ByteArray): Boolean {
        val port = toPedal ?: return false
        return try {
            port.send(msg, 0, msg.size)
            true
        } catch (e: IOException) {
            onError("Error al enviar: ${e.message}")
            close()
            false
        }
    }

    fun close() {
        if (device == null) return
        runCatching { toPedal?.close() }
        runCatching { fromPedal?.close() }
        runCatching { device?.close() }
        device = null
        toPedal = null
        fromPedal = null
        deviceId = -1
        onClose()
    }

    fun release() {
        if (started) manager?.unregisterDeviceCallback(callback)
        started = false
        close()
    }
}
