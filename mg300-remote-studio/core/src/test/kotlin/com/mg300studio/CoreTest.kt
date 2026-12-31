package com.mg300studio

import com.mg300studio.diagnostics.*
import com.mg300studio.effects.Layout
import com.mg300studio.midi.PacedWriter
import com.mg300studio.midi.StreamSplitter
import com.mg300studio.presets.*
import com.mg300studio.protocol.*
import com.mg300studio.repository.LoopAction
import com.mg300studio.repository.SaveState
import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    private val scene = javaClass.getResourceAsStream("/scene_a.bin")!!.readBytes()
    private val layout = Layout.load()

    @Test fun codecRoundTripsEveryByteValue() {
        val data = ByteArray(512) { (it * 7 + it / 256).toByte() }
        val enc = Codec.encode(data)
        assertTrue(enc.all { it >= 0 })
        assertArrayEquals(data, Codec.decode(enc))
    }

    @Test fun realSceneDecodes() {
        assertEquals(126, scene.size)
        assertEquals("Surf Rock Clean", layout.name(scene))
        assertEquals(120, layout.tempo(scene))
        assertEquals(listOf(5, 1, 2, 3, 9, 4, 6, 7, 8, 10), layout.blockOrder(scene))
        assertEquals(189, Codec.encode(scene).size)
        assertEquals(198, Messages.writeStoredScene(9, 0, scene).size)
    }

    @Test fun documentedFrames() {
        assertEquals("F0 43 58 70 0B 00 09 01 F7", Messages.storedScene(9, 1).hex())
        assertEquals("F0 43 58 70 07 01 09 09 00 00 00 00 00 00 F7", Messages.commit(9).hex())
        assertEquals("F0 43 58 70 03 01 01 48 00 00 00 00 00 00 F7", Messages.setTempo(200, 0).hex())
        assertEquals("B0 50 02", Messages.controlChange(80, 2).hex())
    }

    @Test fun splitterHandlesFragmentsAndRealtime() {
        val s = StreamSplitter()
        assertTrue(s.feed(bytesOf(0xF0, 0x43, 0xF8)).isEmpty())
        val out = s.feed(bytesOf(0x58, 0xF7, 0xB0, 1, 2, 3, 4, 0xC0, 9))
        assertEquals(listOf("F0 43 58 F7", "B0 01 02", "B0 03 04", "C0 09"), out.map { it.hex() })
    }

    @Test fun writerPacesAndCoalesces() {
        val w = PacedWriter()
        w.send(Messages.get(3), "a")
        w.send(Messages.get(0x0C), "b")
        w.send(Messages.get(0x0D), "a")
        assertEquals(Messages.get(0x0D).hex(), w.poll(1000)!!.hex())
        assertNull(w.poll(1039))
        assertNotNull(w.poll(1040))
        assertTrue(w.isIdle)
    }

    @Test fun presetNumbering() {
        assertEquals("U 3B", PresetNumbers.label(9))
        assertEquals("F 3B", PresetNumbers.label(45))
        assertEquals("Cancion", PresetNumbers.sanitizeName("Canción"))
    }

    @Test fun filesRoundTripAndRejectGarbage() {
        val data = PresetData("x", 9, List(3) { scene })
        val back = PresetFiles.load(PresetFiles.dumpBundle(listOf(data, data)).toByteArray())
        assertEquals(2, back.size)
        assertArrayEquals(scene, back[0].scenes[2])
        val quicktone = bytesOf(0x11, 0, 0, 0) + scene + scene + scene
        assertEquals("Surf Rock Clean", PresetFiles.load(quicktone)[0].name)
        for (bad in listOf("", "{}", "[1]", "{\"format\":\"mg300edit.preset\",\"device\":\"MG-30\"}")) {
            assertThrows(PresetFileException::class.java) { PresetFiles.load(bad.toByteArray()) }
        }
    }

    @Test fun sendGuard() {
        assertEquals(Verdict.ALLOW, SendGuard.check(Messages.get(Cmd.TEMPO), true).first)
        assertEquals(Verdict.BLOCK, SendGuard.check(Messages.controlChange(1, 1), true).first)
        assertEquals(Verdict.CONFIRM, SendGuard.check(Messages.setTempo(100, 0), false).first)
        assertEquals(Verdict.BLOCK, SendGuard.check(Messages.writeStoredScene(0, 0, scene), false).first)
        assertEquals(Verdict.BLOCK, SendGuard.check(Messages.commit(0), false).first)
    }

    @Test fun captureCompareAndSceneDiff() {
        val log = CaptureLog()
        log.add(Entry(1, Direction.IN, bytesOf(0xB0, 24, 10)))
        log.add(Entry(2, Direction.NOTE, ByteArray(0), "giré GAIN"))
        val parsed = CaptureLog.parse(log.export())
        assertEquals(2, parsed.size)
        val other = listOf(Entry(3, Direction.IN, bytesOf(0xB0, 24, 90)))
        assertEquals(listOf("← B0 18 5A"), CaptureLog.compare(parsed, other).second)
        val changed = scene.copyOf().also { it[28] = 99 }
        assertEquals("AMP: ${layout.block("AMP")!!.model(changed)!!.params.first { it.offset == 28 }.name}",
            CaptureLog.diffScenes(scene, changed, layout).single().meaning)
    }
}

class ControllerTest {
    private fun ready(rig: Rig = Rig()) = rig.apply {
        connect()
        ctl.readOnly = false
        ctl.selectScene(0)
        run()
    }

    @Test fun presetWritesAreDisabledByDefault() {
        val r = ready(Rig(writes = false))
        assertFalse(r.ctl.savePreset(9))
        assertFalse(r.ctl.savePreset(9, source = List(3) { r.sceneA }))
        assertFalse(r.ctl.copyScene(0, 1))
        r.run(5000)
        assertTrue(r.received.none { Messages.parse(it)?.let { m -> m.cmd == Cmd.COMMIT || (m.cmd == Cmd.STORED && m.op == Op.SET) } == true })
    }

    @Test fun connectOnlyReads() {
        val r = Rig().apply { connect() }
        assertEquals(8, r.ctl.preset)
        assertEquals(72, r.ctl.names.size)
        assertNotNull(r.ctl.scene)
        assertTrue(r.received.all { it[0] == 0xF0.toByte() && (it.contentEquals(Messages.identityRequest()) || it[5].toInt() == 0) })
    }

    @Test fun readOnlyAndUnknownSceneBlockEdits() {
        val r = Rig().apply { connect() }
        val before = r.received.size
        r.ctl.setParam("AMP", "x", 1); r.ctl.setTempo(99); r.ctl.selectPreset(1); r.run()
        assertEquals(before, r.received.size)
        r.ctl.readOnly = false
        assertFalse(r.ctl.canEdit) // escena activa desconocida
    }

    @Test fun scenesAndJamWorkInReadOnly() {
        val r = Rig().apply { connect() }
        r.ctl.selectScene(2); r.run()
        assertEquals(2, r.active)
        r.ctl.setDrum(true); r.ctl.setDrumLevel(150); r.run()
        assertEquals(listOf("B0 51 01", "B0 53 64"), r.received.takeLast(2).map { it.hex() })
        assertFalse(r.ctl.canEdit)
    }

    @Test fun looperValuesAreLearnedFromThePedal() {
        val r = ready()
        var sent = r.received.size
        r.ctl.loop(LoopAction.REC); r.run()
        assertEquals(sent, r.received.size) // sin valor aprendido no se adivina nada
        r.ctl.learn(LoopAction.REC)
        r.ctl.handle(bytesOf(0xB0, 85, 3)); r.run()
        sent = r.received.size
        r.ctl.loop(LoopAction.REC); r.run()
        assertEquals("B0 55 03", r.received.last().hex())
        assertEquals(sent + 1, r.received.size)
    }

    @Test fun editSendsVerifiedCc() {
        val r = ready()
        val amp = r.ctl.layout.block("AMP")!!
        val p = amp.model(r.ctl.scene!!)!!.params.first { it.slot == 0 }
        r.ctl.setParam("AMP", p.name, 77); r.run()
        assertEquals("B0 18 4D", r.received.last().hex())
        assertEquals(77, r.ctl.scene!![p.offset].toInt())
    }

    @Test fun pedalChangesUpdateStateWithoutEcho() {
        val r = ready()
        val sent = r.received.size
        r.ctl.handle(bytesOf(0xB0, 24, 33))
        assertEquals(33, r.ctl.scene!![28].toInt())
        r.run()
        assertEquals(sent, r.received.size)
        r.ctl.handle(bytesOf(0xB0, 80, 2)); r.run()
        assertEquals(2, r.ctl.sceneIndex)
        assertEquals(102, r.ctl.scene!![0x5C].toInt())
    }

    @Test fun saveBacksUpWritesAndVerifies() {
        val r = ready()
        assertTrue(r.ctl.savePreset(9, "Mi tono")); r.run(8000)
        assertEquals(SaveState.DONE, r.ctl.save!!.state)
        assertEquals("Mi tono", r.ctl.layout.name(r.stored[9][2]))
        assertEquals(1, r.ctl.backups.list().size)
    }

    @Test fun droppedWriteIsRetried() {
        val r = ready().apply { dropWrites = 1 }
        r.ctl.savePreset(9); r.run(8000)
        assertEquals(SaveState.DONE, r.ctl.save!!.state)
    }

    @Test fun silentPedalAndCorruptionAreErrors() {
        val a = ready().apply { silentWrites = true }
        a.ctl.savePreset(9); a.run(10000)
        assertEquals(SaveState.ERROR, a.ctl.save!!.state)
        val b = ready().apply { corrupt = true }
        b.ctl.savePreset(9); b.run(10000)
        assertEquals(SaveState.ERROR, b.ctl.save!!.state)
    }

    @Test fun factoryAndUnknownFirmwareAreRefused() {
        assertFalse(ready().ctl.savePreset(40))
        val r = ready(Rig("20270101000000"))
        assertFalse(r.ctl.savePreset(9))
        assertFalse(r.ctl.savePreset(9, source = List(3) { r.sceneA }))
    }

    @Test fun copySceneAndImport() {
        val r = ready()
        r.stored[8][2][0x20] = 7
        r.ctl.selectPreset(8); r.run()
        assertTrue(r.ctl.copyScene(2, 0)); r.run(8000)
        assertEquals(SaveState.DONE, r.ctl.save!!.state)
        assertEquals(7, r.stored[8][0][0x20].toInt())
        assertTrue(r.ctl.savePreset(3, source = List(3) { r.sceneA })); r.run(8000)
        assertArrayEquals(r.sceneA, r.stored[3][1])
    }

    @Test fun disconnectDuringSaveFails() {
        val r = ready()
        r.ctl.savePreset(9); r.run(100)
        val job = r.ctl.save!!
        r.ctl.onDisconnected()
        assertEquals(SaveState.ERROR, job.state)
        assertNull(r.ctl.preset)
    }
}
