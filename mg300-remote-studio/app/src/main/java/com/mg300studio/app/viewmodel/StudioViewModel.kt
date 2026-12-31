package com.mg300studio.app.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mg300studio.app.midi.MidiTransport
import com.mg300studio.app.usb.UsbDiagnostics
import com.mg300studio.diagnostics.*
import com.mg300studio.effects.Layout
import com.mg300studio.presets.*
import com.mg300studio.protocol.*
import com.mg300studio.repository.LoopAction
import com.mg300studio.repository.PedalController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StudioViewModel(app: Application) : AndroidViewModel(app) {
    private val layout = Layout.load()
    private val store = BackupStore(File(app.filesDir, "backups"))
    private val opFile = File(app.filesDir, "operaciones.log")
    private val capture = CaptureLog()
    private val controller = PedalController(layout, store, SystemClock::elapsedRealtime, ::logOperation)
    private val transport = MidiTransport(
        app,
        onOpen = { device = it; controller.onConnected() },
        onClose = { device = ""; controller.onDisconnected() },
        onMessage = { msg ->
            record(Direction.IN, msg)
            val wasLearning = controller.learning
            controller.handle(msg)
            if (wasLearning != null && controller.learning == null) {
                controller.loopValues[wasLearning]?.let { saveLoopValue(wasLearning, it) }
            }
        },
        onError = { extraMessage = it; logOperation(it); dirty = true },
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private val jamPrefs = app.getSharedPreferences("jam", android.content.Context.MODE_PRIVATE)
    private var tapTimes = listOf<Long>()
    private var device = ""
    private var extraMessage: String? = null
    private var dirty = true
    private var operations = listOf<String>()
    private var lastChain = emptyList<BlockUi>()
    private var kinds = Kind.entries.toSet()
    private var directions = setOf(Direction.IN, Direction.OUT)
    private var query = ""
    private var paused = false
    private var analysis = ""
    private var snapshot: ByteArray? = null
    private var imported: List<PresetData> = emptyList()

    init {
        operations = runCatching { opFile.readLines().takeLast(50) }.getOrDefault(emptyList())
        LoopAction.entries.forEach { a ->
            val v = jamPrefs.getInt(a.name, -1)
            if (v >= 0) controller.loopValues[a] = v
        }
        controller.onChange = {
            extraMessage = null
            dirty = true
        }
        transport.start()
        viewModelScope.launch {
            var published = 0L
            while (true) {
                controller.tick()
                val now = SystemClock.elapsedRealtime()
                controller.writer.poll(now)?.let { if (transport.send(it)) record(Direction.OUT, it) }
                if (dirty && now - published >= 60) {
                    dirty = false
                    published = now
                    publish()
                }
                delay(if (controller.writer.isIdle) 25 else 5)
            }
        }
    }

    override fun onCleared() = transport.release()

    private fun record(dir: Direction, msg: ByteArray) {
        if (paused) return
        capture.add(Entry(System.currentTimeMillis(), dir, msg))
        dirty = true
    }

    private fun logOperation(text: String) {
        val line = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()) + "  " + text
        operations = (operations + line).takeLast(50)
        runCatching {
            if (opFile.length() > 500_000) opFile.writeText("")
            opFile.appendText(line + "\n")
        }
        dirty = true
    }

    private fun chain(): List<BlockUi> {
        val scene = controller.scene
        if (scene == null) {
            if (!controller.connected) lastChain = emptyList()
            return lastChain
        }
        lastChain = controller.blockOrder.mapNotNull { layout.byChainId(it) }.map { b ->
            val model = b.model(scene)
            BlockUi(
                id = b.id,
                chainId = b.chainId,
                modelIndex = b.modelIndex(scene),
                modelName = model?.name ?: "Modelo #${b.modelIndex(scene)}",
                bypassed = b.isBypassed(scene),
                switchable = b.ccSwitch != null,
                models = b.models.map { it.index to it.name },
                params = model?.params.orEmpty().map { p ->
                    ParamUi(
                        p.name, scene[p.offset].toInt() and 0xFF, p.min, p.max, p.kind, p.choices,
                        editable = b.ccParams.getOrNull(p.slot) != null,
                    )
                },
            )
        }
        return lastChain
    }

    private fun publish() {
        val c = controller
        val preset = c.preset
        _state.value = _state.value.copy(
            connected = c.connected,
            canPerform = c.canPerform,
            jam = c.jam,
            loops = LoopAction.entries.map { LoopUi(it, c.loopValues[it], c.learning == it) },
            device = device,
            model = c.identity?.model ?: "",
            firmware = c.identity?.firmware ?: "",
            verifiedFirmware = c.verifiedFirmware,
            readOnly = c.readOnly,
            preset = preset,
            presetName = c.scene?.let { layout.name(it) } ?: preset?.let { c.names[it] } ?: "",
            scene = c.sceneIndex,
            tempo = c.tempo,
            modified = c.modified,
            message = extraMessage ?: c.message.ifEmpty { "Conecta la MG-300 MKII con un cable OTG" },
            editBlocked = c.editBlockedReason,
            saveBlocked = c.saveBlockedReason,
            saving = c.saving,
            presetWritesEnabled = c.presetWritesEnabled,
            saveStatus = c.save?.status ?: "",
            progress = c.fetchProgress,
            chain = chain(),
            names = c.names.toMap(),
            backups = store.list().take(50).map { it.name },
            log = capture.filtered(kinds, directions, query).takeLast(200).asReversed().map { e ->
                val t = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(e.time))
                if (e.dir == Direction.NOTE) "$t  # ${e.note}"
                else "$t ${e.dir.arrow} ${e.description}\n${e.bytes.hex()}"
            },
            logTotal = capture.entries.size,
            logPaused = paused,
            analysis = analysis,
            snapshotA = snapshot != null,
            operations = operations.asReversed(),
        )
    }

    private fun update(block: () -> Unit) {
        block()
        dirty = true
    }

    // ---- pedalera ----
    fun reconnect() = update { transport.close(); transport.connect(); extraMessage = "Buscando la pedalera…" }
    fun sync() = update { if (controller.connected) controller.refresh() else transport.connect() }
    fun setReadOnly(v: Boolean) = update {
        controller.readOnly = v
        logOperation(if (v) "Modo solo lectura activado" else "Modo edición activado")
    }
    fun selectPreset(p: Int) = update { controller.selectPreset(p) }
    fun selectScene(s: Int) = update { controller.selectScene(s) }
    fun setBypass(id: String, off: Boolean) = update { controller.setBypass(id, off) }
    fun setModel(id: String, index: Int) = update { controller.setModel(id, index) }
    fun setParam(id: String, name: String, value: Int) = update { controller.setParam(id, name, value) }
    fun setTempo(bpm: Int) = update { controller.setTempo(bpm) }
    fun moveBlock(chainId: Int, delta: Int) = update { controller.moveBlock(chainId, delta) }
    fun revert() = update { controller.revert() }
    fun save(target: Int, name: String) = update { controller.savePreset(target, name.ifBlank { null }) }
    fun copyScene(from: Int, to: Int) = update { controller.copyScene(from, to) }

    // ---- JAM ----
    private fun saveLoopValue(action: LoopAction, value: Int) = jamPrefs.edit().putInt(action.name, value).apply()

    fun setDrum(on: Boolean) = update { controller.setDrum(on) }
    fun setDrumType(type: Int) = update { controller.setDrumType(type) }
    fun setDrumLevel(level: Int) = update { controller.setDrumLevel(level) }
    fun setLoopLevel(level: Int) = update { controller.setLoopLevel(level) }
    fun setJamTempo(bpm: Int) = update { controller.setJamTempo(bpm) }
    fun loop(action: LoopAction) = update { controller.loop(action) }
    fun learnLoop(action: LoopAction?) = update { controller.learn(action) }
    fun testLoopValue(value: Int) = update { controller.sendLoopValue(value) }
    fun assignLoopValue(action: LoopAction, value: Int) = update {
        controller.loopValues[action] = value
        saveLoopValue(action, value)
    }
    fun forgetLoops() = update {
        controller.loopValues.clear()
        jamPrefs.edit().clear().apply()
    }

    /** TAP: promedio de los intervalos recientes. */
    fun tapTempo() {
        val now = SystemClock.elapsedRealtime()
        tapTimes = (if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2000) listOf(now) else tapTimes + now).takeLast(5)
        if (tapTimes.size >= 2) {
            setJamTempo((60000L * (tapTimes.size - 1) / (tapTimes.last() - tapTimes.first()).coerceAtLeast(1)).toInt())
        }
    }

    // ---- presets y respaldos ----
    fun loadNames() = update { controller.loadNames() }

    fun exportPreset(p: Int) = update {
        controller.fetchStored((0 until SCENE_COUNT).map { p to it }) { result ->
            if (result != null) {
                val scenes = (0 until SCENE_COUNT).map { result.getValue(p to it) }
                val name = layout.name(scenes[0])
                offerExport(
                    "${PresetNumbers.slot(p)}_${name.replace(Regex("[^A-Za-z0-9]+"), "_")}.mg300.json",
                    PresetFiles.dump(PresetData(name, p, scenes)),
                )
            }
        }
    }

    fun backupAll() = update {
        val keys = (0 until PresetNumbers.COUNT).flatMap { p -> (0 until SCENE_COUNT).map { p to it } }
        controller.fetchStored(keys) { result ->
            if (result != null) {
                val all = (0 until PresetNumbers.COUNT).map { p ->
                    val scenes = (0 until SCENE_COUNT).map { result.getValue(p to it) }
                    PresetData(layout.name(scenes[0]), p, scenes)
                }
                runCatching { store.saveBundle(all) }
                    .onSuccess { logOperation("Respaldo completo creado: ${it.name}"); extraMessage = "Respaldo completo creado" }
                    .onFailure { logOperation("Falló el respaldo: ${it.message}"); extraMessage = "Falló el respaldo" }
                dirty = true
            }
        }
    }

    private fun offerExport(fileName: String, content: String) {
        _state.value = _state.value.copy(export = ExportRequest(fileName, content))
    }

    fun exportBackup(name: String) {
        val file = store.list().firstOrNull { it.name == name } ?: return
        offerExport(file.name, file.readText())
    }

    fun writeExport(uri: Uri?) {
        val request = _state.value.export
        _state.value = _state.value.copy(export = null)
        if (uri == null || request == null) return
        update {
            extraMessage = runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!
                    .use { it.write(request.content.toByteArray()) }
                "Archivo exportado"
            }.getOrElse { "No se pudo exportar: ${it.message}" }
        }
    }

    private fun openImport(data: ByteArray) {
        try {
            imported = PresetFiles.load(data)
            _state.value = _state.value.copy(
                import = ImportChoice(imported.map { d ->
                    (d.index?.let { PresetNumbers.label(it) + "  " } ?: "") + d.name
                }),
            )
        } catch (e: PresetFileException) {
            extraMessage = e.message
        }
        dirty = true
    }

    fun importFile(uri: Uri?) {
        if (uri == null) return
        runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (buffer.size() <= 4 * 1024 * 1024) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                }
                buffer.toByteArray()
            }
        }.onSuccess(::openImport).onFailure { update { extraMessage = "No se pudo leer el archivo" } }
    }

    fun restoreBackup(name: String) {
        val file = store.list().firstOrNull { it.name == name } ?: return
        openImport(file.readBytes())
    }

    fun confirmImport(item: Int, target: Int) {
        val data = imported.getOrNull(item)
        cancelImport()
        if (data != null) update { controller.savePreset(target, source = data.scenes) }
    }

    fun cancelImport() {
        imported = emptyList()
        _state.value = _state.value.copy(import = null)
    }

    // ---- MIDI Lab ----
    fun filter(kind: Set<Kind>, dirs: Set<Direction>, text: String) = update {
        kinds = kind; directions = dirs; query = text
    }
    fun pause(v: Boolean) = update { paused = v }
    fun clearLog() = update { capture.clear(); analysis = "" }
    fun mark(note: String) = update {
        capture.add(Entry(System.currentTimeMillis(), Direction.NOTE, ByteArray(0), note.replace('\n', ' ')))
    }
    fun exportCapture() = offerExport("captura_mg300_${System.currentTimeMillis()}.txt", capture.export())

    fun compareWith(uri: Uri?) {
        if (uri == null) return
        update {
            analysis = runCatching {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)!!
                    .bufferedReader().use { r ->
                        val chars = CharArray(2_000_000)
                        var total = 0
                        while (total < chars.size) {
                            val n = r.read(chars, total, chars.size - total)
                            if (n < 0) break
                            total += n
                        }
                        String(chars, 0, total)
                    }
                val (onlyNow, onlyFile) = CaptureLog.compare(capture.entries, CaptureLog.parse(text))
                "Solo en la captura actual (${onlyNow.size}):\n" + onlyNow.take(60).joinToString("\n") +
                    "\n\nSolo en el archivo (${onlyFile.size}):\n" + onlyFile.take(60).joinToString("\n")
            }.getOrElse { "No se pudo comparar: ${it.message}" }
        }
    }

    /** Foto A → cambia algo en la pedalera → comparar con el estado actual. */
    fun takeSnapshot() = update {
        snapshot = controller.scene?.copyOf()
        analysis = if (snapshot == null) "Aún no hay un preset leído"
        else "Foto A tomada. Cambia UNA cosa en la pedalera, pulsa Sincronizar y luego Comparar."
    }

    fun compareSnapshot() = update {
        val a = snapshot
        val b = controller.scene
        analysis = if (a == null || b == null) "Falta la foto A o el preset actual"
        else CaptureLog.diffScenes(a, b, layout)
            .joinToString("\n") { "byte %d (0x%02X): %d → %d · %s".format(it.offset, it.offset, it.before, it.after, it.meaning) }
            .ifEmpty { "No cambió ningún byte" }
    }

    /** Envío manual filtrado por SendGuard. Devuelve el aviso si requiere confirmación. */
    fun sendRaw(hexText: String, confirmed: Boolean = false): String? {
        val msg = runCatching { parseHex(hexText) }.getOrNull()
        if (msg == null || msg.isEmpty()) {
            update { analysis = "Hexadecimal no válido" }
            return null
        }
        val (verdict, why) = SendGuard.check(msg, controller.readOnly)
        when {
            !controller.connected -> update { analysis = "Sin conexión" }
            controller.saving -> update { analysis = "Espera a que termine el guardado" }
            verdict == Verdict.BLOCK -> update { analysis = "Bloqueado: $why" }
            verdict == Verdict.CONFIRM && !confirmed -> return why
            else -> update { controller.writer.send(msg); logOperation("Envío manual: ${msg.hex()}") }
        }
        return null
    }

    fun refreshUsb() {
        val midi = transport.devices().joinToString("\n") {
            "• ${transport.name(it)} (entradas ${it.inputPortCount}, salidas ${it.outputPortCount})"
        }.ifEmpty { "ninguno" }
        _state.value = _state.value.copy(
            usbReport = UsbDiagnostics.report(getApplication()) + "\n\nDispositivos MIDI:\n" + midi,
        )
    }
}
