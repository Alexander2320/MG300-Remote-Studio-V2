package com.mg300studio.repository

import com.mg300studio.effects.Layout
import com.mg300studio.presets.PresetNumbers
import com.mg300studio.protocol.*

enum class SaveState(val text: String) {
    READ("Leyendo el preset en edición"), BACKUP("Respaldando el destino"), WRITE("Escribiendo"),
    COMMIT("Confirmando"), VERIFY("Verificando"), DONE("Guardado y verificado"), ERROR("Error"),
}

/**
 * Secuencia verificada: leer 3 escenas → respaldar destino → 0B escribir ×3 → 07 confirmar → releer.
 * Cualquier falta de respuesta, rechazo o diferencia detiene el proceso.
 * @param source las 3 escenas a escribir; null = tomar el preset en edición.
 */
class SaveJob internal constructor(
    private val ctl: PedalController,
    val target: Int,
    private val name: String?,
    source: List<ByteArray>?,
    private val transform: ((List<ByteArray>) -> List<ByteArray>)?,
    private val tempo: Int?,
) {
    var state = SaveState.READ; private set
    var error: String? = null; private set
    private val fromEdit = source == null
    private val sourcePreset = ctl.preset
    internal val userScene = ctl.sceneIndex
    private val parts = arrayOfNulls<ByteArray>(SCENE_COUNT).also { a -> source?.forEachIndexed { i, s -> a[i] = s.copyOf() } }
    private val replies = HashMap<Int, ByteArray>()
    private var writeIndex = 0
    private var deadline = 0L
    private var retryAt = 0L
    private var retries = 0
    private var wrote = false

    val active get() = state != SaveState.DONE && state != SaveState.ERROR
    val status get() = when (state) {
        SaveState.WRITE -> "${state.text} ${writeIndex + 1}/3"
        SaveState.ERROR -> "Error: $error"
        else -> state.text
    }

    internal fun start() { if (fromEdit) enter(SaveState.READ) else partsReady() }

    private fun enter(next: SaveState) {
        state = next
        replies.clear()
        arm()
        request()
        ctl.changed()
    }

    private fun arm() {
        deadline = ctl.clock() + TIMEOUT_MS
        retryAt = ctl.clock() + RETRY_MS
        retries = 0
    }

    private fun request() {
        when (state) {
            SaveState.READ -> (0 until SCENE_COUNT).filter { parts[it] == null }.forEach { ctl.requestPart(sourcePreset!!, it) }
            SaveState.BACKUP, SaveState.VERIFY -> (0 until SCENE_COUNT).filter { it !in replies }
                .forEach { ctl.writer.send(Messages.storedScene(target, it), "job:0B:$it") }
            SaveState.WRITE -> ctl.writer.send(Messages.writeStoredScene(target, writeIndex, parts[writeIndex]!!), "job:write")
            SaveState.COMMIT -> ctl.writer.send(Messages.commit(target), "job:commit")
            else -> Unit
        }
    }

    internal fun fail(why: String) {
        if (!active) return
        error = if (wrote) "$why. El destino puede haber quedado a medias: restaura su respaldo." else why
        state = SaveState.ERROR
        ctl.saveFinished(this)
    }

    internal fun tick(now: Long) {
        if (!active) return
        if (now > deadline) fail("La pedalera no respondió (${state.text.lowercase()})")
        else if (now > retryAt && retries < MAX_RETRIES) { retries++; retryAt = now + RETRY_MS; request() }
    }

    private fun partsReady() {
        var list = parts.map { it!!.copyOf() }
        transform?.let { list = it(list) }
        if (list.size != SCENE_COUNT || list.any { it.size != SCENE_SIZE }) return fail("Datos de escena no válidos")
        list = list.map { s ->
            var r = if (name != null) PresetNumbers.withName(s, name) else s.copyOf()
            if (tempo != null) {
                r[Layout.TEMPO_HI] = ((tempo shr 7) and 0x7F).toByte()
                r[Layout.TEMPO_HI + 1] = (tempo and 0x7F).toByte()
            }
            r
        }
        list.forEachIndexed { i, s -> parts[i] = s }
        enter(SaveState.BACKUP)
    }

    internal fun onEditPart(preset: Int, scene: Int, data: ByteArray) {
        if (state != SaveState.READ || preset != sourcePreset || data.size < SCENE_SIZE) return
        parts[scene] = data.copyOf(SCENE_SIZE)
        if (parts.all { it != null }) partsReady()
    }

    internal fun onStored(preset: Int, scene: Int, data: ByteArray) {
        if (preset != target || scene !in 0 until SCENE_COUNT) return
        if (state != SaveState.BACKUP && state != SaveState.VERIFY) return
        if (data.size < SCENE_SIZE) return
        replies[scene] = data.copyOf(SCENE_SIZE)
        if (replies.size < SCENE_COUNT) return
        if (state == SaveState.BACKUP) {
            try {
                ctl.backups.savePreset(target, (0 until SCENE_COUNT).map { replies.getValue(it) })
            } catch (e: Exception) {
                return fail("No se pudo crear el respaldo (${e.message}); no se escribió nada")
            }
            writeIndex = 0
            wrote = true
            enter(SaveState.WRITE)
        } else {
            val bad = (0 until SCENE_COUNT).filter { !replies.getValue(it).contentEquals(parts[it]) }
            if (bad.isNotEmpty()) return fail("Lo leído no coincide en la escena ${bad.joinToString { "${it + 1}" }}")
            state = SaveState.DONE
            ctl.saveFinished(this)
        }
    }

    internal fun onWriteAck(preset: Int, scene: Int, ok: Boolean) {
        if (state != SaveState.WRITE || preset != target || scene != writeIndex) return
        if (!ok) return fail("La pedalera rechazó la escena ${scene + 1}")
        writeIndex++
        if (writeIndex < SCENE_COUNT) enter(SaveState.WRITE) else enter(SaveState.COMMIT)
    }

    internal fun onCommitAck(preset: Int) {
        if (state != SaveState.COMMIT || preset != target) return
        ctl.afterCommit(this)
        enter(SaveState.VERIFY)
    }

    internal fun onUnsupported() {
        if (state == SaveState.WRITE || state == SaveState.COMMIT) fail("La pedalera no admite el comando")
    }

    internal fun resultName() = parts[0]?.let { ctl.layout.name(it) } ?: ""
    internal fun part(scene: Int) = parts[scene]!!

    companion object {
        const val TIMEOUT_MS = 2500L
        const val RETRY_MS = 500L
        const val MAX_RETRIES = 3
    }
}
