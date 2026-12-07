package com.luminus.dsuloader.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class GsiMetadataInspectorTest {

    @Test
    fun parsesBuildPropFromSimulatedImageStream() {
        val props = """
            # comment
            ro.build.version.release=14
            ro.build.version.security_patch=2024-10-05
            ro.product.cpu.abi=arm64-v8a
            ro.product.system.manufacturer=Google
            ro.product.system.model=GSI
            ro.treble.enabled=true
            ro.build.display.id=AP2A.240805.005
        """.trimIndent()

        val junk = ByteArray(4096) { 0x55 }
        val bytes = junk + props.toByteArray(Charsets.US_ASCII) + ByteArray(1024) { 0x00 }
        val meta = GsiMetadataInspector.inspect(ByteArrayInputStream(bytes))

        assertEquals("14", meta.androidVersion)
        assertEquals("2024-10-05", meta.securityPatch)
        assertEquals("arm64-v8a", meta.cpuAbi)
        assertEquals("Google", meta.manufacturer)
        assertEquals("GSI", meta.model)
        assertEquals("true", meta.trebleEnabled)
        assertEquals("AP2A.240805.005", meta.displayId)
        assertFalse(meta.isEmpty())
    }

    @Test
    fun returnsEmptyWhenNoBuildPropFound() {
        val bytes = ByteArray(8192) { 0x11 }
        val meta = GsiMetadataInspector.inspect(ByteArrayInputStream(bytes))
        assertTrue(meta.isEmpty())
        assertNull(meta.androidVersion)
    }

    @Test
    fun validatesAbiCompatibility() {
        val device64 = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
        val device32 = listOf("armeabi-v7a", "armeabi")

        assertTrue(GsiMetadataInspector.isAbiCompatible("arm64-v8a", device64) == true)
        assertFalse(GsiMetadataInspector.isAbiCompatible("arm64-v8a", device32) == true)
        assertTrue(GsiMetadataInspector.isAbiCompatible("armeabi-v7a", device64) == true)
        assertTrue(GsiMetadataInspector.isAbiCompatible("armeabi-v7a", device32) == true)
        assertNull(GsiMetadataInspector.isAbiCompatible(null, device64))
    }
}
