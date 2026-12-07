package com.luminus.dsuloader.install

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import rikka.shizuku.Shizuku
import java.io.InputStream

object ShizukuExecutor {
    const val PERMISSION_REQUEST_CODE = 9001
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    fun isInstalled(context: Context): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
        }
        true
    } catch (_: Throwable) {
        false
    }

    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        if (!isRunning()) false else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestPermission(): Boolean {
        return try {
            if (!isRunning() || hasPermission()) return hasPermission()
            if (Shizuku.isPreV11()) return false
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun run(command: Array<String>): Result<String> = runCatching {
        if (!isRunning()) error("Shizuku is not running")
        if (!hasPermission()) error("Shizuku permission not granted")

        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        method.isAccessible = true
        val process = method.invoke(null, command, null, null) ?: error("newProcess returned null")
        val cls = process.javaClass

        val exitCode = (cls.getMethod("waitFor").invoke(process) as Int)
        val input = cls.getMethod("getInputStream").invoke(process) as InputStream
        val error = cls.getMethod("getErrorStream").invoke(process) as InputStream
        val output = input.bufferedReader().use { it.readText() }
        val err = runCatching { error.bufferedReader().use { it.readText() } }.getOrDefault("")
        runCatching { cls.getMethod("destroy").invoke(process) }

        val combined = listOf(output.trim(), err.trim()).filter { it.isNotBlank() }.joinToString("\n")
        if (exitCode != 0) error(combined.ifBlank { "exit $exitCode" })
        combined
    }

    fun run(command: String): Result<String> = run(arrayOf("sh", "-c", command))
}
