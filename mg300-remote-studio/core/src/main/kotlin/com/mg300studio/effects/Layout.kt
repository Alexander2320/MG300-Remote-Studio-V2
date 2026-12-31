package com.mg300studio.effects

import kotlinx.serialization.json.*

data class ParamSpec(
    val name: String, val slot: Int, val offset: Int, val min: Int, val max: Int,
    val kind: String, val choices: List<String>,
)

data class ModelSpec(val index: Int, val name: String, val params: List<ParamSpec>)

data class BlockSpec(
    val id: String, val chainId: Int, val modelOffset: Int, val modelMask: Int, val altBit: Int,
    val ccSwitch: Int?, val ccParams: List<Int?>, val models: List<ModelSpec>,
) {
    private val valueMask get() = (modelMask or altBit) and BYPASS.inv() and 0xFF
    fun modelIndex(scene: ByteArray) = scene[modelOffset].toInt() and valueMask
    fun isBypassed(scene: ByteArray) = scene[modelOffset].toInt() and BYPASS != 0
    fun model(scene: ByteArray) = models.firstOrNull { it.index == modelIndex(scene) }
    fun setBypassed(scene: ByteArray, off: Boolean) {
        val b = scene[modelOffset].toInt() and 0xFF
        scene[modelOffset] = (if (off) b or BYPASS else b and BYPASS.inv()).toByte()
    }
    fun setModel(scene: ByteArray, index: Int) {
        val b = scene[modelOffset].toInt() and 0xFF
        scene[modelOffset] = ((b and valueMask.inv()) or (index and valueMask)).toByte()
    }
    companion object { const val BYPASS = 0x40 }
}

/** Mapa de la escena de 126 bytes, cargado de mg300mk2_layout.json. */
class Layout(val blocks: List<BlockSpec>) {
    fun block(id: String) = blocks.firstOrNull { it.id == id }
    fun byChainId(id: Int) = blocks.firstOrNull { it.chainId == id }

    fun name(scene: ByteArray): String =
        String(scene.copyOfRange(NAME_OFFSET, NAME_OFFSET + NAME_LENGTH), Charsets.US_ASCII)
            .substringBefore('\u0000').trim()

    fun tempo(scene: ByteArray) =
        ((scene[TEMPO_HI].toInt() and 0x7F) shl 7) or (scene[TEMPO_HI + 1].toInt() and 0xFF)

    fun blockOrder(scene: ByteArray) = (0 until 10).map { scene[ORDER_OFFSET + it].toInt() and 0xFF }

    /** Qué significa un byte de la escena (para el comparador del MIDI Lab). */
    fun describeOffset(offset: Int, scene: ByteArray): String {
        if (offset in NAME_OFFSET until NAME_OFFSET + NAME_LENGTH) return "Nombre"
        if (offset == TEMPO_HI || offset == TEMPO_HI + 1) return "Tempo"
        if (offset in ORDER_OFFSET until ORDER_OFFSET + 10) return "Orden de bloques"
        for (b in blocks) {
            if (offset == b.modelOffset) return "${b.id}: modelo / encendido"
            b.model(scene)?.params?.firstOrNull { it.offset == offset }?.let { return "${b.id}: ${it.name}" }
        }
        return "SIN IDENTIFICAR"
    }

    companion object {
        const val NAME_OFFSET = 0x69
        const val NAME_LENGTH = 16
        const val TEMPO_HI = 0x5B
        const val ORDER_OFFSET = 0x5D

        fun load(): Layout = parse(
            Layout::class.java.getResourceAsStream("/mg300mk2_layout.json")!!.bufferedReader().readText(),
        )

        fun parse(json: String): Layout {
            val root = Json.parseToJsonElement(json).jsonObject
            return Layout(root.getValue("blocks").jsonArray.map { block(it.jsonObject) })
        }

        private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
        private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.list(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()

        private fun models(items: List<JsonElement>, flag: Int) = items.map { e ->
            val m = e.jsonObject
            ModelSpec(
                index = m.int("index")!! or flag,
                name = m.str("name")!!,
                params = m.list("params").map { it.jsonObject }.mapNotNull { p ->
                    val offset = p.int("offset") ?: return@mapNotNull null
                    val slot = p.int("slot") ?: return@mapNotNull null
                    ParamSpec(
                        p.str("name")!!, slot, offset, p.int("min") ?: 0, p.int("max") ?: 100,
                        p.str("kind") ?: "knob", p.list("choices").map { it.jsonPrimitive.content },
                    )
                },
            )
        }

        private fun block(b: JsonObject): BlockSpec {
            val alt = b["alt_type"] as? JsonObject
            val altBit = alt?.int("flag_bit") ?: 0
            return BlockSpec(
                id = b.str("id")!!,
                chainId = b.int("chain_id") ?: 0,
                modelOffset = b.int("model_offset")!!,
                modelMask = b.int("model_mask") ?: 0x3F,
                altBit = altBit,
                ccSwitch = b.int("cc_switch"),
                ccParams = b.list("cc_params").map { (it as? JsonPrimitive)?.intOrNull },
                models = models(b.list("models"), 0) + models(alt?.list("models") ?: emptyList(), altBit),
            )
        }
    }
}
