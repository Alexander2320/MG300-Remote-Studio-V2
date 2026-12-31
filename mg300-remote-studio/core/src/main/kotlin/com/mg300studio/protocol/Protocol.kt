package com.mg300studio.protocol

/*
 * Protocolo de la NUX MG-300 MKII. Port a Kotlin de OpenTone (MIT, ver NOTICE.md),
 * verificado por su autor en hardware con firmware V3.0.0. No se añadió ningún comando.
 * Trama: F0 43 58 70 <cmd> <op> ... F7   op: 00 leer, 01 escribir, 02 respuesta, 03 confirmación
 */
object Cmd {
    const val TEMPO = 0x03
    const val COMMIT = 0x07
    const val STORED = 0x0B
    const val EDIT_BUFFER = 0x0C
    const val BLOCK_ORDER = 0x0D
    const val CURRENT = 0x15
    const val NOTIFY = 0x7E
    const val UNSUPPORTED = 0x7F
}

object Op { const val GET = 0; const val SET = 1; const val RESPONSE = 2; const val ACK = 3 }

const val SCENE_SIZE = 126
const val SCENE_COUNT = 3
const val CC_SCENE = 80
// Batería y looper: CC de la tabla "Custom MIDI" de QuickTone para la MG-300 MKII. SIN PROBAR en hardware.
const val CC_DRUM_ENABLE = 81
const val CC_DRUM_TYPE = 82
const val CC_DRUM_LEVEL = 83
const val CC_LOOP_LEVEL = 84
const val CC_LOOP_STATE = 85
const val CC_SELECTED_BLOCK = 78
const val TEMPO_MIN = 40
const val TEMPO_MAX = 250
const val VERIFIED_FIRMWARE = "20260708110000"
const val VERIFIED_MODEL = "MG300V2"

/** 2 bytes de 8 bits viajan como 3 bytes de 7 bits. */
object Codec {
    fun encode(data: ByteArray): ByteArray {
        val d = if (data.size % 2 == 0) data else data.copyOf(data.size + 1)
        val out = ByteArray(d.size / 2 * 3)
        var j = 0
        for (i in d.indices step 2) {
            val d0 = d[i].toInt() and 0xFF
            val d1 = d[i + 1].toInt() and 0xFF
            out[j++] = (d0 shr 6).toByte()
            out[j++] = (((d0 and 0x3F) shl 1) or (d1 shr 7)).toByte()
            out[j++] = (d1 and 0x7F).toByte()
        }
        return out
    }

    fun decode(enc: ByteArray): ByteArray {
        val out = ByteArray(enc.size / 3 * 2)
        var j = 0
        for (i in 0 until enc.size / 3) {
            val c0 = enc[i * 3].toInt()
            val c1 = enc[i * 3 + 1].toInt()
            val c2 = enc[i * 3 + 2].toInt()
            out[j++] = ((c0 shl 6) or ((c1 and 0x7E) shr 1)).toByte()
            out[j++] = ((c2 and 0x7F) or ((c1 and 1) shl 7)).toByte()
        }
        return out
    }
}

fun bytesOf(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
fun ByteArray.u(i: Int) = this[i].toInt() and 0xFF
fun ByteArray.hex() = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

fun parseHex(text: String): ByteArray {
    val t = text.replace("0x", "", true).filter { !it.isWhitespace() && it != ',' }
    require(t.length % 2 == 0 && t.all { it.digitToIntOrNull(16) != null }) { "Hexadecimal no válido" }
    return ByteArray(t.length / 2) { t.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

data class Identity(val firmware: String, val model: String)

class NuxMessage(val cmd: Int, val op: Int, val payload: ByteArray)

object Messages {
    private val HEADER = bytesOf(0xF0, 0x43, 0x58, 0x70)

    fun sysex(cmd: Int, op: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        require(payload.all { it >= 0 }) { "El contenido SysEx debe ser de 7 bits" }
        return HEADER + bytesOf(cmd, op) + payload + bytesOf(0xF7)
    }

    fun parse(m: ByteArray): NuxMessage? {
        if (m.size < 7 || m.u(m.size - 1) != 0xF7 || !HEADER.indices.all { m[it] == HEADER[it] }) return null
        return NuxMessage(m.u(4), m.u(5), m.copyOfRange(6, m.size - 1))
    }

    fun identityRequest() = bytesOf(0xF0, 0x43, 0x58, 0x00, 0xF7)

    fun parseIdentity(m: ByteArray): Identity? {
        if (m.size < 5 || m.u(0) != 0xF0 || m.u(1) != 0x43 || m.u(2) != 0x58 || m.u(3) != 0x10) return null
        val text = String(m.copyOfRange(4, m.size - 1), Charsets.ISO_8859_1)
        val runs = Regex("[\\x20-\\x7E]{3,}").findAll(text).map { it.value }.toList()
        return Identity(
            firmware = runs.firstOrNull { s -> s.all { it.isDigit() } } ?: "",
            model = runs.firstOrNull { it.uppercase().startsWith("MG") } ?: "",
        )
    }

    fun get(cmd: Int) = sysex(cmd, Op.GET)

    fun editBuffer(preset: Int? = null, scene: Int? = null): ByteArray =
        if (preset == null || scene == null) get(Cmd.EDIT_BUFFER)
        else sysex(Cmd.EDIT_BUFFER, Op.GET, bytesOf(checkPreset(preset), checkScene(scene)))

    fun storedScene(preset: Int, scene: Int) =
        sysex(Cmd.STORED, Op.GET, bytesOf(checkPreset(preset), checkScene(scene)))

    fun writeStoredScene(preset: Int, scene: Int, data: ByteArray): ByteArray {
        require(data.size == SCENE_SIZE) { "Una escena debe tener $SCENE_SIZE bytes" }
        return sysex(Cmd.STORED, Op.SET, bytesOf(checkPreset(preset), checkScene(scene)) + Codec.encode(data))
    }

    fun commit(preset: Int) =
        sysex(Cmd.COMMIT, Op.SET, bytesOf(checkPreset(preset), preset, 0, 0, 0, 0, 0, 0))

    fun setTempo(bpm: Int, extra: Int) = sysex(
        Cmd.TEMPO, Op.SET, bytesOf((bpm shr 7) and 0x7F, bpm and 0x7F, extra and 0x7F, 0, 0, 0, 0, 0),
    )

    fun setBlockOrder(order: List<Int>): ByteArray {
        require(order.size == 10 && order.all { it in 0..127 }) { "El orden debe tener 10 bloques" }
        return sysex(Cmd.BLOCK_ORDER, Op.SET, bytesOf(*order.toIntArray(), 0, 0))
    }

    fun programChange(preset: Int) = bytesOf(0xC0, checkPreset(preset))
    fun controlChange(cc: Int, value: Int) = bytesOf(0xB0, cc and 0x7F, value.coerceIn(0, 127))

    private fun checkPreset(p: Int): Int { require(p in 0..127) { "Preset fuera de rango" }; return p }
    private fun checkScene(s: Int): Int { require(s in 0 until SCENE_COUNT) { "Escena fuera de rango" }; return s }

    fun describe(m: ByteArray): String {
        if (m.isEmpty()) return ""
        val s = m.u(0)
        if (s == 0xF0) {
            parseIdentity(m)?.let { return "Identidad: ${it.model} fw ${it.firmware}" }
            if (m.contentEquals(identityRequest())) return "Pedir identidad"
            val n = parse(m) ?: return "SysEx (${m.size} bytes)"
            val name = when (n.cmd) {
                Cmd.TEMPO -> "tempo"; Cmd.COMMIT -> "confirmar guardado"; Cmd.STORED -> "preset guardado"
                Cmd.EDIT_BUFFER -> "preset en edición"; Cmd.BLOCK_ORDER -> "orden de bloques"
                Cmd.CURRENT -> "preset actual"; Cmd.NOTIFY -> "aviso de la pedalera"
                Cmd.UNSUPPORTED -> "no soportado"; else -> "cmd %02X (desconocido)".format(n.cmd)
            }
            val op = when (n.op) { 0 -> "leer"; 1 -> "escribir"; 2 -> "respuesta"; 3 -> "ack"; else -> "op ${n.op}" }
            return "$name · $op"
        }
        return when {
            s and 0xF0 == 0xC0 && m.size >= 2 -> "PC ${m.u(1)}"
            s and 0xF0 == 0xB0 && m.size >= 3 -> "CC ${m.u(1)} = ${m.u(2)}" + when (m.u(1)) {
                CC_SCENE -> " (escena ${m.u(2) + 1})"; CC_SELECTED_BLOCK -> " (bloque seleccionado)"; else -> ""
            }
            else -> "MIDI"
        }
    }
}
