package com.luminus.dsuloader.install

/**
 * Comando para remover uma instalação DSU ativa (snapshot das partições `dsu-*`).
 * Requer privilégios (Root ou Shizuku); após a limpeza, um reinício devolve o
 * dispositivo ao sistema original.
 */
object CleanupCommand {

    /** Lista os dispositivos mapeados do grupo DSU. */
    val listShizuku: Array<String> = arrayOf("sh", "-c", LIST_COMMAND)

    val listRoot: Array<String> = arrayOf("su", "-c", LIST_COMMAND)

    /** Remove as partições do grupo DSU. */
    val removeShizuku: Array<String> = arrayOf("sh", "-c", REMOVE_COMMAND)

    val removeRoot: Array<String> = arrayOf("su", "-c", REMOVE_COMMAND)

    fun adbList(): String = "adb shell $LIST_COMMAND"

    fun adbRemove(): String = "adb shell $REMOVE_COMMAND"

    private const val LIST_COMMAND = "dmctl table dsu 2>/dev/null; getprop ro.gsi.dsu.installed 2>/dev/null; true"

    private const val REMOVE_COMMAND =
        "for d in $(dmctl list dsu 2>/dev/null); do dmctl remove dsu/\$d 2>/dev/null; done; " +
            "settings put global development_settings_enabled 1; true"

    /**
     * Extrai nomes de partições DSU (ex.: `system`, `vendor`) da saída de `dmctl`.
     * Linhas sem relação com DSU são ignoradas; retorna vazio quando não há DSU ativo.
     */
    fun parseDsuPartitions(output: String?): List<String> {
        if (output.isNullOrBlank()) return emptyList()
        return output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .flatMap { line ->
                // Formatos aceitos: "dsu/system", "dsu-system", "Name: system", "system: <table>"
                val candidates = listOf(
                    line.substringAfter("dsu/", line),
                    line.substringAfter("dsu-", line).substringBefore(':').removePrefix("Name:").trim(),
                )
                candidates.asSequence()
            }
            .map { it.trim().lowercase() }
            .filter { it in DSU_PARTITION_NAMES }
            .distinct()
            .toList()
    }

    fun hasActiveDsu(output: String?): Boolean = parseDsuPartitions(output).isNotEmpty() || detectedByProperty(output)

    private fun detectedByProperty(output: String?): Boolean {
        if (output.isNullOrBlank()) return false
        return output.lineSequence().any { it.trim().startsWith("ro.gsi.dsu.installed=") && !it.trim().endsWith("=0") && !it.trim().endsWith("=false") }
    }

    private val DSU_PARTITION_NAMES = setOf(
        "system", "system_ext", "vendor", "product", "odm", "vendor_dlkm", "odm_dlkm", "system_dlkm",
    )
}
