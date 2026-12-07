package com.luminus.dsuloader.compat

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CompatibilityReport(
    val dynamicPartitions: Boolean?,
    val dsuActivityAvailable: Boolean,
    val manufacturer: String,
    val brand: String,
    val sdkInt: Int,
    val notes: List<Note>,
) {
    data class Note(val key: String, val critical: Boolean = false)
}

object DeviceCompatibilityChecker {

    fun check(context: Context): CompatibilityReport {
        val dynamic = getProp("ro.boot.dynamic_partitions")?.let { it.equals("true", ignoreCase = true) || it == "1" }
        val manufacturer = (getProp("ro.product.manufacturer") ?: Build.MANUFACTURER.orEmpty()).trim()
        val brand = (getProp("ro.product.brand") ?: Build.BRAND.orEmpty()).trim()
        val dsuAvailable = isDsuActivityAvailable(context)
        val notes = mutableListOf<CompatibilityReport.Note>()

        if (dynamic == false) {
            notes += CompatibilityReport.Note("diag_note_dynamic", critical = true)
        }
        if (!dsuAvailable) {
            notes += CompatibilityReport.Note("diag_note_dsu_missing", critical = true)
        }
        val maker = manufacturer.lowercase(Locale.ROOT)
        if (maker.contains("samsung")) {
            notes += CompatibilityReport.Note("diag_note_samsung")
        } else if (maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")) {
            notes += CompatibilityReport.Note("diag_note_oem")
        } else if (maker.contains("huawei") || maker.contains("honor")) {
            notes += CompatibilityReport.Note("diag_note_oem")
        }
        if (Build.VERSION.SDK_INT < 29) {
            notes += CompatibilityReport.Note("diag_note_android_version", critical = true)
        }

        return CompatibilityReport(
            dynamicPartitions = dynamic,
            dsuActivityAvailable = dsuAvailable,
            manufacturer = manufacturer.ifBlank { "?" },
            brand = brand.ifBlank { "?" },
            sdkInt = Build.VERSION.SDK_INT,
            notes = notes,
        )
    }

    fun isDsuActivityAvailable(context: Context): Boolean {
        return try {
            val intent = Intent("android.os.image.action.START_INSTALL").apply {
                setClassName("com.android.dynsystem", "com.android.dynsystem.VerificationActivity")
                data = Uri.parse("file:///dev/null")
            }
            val pm = context.packageManager
            val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            matches.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    fun getProp(name: String): String? {
        // Reflection (fast, no process spawn)
        try {
            val c = Class.forName("android.os.SystemProperties")
            val m = c.getMethod("get", String::class.java, String::class.java)
            val value = (m.invoke(null, name, "") as? String)?.trim()
            if (!value.isNullOrEmpty()) return value
        } catch (_: Throwable) {
            // fall through
        }
        // Fallback to getprop command
        return try {
            val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
            val finished = p.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                return null
            }
            p.inputStream.bufferedReader().use { it.readText() }.trim().ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }
}
