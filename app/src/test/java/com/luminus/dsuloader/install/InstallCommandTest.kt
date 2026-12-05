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
    fun safelyQuotesPathsContainingShellCharacters() {
        val command = InstallCommand.root("/storage/emulated/0/GSI's image.raw.gz", 100L, 200L)
        assertTrue(command[2].contains("'file:///storage/emulated/0/GSI'\\''s image.raw.gz'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveInstallSizes() {
        InstallCommand.adb("/image.gz", 0L, 200L)
    }
}
