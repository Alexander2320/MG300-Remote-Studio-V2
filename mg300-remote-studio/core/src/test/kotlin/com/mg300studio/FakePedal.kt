package com.mg300studio

import com.mg300studio.effects.Layout
import com.mg300studio.presets.BackupStore
import com.mg300studio.protocol.*
import com.mg300studio.repository.PedalController
import java.io.File
import java.nio.file.Files

/**
 * Doble de pruebas (SOLO en tests; la app no lo incluye). Reproduce el comportamiento documentado
 * por OpenTone. Que una prueba pase aquí NO demuestra que funcione en tu pedalera.
 */
class Rig(firmware: String = VERIFIED_FIRMWARE, writes: Boolean = true) {
    var now = 0L
    val sceneA: ByteArray = javaClass.getResourceAsStream("/scene_a.bin")!!.readBytes()
    val stored = Array(72) { p -> Array(3) { s -> sceneA.copyOf().also { it[0x5C] = (100 + s).toByte(); it[0x69] = ('A' + p % 26).code.toByte() } } }
    var current = 8
    var active = 0
    var edit = load()
    val received = ArrayList<ByteArray>()
    var dropWrites = 0
    var silentWrites = false
    var corrupt = false
    private val pending = HashMap<Int, Array<ByteArray?>>()
    private val fw = firmware
    val dir: File = Files.createTempDirectory("mg300").toFile()
    val ctl = PedalController(Layout.load(), BackupStore(dir), { now }, presetWritesEnabled = writes)

    private fun load() = Array(3) { stored[current][it].copyOf() }

    fun run(ms: Long = 1000) {
        repeat((ms / 5).toInt()) {
            now += 5
            ctl.tick()
            ctl.writer.poll(now)?.let { receive(it) }
        }
    }

    fun connect() { ctl.onConnected(); run(5000) }

    private fun reply(cmd: Int, op: Int, payload: ByteArray) = ctl.handle(Messages.sysex(cmd, op, payload))

    private fun receive(m: ByteArray) {
        received.add(m)
        when (m[0].toInt() and 0xF0) {
            0xC0 -> { current = m[1].toInt(); active = 0; edit = load(); return }
            0xB0 -> { if (m[1].toInt() == 80) active = m[2].toInt(); return }
        }
        if (m.contentEquals(Messages.identityRequest())) {
            ctl.handle(bytesOf(0xF0, 0x43, 0x58, 0x10) + fw.toByteArray() + bytesOf(0) + "MG300V2".toByteArray() + bytesOf(0, 0xF7))
            ctl.handle(Messages.programChange(current))
            return
        }
        val n = Messages.parse(m)!!
        val p = n.payload
        when {
            n.cmd == Cmd.CURRENT -> reply(n.cmd, 2, bytesOf(current, 3, 0x58))
            n.cmd == Cmd.TEMPO -> reply(n.cmd, 2, bytesOf(0, 120, 0, 0, 0, 0, 0, 0, 0, 0))
            n.cmd == Cmd.BLOCK_ORDER && n.op == 0 -> reply(n.cmd, 2, edit[active].copyOfRange(0x5D, 0x67) + bytesOf(0, 0))
            n.cmd == Cmd.EDIT_BUFFER -> {
                val pr = if (p.size >= 2) p.u(0) else current
                val s = if (p.size >= 2) p.u(1) else 0
                reply(n.cmd, 2, bytesOf(pr, s) + Codec.encode(edit[s]))
            }
            n.cmd == Cmd.STORED && n.op == 0 -> reply(n.cmd, 2, bytesOf(p.u(0), p.u(1)) + Codec.encode(stored[p.u(0)][p.u(1)]))
            n.cmd == Cmd.STORED && n.op == 1 -> {
                if (silentWrites) return
                if (dropWrites > 0) { dropWrites--; return }
                val data = Codec.decode(p.copyOfRange(2, p.size))
                if (corrupt) data[20] = (data[20] + 1).toByte()
                pending.getOrPut(p.u(0)) { arrayOfNulls(3) }[p.u(1)] = data
                reply(n.cmd, 3, bytesOf(p.u(0), p.u(1), 1, 0, 0))
            }
            n.cmd == Cmd.COMMIT -> {
                pending.remove(p.u(0))!!.forEachIndexed { i, d -> stored[p.u(0)][i] = d!! }
                if (p.u(0) == current) { edit = load(); active = 0 }
                reply(n.cmd, 3, bytesOf(p.u(0), p.u(0), 0, 0))
            }
        }
    }
}
