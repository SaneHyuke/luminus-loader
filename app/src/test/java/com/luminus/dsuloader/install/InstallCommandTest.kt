package com.luminus.dsuloader.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallCommandTest {
    @Test
    fun buildsAdbAndRootInvocationsWithConfiguredSizes() {
        val adb = InstallCommand.adb("/storage/emulated/0/system.raw.gz", 123L, 456L)
        assertTrue(adb.startsWith("adb shell am start-activity"))
        assertTrue(adb.contains("--el KEY_SYSTEM_SIZE 123"))
        assertTrue(adb.contains("--el KEY_USERDATA_SIZE 456"))

        val root = InstallCommand.root("/storage/emulated/0/system.raw.gz", 123L, 456L)
        assertEquals("su", root[0])
        assertEquals("-c", root[1])
        assertTrue(root[2].startsWith("am start-activity"))
        assertTrue(root[2].contains("--el KEY_SYSTEM_SIZE 123"))
    }

    @Test
    fun buildsShizukuInvocation() {
        val shizuku = InstallCommand.shizuku("/storage/emulated/0/system.raw.gz", 123L, 456L)
        assertEquals("sh", shizuku[0])
        assertEquals("-c", shizuku[1])
        assertTrue(shizuku[2].contains("com.android.dynsystem/com.android.dynsystem.VerificationActivity"))
        assertTrue(shizuku[2].contains("--el KEY_USERDATA_SIZE 456"))
    }

    @Test
    fun safelyQuotesPathsContainingShellCharacters() {
        val command = InstallCommand.root("/storage/emulated/0/GSI's image.raw.gz", 100L, 200L)
        assertTrue(command[2].contains("'file:///storage/emulated/0/GSI'\\''s image.raw.gz'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveInstallSizes() {
        InstallCommand.adb("/image.gz", 0L, 200L)
    }

    @Test
    fun exposesRebootCommands() {
        assertEquals(arrayOf("su", "-c", "svc power reboot").toList(), InstallCommand.rebootRoot().toList())
        assertEquals(arrayOf("sh", "-c", "svc power reboot").toList(), InstallCommand.rebootShizuku().toList())
    }
}
