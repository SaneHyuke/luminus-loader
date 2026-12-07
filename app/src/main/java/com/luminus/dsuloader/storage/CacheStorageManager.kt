package com.luminus.dsuloader.storage

import android.content.Context
import java.io.File

object CacheStorageManager {
    fun cacheDir(context: Context): File {
        return context.getExternalFilesDir("dsu") ?: File(context.filesDir, "dsu")
    }

    fun usedBytes(context: Context): Long {
        val dir = cacheDir(context)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    fun clear(context: Context): Long {
        val dir = cacheDir(context)
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val len = file.length()
                if (file.delete()) freed += len
            }
        }
        return freed
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.2f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb)
        }
    }
}
