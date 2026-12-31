package com.mg300studio.app.viewmodel

data class ParamUi(
    val name: String, val value: Int, val min: Int, val max: Int,
    val kind: String, val choices: List<String>, val editable: Boolean,
)

data class BlockUi(
    val id: String, val chainId: Int, val modelIndex: Int, val modelName: String, val bypassed: Boolean,
    val switchable: Boolean, val models: List<Pair<Int, String>>, val params: List<ParamUi>,
)

data class ExportRequest(val fileName: String, val content: String)

data class ImportChoice(val names: List<String>)

data class LoopUi(val action: com.mg300studio.repository.LoopAction, val value: Int?, val learning: Boolean)

data class UiState(
    val connected: Boolean = false,
    val canPerform: Boolean = false,
    val jam: com.mg300studio.repository.JamState = com.mg300studio.repository.JamState(),
    val loops: List<LoopUi> = emptyList(),
    val device: String = "",
    val model: String = "",
    val firmware: String = "",
    val verifiedFirmware: Boolean = false,
    val readOnly: Boolean = true,
    val preset: Int? = null,
    val presetName: String = "",
    val scene: Int? = null,
    val tempo: Int? = null,
    val modified: Boolean = false,
    val message: String = "Conecta la MG-300 MKII con un cable OTG",
    val editBlocked: String? = "Sin conexión",
    val saveBlocked: String? = "Sin conexión",
    val saving: Boolean = false,
    val presetWritesEnabled: Boolean = false,
    val saveStatus: String = "",
    val progress: Pair<Int, Int>? = null,
    val chain: List<BlockUi> = emptyList(),
    val names: Map<Int, String> = emptyMap(),
    val backups: List<String> = emptyList(),
    val log: List<String> = emptyList(),
    val logTotal: Int = 0,
    val logPaused: Boolean = false,
    val analysis: String = "",
    val snapshotA: Boolean = false,
    val usbReport: String = "",
    val operations: List<String> = emptyList(),
    val export: ExportRequest? = null,
    val import: ImportChoice? = null,
)
