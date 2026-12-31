package com.mg300studio.diagnostics

import com.mg300studio.effects.Layout
import com.mg300studio.protocol.*

enum class Direction(val arrow: String) { IN("←"), OUT("→"), NOTE("#") }
enum class Kind(val label: String) { CC("CC"), PC("PC"), SYSEX("SysEx"), OTHER("Otros") }

class Entry(val time: Long, val dir: Direction, val bytes: ByteArray, val note: String = "") {
    val kind get() = when (bytes.firstOrNull()?.toInt()?.and(0xF0)) {
        0xB0 -> Kind.CC; 0xC0 -> Kind.PC; 0xF0 -> Kind.SYSEX; else -> Kind.OTHER
    }
    val description get() = if (dir == Direction.NOTE) note else Messages.describe(bytes)
    fun line() = if (dir == Direction.NOTE) "$time # $note" else "$time ${dir.arrow} ${bytes.hex()}"
}

class SceneDiff(val offset: Int, val before: Int, val after: Int, val meaning: String)

class CaptureLog(private val limit: Int = 5000) {
    private val items = ArrayDeque<Entry>()
    var version = 0; private set
    val entries: List<Entry> get() = items

    fun add(e: Entry) {
        items.addLast(e)
        while (items.size > limit) items.removeFirst()
        version++
    }
    fun clear() { items.clear(); version++ }

    fun filtered(kinds: Set<Kind>, dirs: Set<Direction>, text: String = ""): List<Entry> = items.filter {
        it.dir == Direction.NOTE ||
            (it.kind in kinds && it.dir in dirs &&
                (text.isBlank() || it.bytes.hex().contains(text, true) || it.description.contains(text, true)))
    }

    fun export() = items.joinToString("\n", postfix = "\n") { it.line() }

    companion object {
        fun parse(text: String): List<Entry> = text.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(" ", limit = 3)
            val time = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val dir = Direction.entries.firstOrNull { it.arrow == parts.getOrNull(1) } ?: return@mapNotNull null
            val rest = parts.getOrNull(2) ?: ""
            if (dir == Direction.NOTE) Entry(time, dir, ByteArray(0), rest)
            else runCatching { Entry(time, dir, parseHex(rest)) }.getOrNull()
        }.toList()

        /** Mensajes distintos presentes solo en una de las dos capturas. */
        fun compare(a: List<Entry>, b: List<Entry>): Pair<List<String>, List<String>> {
            fun keys(l: List<Entry>) = l.filter { it.dir != Direction.NOTE }
                .map { "${it.dir.arrow} ${it.bytes.hex()}" }.toCollection(LinkedHashSet())
            val x = keys(a)
            val y = keys(b)
            return x.filter { it !in y } to y.filter { it !in x }
        }

        fun diffScenes(a: ByteArray, b: ByteArray, layout: Layout): List<SceneDiff> =
            (0 until minOf(a.size, b.size)).filter { a[it] != b[it] }
                .map { SceneDiff(it, a.u(it), b.u(it), layout.describeOffset(it, b)) }
    }
}

enum class Verdict { ALLOW, CONFIRM, BLOCK }

/** Filtro para el envío manual desde MIDI Lab. Las escrituras a memoria nunca se permiten. */
object SendGuard {
    private val dangerous = setOf(Cmd.COMMIT, 0x09, 0x10, 0x17)

    fun check(m: ByteArray, readOnly: Boolean): Pair<Verdict, String> {
        if (m.contentEquals(Messages.identityRequest())) return Verdict.ALLOW to ""
        val s = m.firstOrNull()?.toInt()?.and(0xFF) ?: return Verdict.BLOCK to "Mensaje vacío"
        val channel = (s and 0xF0 == 0xB0 && m.size == 3) || (s and 0xF0 == 0xC0 && m.size == 2)
        if (channel) {
            if (m.drop(1).any { it < 0 }) return Verdict.BLOCK to "Datos fuera de 7 bits"
            return if (readOnly) Verdict.BLOCK to "Modo solo lectura" else Verdict.ALLOW to ""
        }
        val n = Messages.parse(m) ?: return Verdict.BLOCK to "Solo CC, PC o SysEx de NUX"
        if (n.payload.any { it < 0 }) return Verdict.BLOCK to "Datos fuera de 7 bits"
        if (n.cmd in dangerous) return Verdict.BLOCK to "Comando que puede alterar la memoria"
        if (n.op == Op.GET) return Verdict.ALLOW to ""
        if (n.op == Op.SET && n.cmd in setOf(Cmd.TEMPO, Cmd.BLOCK_ORDER, Cmd.CURRENT)) {
            return if (readOnly) Verdict.BLOCK to "Modo solo lectura" else Verdict.CONFIRM to "Cambia el estado actual"
        }
        return Verdict.BLOCK to "Escritura no verificada"
    }
}
