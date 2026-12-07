package com.luminus.dsuloader.image

object GsiImageFormat {
    val PARTITION_FILE = Regex("(system|product|vendor|system_ext|odm)\\.(img|raw)")

    fun containerForName(name: String): GsiImage.Container? {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".img.xz") || lower.endsWith(".raw.xz") -> GsiImage.Container.XZ_IMAGE
            lower.endsWith(".img.gz") || lower.endsWith(".raw.gz") -> GsiImage.Container.GZIP_IMAGE
            lower.endsWith(".zip") -> GsiImage.Container.DSU_ARCHIVE
            lower.endsWith(".img") || lower.endsWith(".raw") -> GsiImage.Container.RAW_IMAGE
            else -> null
        }
    }

    fun isSupportedName(name: String): Boolean = containerForName(name) != null

    fun isPartitionImageFileName(name: String): Boolean =
        PARTITION_FILE.matchEntire(name.substringAfterLast('/')) != null
}
