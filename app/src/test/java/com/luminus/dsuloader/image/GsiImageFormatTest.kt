package com.luminus.dsuloader.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GsiImageFormatTest {
    @Test
    fun detectsSupportedExtensions() {
        assertEquals(GsiImage.Container.RAW_IMAGE, GsiImageFormat.containerForName("system.img"))
        assertEquals(GsiImage.Container.RAW_IMAGE, GsiImageFormat.containerForName("system.raw"))
        assertEquals(GsiImage.Container.GZIP_IMAGE, GsiImageFormat.containerForName("system.img.gz"))
        assertEquals(GsiImage.Container.GZIP_IMAGE, GsiImageFormat.containerForName("system.raw.gz"))
        assertEquals(GsiImage.Container.XZ_IMAGE, GsiImageFormat.containerForName("system.img.xz"))
        assertEquals(GsiImage.Container.XZ_IMAGE, GsiImageFormat.containerForName("system.raw.xz"))
        assertEquals(GsiImage.Container.DSU_ARCHIVE, GsiImageFormat.containerForName("dsu-package.zip"))
    }

    @Test
    fun rejectsUnsupportedExtensions() {
        assertNull(GsiImageFormat.containerForName("system.img.tar"))
        assertNull(GsiImageFormat.containerForName("notes.txt"))
        assertNull(GsiImageFormat.containerForName("system.img.zst"))
        assertFalse(GsiImageFormat.isSupportedName("boot.img.lz4"))
    }

    @Test
    fun recognizesPartitionImageNames() {
        assertTrue(GsiImageFormat.isPartitionImageFileName("system.img"))
        assertTrue(GsiImageFormat.isPartitionImageFileName("vendor.raw"))
        assertTrue(GsiImageFormat.isPartitionImageFileName("nested/system.img"))
        assertFalse(GsiImageFormat.isPartitionImageFileName("boot.img"))
        assertFalse(GsiImageFormat.isPartitionImageFileName("system.img.gz"))
    }
}
