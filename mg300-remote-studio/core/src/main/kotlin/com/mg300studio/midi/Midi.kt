package com.mg300studio.midi

/** Separa un flujo MIDI en mensajes completos (SysEx partido, running status, tiempo real). */
class StreamSplitter(private val maxSysex: Int = 65536) {
    private var sysex: java.io.ByteArrayOutputStream? = null
    private var running = 0
    private val data = ArrayList<Int>(2)

    fun reset() { sysex = null; running = 0; data.clear() }

    fun feed(chunk: ByteArray, offset: Int = 0, count: Int = chunk.size): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        for (i in offset until offset + count) {
            val b = chunk[i].toInt() and 0xFF
            when {
                b >= 0xF8 -> Unit // reloj / active sensing: se ignoran
                b == 0xF0 -> { sysex = java.io.ByteArrayOutputStream().apply { write(b) }; running = 0; data.clear() }
                b == 0xF7 -> sysex?.let { it.write(b); out.add(it.toByteArray()); sysex = null }
                b >= 0x80 -> { sysex = null; data.clear(); running = if (b < 0xF0) b else 0 }
                sysex != null -> {
                    sysex!!.write(b)
                    if (sysex!!.size() > maxSysex) sysex = null
                }
                running != 0 -> {
                    data.add(b)
                    val need = if (running and 0xF0 == 0xC0 || running and 0xF0 == 0xD0) 1 else 2
                    if (data.size == need) {
                        out.add(byteArrayOf(running.toByte(), *ByteArray(need) { data[it].toByte() }))
                        data.clear()
                    }
                }
            }
        }
        return out
    }
}

/**
 * Cola de salida con ritmo: la pedalera descarta SysEx enviados con menos de ~40 ms.
 * Un mensaje con la misma clave sustituye al pendiente (arrastrar una perilla no acumula cola).
 */
class PacedWriter(private val sysexGapMs: Long = 40, private val channelGapMs: Long = 5) {
    private val queues = listOf(LinkedHashMap<Any, ByteArray>(), LinkedHashMap<Any, ByteArray>())
    private var lastTime = -1_000_000L
    private var lastSysex = false

    fun send(msg: ByteArray, key: String? = null, moveToEnd: Boolean = false, low: Boolean = false) {
        val q = queues[if (low) 1 else 0]
        val k: Any = key ?: Any()
        queues[if (low) 0 else 1].remove(k)
        if (moveToEnd) q.remove(k)
        q[k] = msg
    }

    val isIdle get() = queues.all { it.isEmpty() }
    fun clear() = queues.forEach { it.clear() }

    /** Siguiente mensaje si ya pasó el intervalo mínimo; null si hay que esperar. */
    fun poll(nowMs: Long): ByteArray? {
        val q = queues.firstOrNull { it.isNotEmpty() } ?: return null
        val (key, msg) = q.entries.first().let { it.key to it.value }
        val isSysex = msg[0] == 0xF0.toByte()
        val gap = if (isSysex || lastSysex) sysexGapMs else channelGapMs
        if (nowMs - lastTime < gap) return null
        q.remove(key)
        lastTime = nowMs
        lastSysex = isSysex
        return msg
    }
}
