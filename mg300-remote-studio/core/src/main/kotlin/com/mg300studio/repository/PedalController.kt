package com.mg300studio.repository

import com.mg300studio.effects.BlockSpec
import com.mg300studio.effects.Layout
import com.mg300studio.midi.PacedWriter
import com.mg300studio.presets.BackupStore
import com.mg300studio.presets.PresetNumbers
import com.mg300studio.protocol.*

/**
 * Estado del editor y sincronización bidireccional. No es seguro entre hilos:
 * todas las llamadas deben hacerse desde el mismo hilo (el principal en Android).
 * Lo recibido de la pedalera nunca se reenvía; como mucho provoca lecturas.
 */
/** Acciones del looper cuyos valores de CC85 no están documentados: se aprenden de la pedalera. */
enum class LoopAction(val label: String) { REC("Grabar"), PLAY("Reproducir"), DUB("Sobregrabar"), STOP("Detener"), CLEAR("Borrar") }

/** Último valor enviado o recibido; null = desconocido. */
data class JamState(
    val drumOn: Boolean? = null, val drumType: Int? = null, val drumLevel: Int? = null,
    val loopLevel: Int? = null, val loopState: Int? = null,
)

class PedalController(
    val layout: Layout,
    val backups: BackupStore,
    val clock: () -> Long,
    private val log: (String) -> Unit = {},
    /** Escritura en la memoria de la pedalera. Desactivada hasta validar el hardware; la app no la activa. */
    val presetWritesEnabled: Boolean = false,
) {
    val writer = PacedWriter()
    var onChange: () -> Unit = {}

    var connected = false; private set
    var identity: Identity? = null; private set
    var preset: Int? = null; private set
    var sceneIndex: Int? = null; private set
    var scene: ByteArray? = null; private set
    var tempo: Int? = null; private set
    private var tempoExtra = 0
    var blockOrder: List<Int> = emptyList(); private set
    var modified = false; private set
    var message = ""; private set
    var save: SaveJob? = null; private set
    var readOnly = true
        set(v) { field = v; changed() }
    val names = HashMap<Int, String>()
    var jam = JamState(); private set
    val loopValues = HashMap<LoopAction, Int>()
    var learning: LoopAction? = null; private set

    private var fetch: Fetch? = null
    private var identityAt = 0L
    private var identityTries = 0
    private val touched = HashMap<Int, Long>()
    private var restoreScene: Pair<Int, Long>? = null

    val busy get() = save?.active == true || fetch != null
    val saving get() = save?.active == true
    val isMkII get() = identity?.model == VERIFIED_MODEL
    val verifiedFirmware get() = identity?.firmware == VERIFIED_FIRMWARE

    /** Editar requiere conocer la escena activa: los CC se aplican siempre a ella. */
    val editBlockedReason: String? get() = when {
        !connected -> "Sin conexión"
        identity == null -> "Esperando identificación de la pedalera"
        !isMkII -> "El dispositivo no se identifica como MG-300 MKII"
        readOnly -> "Modo solo lectura activado"
        saving -> "Guardado en curso"
        scene == null -> "Preset sin leer"
        sceneIndex == null -> "Toca S1, S2 o S3 para fijar la escena activa"
        else -> null
    }
    val canEdit get() = editBlockedReason == null
    val saveBlockedReason: String? get() = WRITES_OFF.takeUnless { presetWritesEnabled }
        ?: editBlockedReason
        ?: if (!verifiedFirmware) "Guardado bloqueado: firmware ${identity?.firmware} no verificado" else null

    private companion object {
        const val WRITES_OFF = "Escritura de presets desactivada en esta versión"
    }

    internal fun changed() = onChange()
    private fun note(text: String) { message = text; log(text); changed() }

    // ---- conexión ----
    fun onConnected() {
        connected = true
        identityTries = 0
        requestIdentity()
        refresh()
        note("Pedalera conectada")
    }

    fun onDisconnected() {
        if (!connected) return
        connected = false
        save?.fail("Se desconectó la pedalera")
        fetch = null
        writer.clear()
        identity = null; preset = null; sceneIndex = null; scene = null; tempo = null
        blockOrder = emptyList(); modified = false; restoreScene = null
        touched.clear(); names.clear(); jam = JamState(); learning = null
        note("Pedalera desconectada")
    }

    private fun requestIdentity() {
        identityTries++
        identityAt = clock()
        writer.send(Messages.identityRequest(), "get:id")
    }

    private fun get(msg: ByteArray, key: String) = writer.send(msg, "get:$key", moveToEnd = true)

    /** Botón de sincronización: solo lecturas. */
    fun refresh() {
        get(Messages.get(Cmd.CURRENT), "15")
        get(Messages.get(Cmd.TEMPO), "03")
        get(Messages.get(Cmd.BLOCK_ORDER), "0D")
        refreshScene()
    }

    private fun refreshScene() = get(Messages.editBuffer(preset, sceneIndex), "0C")

    internal fun requestPart(preset: Int, scene: Int) =
        writer.send(Messages.editBuffer(preset, scene), "job:0C:$scene", moveToEnd = true)

    fun tick() {
        val now = clock()
        if (!connected) return
        if (identity == null && identityTries < 3 && now - identityAt > 1500) {
            requestIdentity(); refresh()
        }
        save?.tick(now)
        fetch?.tick(now)
        restoreScene?.let { if (now > it.second) { restoreScene = null; refreshScene() } }
    }

    // ---- lecturas masivas (nombres, exportación, respaldo) ----
    private inner class Fetch(val keys: List<Pair<Int, Int>>, val done: (Map<Pair<Int, Int>, ByteArray>?) -> Unit) {
        val results = HashMap<Pair<Int, Int>, ByteArray>()
        var lastProgress = clock()
        var retries = 0
        fun request() = keys.filter { it !in results }.forEach { (p, s) ->
            writer.send(Messages.storedScene(p, s), "get:0B:$p:$s", low = true)
        }
        fun tick(now: Long) {
            if (!writer.isIdle) { lastProgress = maxOf(lastProgress, now - 500); return }
            if (now - lastProgress < 1000) return
            if (retries++ >= 3) { fetch = null; done(null); note("Faltaron respuestas de la pedalera") }
            else { lastProgress = now; request() }
        }
        fun feed(key: Pair<Int, Int>, data: ByteArray) {
            if (key !in keys || data.size < SCENE_SIZE) return
            results[key] = data.copyOf(SCENE_SIZE)
            lastProgress = clock()
            if (results.size == keys.size) { fetch = null; done(results); changed() }
        }
    }

    val fetchProgress: Pair<Int, Int>? get() = fetch?.let { it.results.size to it.keys.size }

    /** Lee escenas guardadas. `done(null)` si faltan respuestas. */
    fun fetchStored(keys: List<Pair<Int, Int>>, done: (Map<Pair<Int, Int>, ByteArray>?) -> Unit): Boolean {
        if (!connected || busy || keys.isEmpty()) return false
        fetch = Fetch(keys, done).also { it.request() }
        changed()
        return true
    }

    fun loadNames() { fetchStored((0 until PresetNumbers.COUNT).map { it to 0 }) {} }

    // ---- acciones del usuario ----
    private fun canNavigate() = connected && !readOnly && isMkII && !saving

    /** Escenas, batería y looper son controles de directo: funcionan también en solo lectura. */
    val canPerform get() = connected && isMkII && !saving

    fun selectPreset(p: Int) {
        require(p in 0 until PresetNumbers.COUNT)
        if (!canNavigate()) return note(editBlockedReason ?: "No se puede cambiar de preset")
        writer.send(Messages.programChange(p), "pc")
        preset = p; sceneIndex = 0; modified = false; scene = null
        restoreScene = null; touched.clear()
        refreshScene()
        get(Messages.get(Cmd.TEMPO), "03")
        get(Messages.get(Cmd.BLOCK_ORDER), "0D")
        changed()
    }

    fun selectScene(s: Int) {
        require(s in 0 until SCENE_COUNT)
        if (!canPerform || preset == null) return note(editBlockedReason ?: "No se puede cambiar de escena")
        writer.send(Messages.controlChange(CC_SCENE, s), "set:scene", moveToEnd = true)
        sceneIndex = s; scene = null; restoreScene = null; touched.clear()
        refreshScene()
        changed()
    }

    private fun edit(blockId: String, action: (ByteArray, BlockSpec) -> Unit) {
        val data = scene
        val block = layout.block(blockId)
        if (!canEdit || data == null || block == null) return note(editBlockedReason ?: "Bloque desconocido")
        action(data, block)
        changed()
    }

    fun setParam(blockId: String, paramName: String, value: Int) = edit(blockId) { data, block ->
        val p = block.model(data)?.params?.firstOrNull { it.name == paramName } ?: return@edit
        val cc = block.ccParams.getOrNull(p.slot) ?: return@edit note("Parámetro sin control verificado")
        val v = value.coerceIn(p.min, minOf(p.max, 127))
        data[p.offset] = v.toByte()
        touched[p.offset] = clock()
        modified = true
        writer.send(Messages.controlChange(cc, v), "cc:$cc")
    }

    fun setBypass(blockId: String, off: Boolean) = edit(blockId) { data, block ->
        val cc = block.ccSwitch ?: return@edit note("Este bloque no tiene control verificado")
        block.setBypassed(data, off)
        touched[block.modelOffset] = clock()
        modified = true
        writer.send(Messages.controlChange(cc, data[block.modelOffset].toInt() and 0x7F), "cc:$cc")
    }

    fun setModel(blockId: String, index: Int) = edit(blockId) { data, block ->
        val cc = block.ccSwitch ?: return@edit note("Este bloque no tiene control verificado")
        if (block.models.none { it.index == index }) return@edit
        block.setModel(data, index)
        modified = true
        writer.send(Messages.controlChange(cc, data[block.modelOffset].toInt() and 0x7F), "cc:$cc")
        touched.clear()
        refreshScene() // la pedalera carga los valores del modelo nuevo
    }

    fun setTempo(bpm: Int) {
        if (!canEdit) return note(editBlockedReason!!)
        val v = bpm.coerceIn(TEMPO_MIN, TEMPO_MAX)
        tempo = v
        modified = true
        writer.send(Messages.setTempo(v, tempoExtra), "set:03", moveToEnd = true)
        changed()
    }

    fun moveBlock(chainId: Int, delta: Int) {
        if (!canEdit) return note(editBlockedReason!!)
        val order = blockOrder.toMutableList()
        val from = order.indexOf(chainId)
        val to = from + delta
        if (order.size != 10 || from < 0 || to !in order.indices) return
        order[from] = order[to].also { order[to] = order[from] }
        writer.send(Messages.setBlockOrder(order), "set:0D", moveToEnd = true)
        blockOrder = order
        modified = true
        changed()
    }

    /** Descarta lo no guardado recargando el preset. */
    fun revert() {
        val p = preset ?: return
        if (!canNavigate()) return
        val back = sceneIndex
        writer.send(Messages.programChange(p), "pc")
        modified = false; scene = null; touched.clear()
        restore(back)
    }

    private fun restore(back: Int?) {
        if (back != null && back != 0) {
            writer.send(Messages.controlChange(CC_SCENE, back), "set:scene", moveToEnd = true)
            restoreScene = back to clock() + 1500
        }
        sceneIndex = back ?: 0
        refreshScene()
        get(Messages.get(Cmd.BLOCK_ORDER), "0D")
        changed()
    }

    // ---- JAM (batería y looper) ----
    private fun performCc(cc: Int, value: Int, update: (JamState) -> JamState) {
        if (!canPerform) return note("Conecta la pedalera para usar JAM")
        writer.send(Messages.controlChange(cc, value), "cc:$cc", moveToEnd = true)
        jam = update(jam)
        changed()
    }

    fun setDrum(on: Boolean) = performCc(CC_DRUM_ENABLE, if (on) 1 else 0) { it.copy(drumOn = on) }
    fun setDrumType(type: Int) = type.coerceIn(0, 127).let { v -> performCc(CC_DRUM_TYPE, v) { it.copy(drumType = v) } }
    fun setDrumLevel(level: Int) = level.coerceIn(0, 100).let { v -> performCc(CC_DRUM_LEVEL, v) { it.copy(drumLevel = v) } }
    fun setLoopLevel(level: Int) = level.coerceIn(0, 100).let { v -> performCc(CC_LOOP_LEVEL, v) { it.copy(loopLevel = v) } }
    fun sendLoopValue(value: Int) = value.coerceIn(0, 127).let { v -> performCc(CC_LOOP_STATE, v) { it.copy(loopState = v) } }
    fun loop(action: LoopAction) {
        val value = loopValues[action] ?: return note("Primero enséñale a la app la acción ${action.label}")
        sendLoopValue(value)
    }

    /** El siguiente CC85 que envíe la pedalera se asigna a `action`. null cancela. */
    fun learn(action: LoopAction?) { learning = action; changed() }

    fun setJamTempo(bpm: Int) {
        if (!canPerform) return note("Conecta la pedalera para usar JAM")
        val v = bpm.coerceIn(TEMPO_MIN, TEMPO_MAX)
        tempo = v
        writer.send(Messages.setTempo(v, tempoExtra), "set:03", moveToEnd = true)
        changed()
    }

    private fun onJam(cc: Int, value: Int): Boolean {
        jam = when (cc) {
            CC_DRUM_ENABLE -> jam.copy(drumOn = value != 0)
            CC_DRUM_TYPE -> jam.copy(drumType = value)
            CC_DRUM_LEVEL -> jam.copy(drumLevel = value)
            CC_LOOP_LEVEL -> jam.copy(loopLevel = value)
            CC_LOOP_STATE -> jam.copy(loopState = value)
            else -> return false
        }
        if (cc == CC_LOOP_STATE) learning?.let { loopValues[it] = value; learning = null }
        changed()
        return true
    }

    // ---- guardado ----
    /** Guarda en un preset de usuario. Devuelve false (con motivo en `message`) si se rechaza. */
    fun savePreset(
        target: Int,
        name: String? = null,
        source: List<ByteArray>? = null,
        transform: ((List<ByteArray>) -> List<ByteArray>)? = null,
    ): Boolean {
        val reason = when {
            !presetWritesEnabled -> WRITES_OFF
            !PresetNumbers.isUser(target) -> "Los presets de fábrica no se sobrescriben"
            fetch != null -> "Hay una lectura en curso"
            // importar/copiar no depende de la escena activa
            source != null && connected && isMkII && !readOnly && !saving && verifiedFirmware -> null
            else -> saveBlockedReason
        }
        if (reason != null) { note(reason); return false }
        save = SaveJob(this, target, name, source, transform, if (source == null) tempo else null)
        log("Guardado iniciado en ${PresetNumbers.label(target)}")
        save!!.start()
        return true
    }

    fun copyScene(from: Int, to: Int): Boolean {
        val current = preset
        if (current == null || from == to || from !in 0..2 || to !in 0..2) return false
        return savePreset(current, transform = { list -> list.toMutableList().also { it[to] = it[from].copyOf() } })
    }

    internal fun afterCommit(job: SaveJob) {
        if (job.target == preset) { touched.clear(); restore(job.userScene) }
    }

    internal fun saveFinished(job: SaveJob) {
        if (job.state == SaveState.DONE) {
            names[job.target] = job.resultName()
            if (job.target == preset) {
                modified = false
                job.userScene?.let { scene = job.part(it).copyOf() }
            }
        }
        note("${PresetNumbers.label(job.target)}: ${job.status}")
    }

    // ---- entrada ----
    fun handle(msg: ByteArray) {
        if (!connected || msg.isEmpty()) return
        val status = msg[0].toInt() and 0xFF
        when {
            status and 0xF0 == 0xC0 && msg.size == 2 -> onProgram(msg[1].toInt())
            status and 0xF0 == 0xB0 && msg.size == 3 -> onControl(msg[1].toInt(), msg[2].toInt())
            status == 0xF0 -> onSysex(msg)
        }
    }

    private fun onProgram(p: Int) {
        if (p !in 0 until PresetNumbers.COUNT) return
        if (preset != null && preset != p) {
            sceneIndex = 0; modified = false; scene = null; restoreScene = null; touched.clear()
            get(Messages.get(Cmd.BLOCK_ORDER), "0D")
            get(Messages.get(Cmd.TEMPO), "03")
        }
        preset = p
        refreshScene()
        changed()
    }

    private fun onControl(cc: Int, value: Int) {
        if (cc == CC_SCENE) {
            if (value !in 0 until SCENE_COUNT) return
            restoreScene?.let { if (value != it.first) return; restoreScene = null }
            if (value != sceneIndex) {
                sceneIndex = value; scene = null; touched.clear()
                refreshScene()
                changed()
            }
            return
        }
        if (onJam(cc, value)) return
        val data = scene ?: return
        for (block in layout.blocks) {
            if (cc == block.ccSwitch) {
                val old = data[block.modelOffset].toInt()
                data[block.modelOffset] = value.toByte()
                modified = true
                if (old and BlockSpec.BYPASS.inv() != value and BlockSpec.BYPASS.inv()) refreshScene()
                return changed()
            }
            val slot = block.ccParams.indexOf(cc)
            if (slot >= 0) {
                val p = block.model(data)?.params?.firstOrNull { it.slot == slot } ?: return
                data[p.offset] = value.toByte()
                modified = true
                return changed()
            }
        }
    }

    private fun onSysex(msg: ByteArray) {
        Messages.parseIdentity(msg)?.let {
            identity = it
            note("Identificada ${it.model}, firmware ${it.firmware}")
            if (isMkII) loadNames()
            return
        }
        val m = Messages.parse(msg) ?: return
        val p = m.payload
        when {
            m.cmd == Cmd.UNSUPPORTED -> save?.onUnsupported()
            m.cmd == Cmd.NOTIFY && m.op == Op.RESPONSE && p.isNotEmpty() -> when (p.u(0)) {
                0x14 -> { modified = true; changed() }
                0x03 -> get(Messages.get(Cmd.TEMPO), "03")
            }
            m.op == Op.ACK && m.cmd == Cmd.STORED && p.size >= 3 -> save?.onWriteAck(p.u(0), p.u(1), p.u(2) == 1)
            m.op == Op.ACK && m.cmd == Cmd.COMMIT && p.size >= 2 && p[0] == p[1] -> save?.onCommitAck(p.u(0))
            m.op == Op.RESPONSE -> onResponse(m)
        }
    }

    private fun onResponse(m: NuxMessage) {
        val p = m.payload
        when (m.cmd) {
            Cmd.CURRENT -> if (preset == null && p.isNotEmpty() && p.u(0) < PresetNumbers.COUNT) preset = p.u(0)
            Cmd.TEMPO -> if (p.size >= 3) { tempo = (p.u(0) shl 7) or p.u(1); tempoExtra = p.u(2) }
            Cmd.BLOCK_ORDER -> if (p.size >= 10) blockOrder = (0 until 10).map { p.u(it) }
            Cmd.EDIT_BUFFER -> if (p.size >= 2) onEditBuffer(p.u(0), p.u(1), Codec.decode(p.copyOfRange(2, p.size)))
            Cmd.STORED -> if (p.size >= 2) {
                val data = Codec.decode(p.copyOfRange(2, p.size))
                if (data.size >= SCENE_SIZE && p.u(1) == 0) names[p.u(0)] = layout.name(data)
                save?.onStored(p.u(0), p.u(1), data)
                fetch?.feed(p.u(0) to p.u(1), data)
            }
        }
        changed()
    }

    private fun onEditBuffer(p: Int, s: Int, data: ByteArray) {
        if (data.size < SCENE_SIZE) return
        save?.onEditPart(p, s, data)
        // el byte de escena de 0C es solo una "vista": se muestra si coincide con la activa
        if (sceneIndex != null && s != sceneIndex) return
        if (preset != null && p != preset) return
        val fresh = data.copyOf(SCENE_SIZE)
        val old = scene
        // no mover una perilla que el usuario está arrastrando
        if (old != null) touched.forEach { (off, t) -> if (clock() - t < 600) fresh[off] = old[off] }
        scene = fresh
        preset = p
        names[p] = layout.name(fresh)
        blockOrder = layout.blockOrder(fresh)
    }
}
