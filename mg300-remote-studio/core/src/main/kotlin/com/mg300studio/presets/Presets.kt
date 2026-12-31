package com.mg300studio.presets

import com.mg300studio.effects.Layout
import com.mg300studio.protocol.SCENE_COUNT
import com.mg300studio.protocol.SCENE_SIZE
import kotlinx.serialization.json.*
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 72 presets: 0-35 usuario (1A..9D), 36-71 fábrica (1A..9D). */
object PresetNumbers {
    const val COUNT = 72
    const val USER_COUNT = 36
    fun isUser(p: Int) = p in 0 until USER_COUNT
    fun slot(p: Int) = "${p % USER_COUNT / 4 + 1}${"ABCD"[p % 4]}"
    fun label(p: Int) = (if (isUser(p)) "U " else "F ") + slot(p)

    fun sanitizeName(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKD)
        .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        .map { if (it.code in 0x20..0x7E) it else '_' }
        .joinToString("").take(Layout.NAME_LENGTH).trimEnd()

    fun withName(scene: ByteArray, name: String): ByteArray {
        val bytes = sanitizeName(name).toByteArray(Charsets.US_ASCII).copyOf(Layout.NAME_LENGTH)
        return scene.copyOf().also { bytes.copyInto(it, Layout.NAME_OFFSET) }
    }
}

class PresetData(val name: String, val index: Int?, val scenes: List<ByteArray>)

class PresetFileException(message: String) : Exception(message)

/** JSON compatible con OpenTone (.mg300.json) e importación de QuickTone (.mg300MK2patch). */
object PresetFiles {
    private const val DEVICE = "MG-300 MKII"
    private const val PRESET = "mg300edit.preset"
    private const val BUNDLE = "mg300edit.bundle"
    private const val MAX_SIZE = 4 * 1024 * 1024

    private fun toJson(p: PresetData) = buildJsonObject {
        put("format", PRESET); put("version", 1); put("device", DEVICE)
        put("preset_index", p.index); put("name", p.name)
        putJsonArray("scenes") { p.scenes.forEach { s -> add(s.joinToString("") { "%02x".format(it.toInt() and 0xFF) }) } }
    }

    fun dump(p: PresetData): String = toJson(p).toString()

    fun dumpBundle(items: List<PresetData>): String = buildJsonObject {
        put("format", BUNDLE); put("version", 1); put("device", DEVICE)
        putJsonArray("presets") { items.forEach { add(toJson(it)) } }
    }.toString()

    /** Valida estrictamente: solo se aceptan archivos con 3 escenas completas. */
    fun load(data: ByteArray): List<PresetData> {
        if (data.size > MAX_SIZE) throw PresetFileException("Archivo demasiado grande")
        if (data.size >= 4 + SCENE_COUNT * SCENE_SIZE && data[0] == 0x11.toByte() &&
            data[1] == 0.toByte() && data[2] == 0.toByte() && data[3] == 0.toByte()
        ) {
            val scenes = (0 until SCENE_COUNT).map { data.copyOfRange(4 + it * SCENE_SIZE, 4 + (it + 1) * SCENE_SIZE) }
            return listOf(PresetData(Layout(emptyList()).name(scenes[0]), null, scenes))
        }
        try {
            val root = Json.parseToJsonElement(data.toString(Charsets.UTF_8)).jsonObject
            checkDevice(root)
            return when (root["format"]?.jsonPrimitive?.content) {
                PRESET -> listOf(one(root))
                BUNDLE -> root.getValue("presets").jsonArray.also {
                    if (it.isEmpty() || it.size > 128) throw PresetFileException("Cantidad de presets no válida")
                }.map { one(it.jsonObject) }
                else -> throw PresetFileException("Formato desconocido")
            }
        } catch (e: PresetFileException) {
            throw e
        } catch (e: Exception) {
            throw PresetFileException("Archivo de preset no válido")
        }
    }

    private fun checkDevice(o: JsonObject) {
        val device = o["device"]?.jsonPrimitive?.content
        if (device != DEVICE) throw PresetFileException("El archivo es para '$device', no para $DEVICE")
    }

    private fun one(o: JsonObject): PresetData {
        checkDevice(o)
        val scenes = o.getValue("scenes").jsonArray.map { e ->
            val hex = e.jsonPrimitive.content
            if (hex.length != SCENE_SIZE * 2) throw PresetFileException("Escena incompleta")
            ByteArray(SCENE_SIZE) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
        if (scenes.size != SCENE_COUNT) throw PresetFileException("Se esperan $SCENE_COUNT escenas")
        val index = o["preset_index"]?.jsonPrimitive?.intOrNull?.takeIf { it in 0 until PresetNumbers.COUNT }
        return PresetData(o["name"]?.jsonPrimitive?.content?.take(64) ?: "", index, scenes)
    }
}

/** Copias automáticas previas a cada escritura y respaldos completos. */
class BackupStore(private val dir: File, private val keep: Int = 200) {
    fun savePreset(preset: Int, scenes: List<ByteArray>): File {
        val name = Layout(emptyList()).name(scenes[0])
        val file = write("auto_${PresetNumbers.label(preset)}_$name", PresetFiles.dump(PresetData(name, preset, scenes)))
        list().filter { it.name.startsWith("auto_") }
            .sortedBy { it.lastModified() }.dropLast(keep).forEach { it.delete() }
        return file
    }

    fun saveBundle(items: List<PresetData>) = write("completo", PresetFiles.dumpBundle(items))

    fun list(): List<File> = dir.listFiles { f -> f.name.endsWith(".mg300.json") }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()

    private fun write(label: String, text: String): File {
        check(dir.isDirectory || dir.mkdirs()) { "No se puede crear la carpeta de respaldos" }
        val safe = label.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        var file = File(dir, "${safe}_$stamp.mg300.json")
        var n = 1
        while (file.exists()) file = File(dir, "${safe}_${stamp}_${++n}.mg300.json")
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(text)
        check(tmp.renameTo(file)) { "No se pudo guardar el respaldo" }
        return file
    }
}
