package com.luminus.dsuloader.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlImageDownloaderTest {

    @Test
    fun acceptsSupportedHttpHttpsImageUrls() {
        assertTrue(UrlImageDownloader.isSupportedImageUrl("https://example.com/system.img"))
        assertTrue(UrlImageDownloader.isSupportedImageUrl("https://example.com/system.img.xz"))
        assertTrue(UrlImageDownloader.isSupportedImageUrl("http://example.com/gsi.img.gz?token=1"))
        assertTrue(UrlImageDownloader.isSupportedImageUrl("https://example.com/package.zip"))
    }

    @Test
    fun rejectsInvalidOrUnsupportedUrls() {
        assertFalse(UrlImageDownloader.isSupportedImageUrl("ftp://example.com/system.img"))
        assertFalse(UrlImageDownloader.isSupportedImageUrl("https://example.com/page.html"))
        assertFalse(UrlImageDownloader.isSupportedImageUrl("file:///sdcard/system.img"))
        assertFalse(UrlImageDownloader.isSupportedImageUrl(""))
    }

    @Test
    fun guessesFileNameFromUrl() {
        assertEquals("system.img.xz", UrlImageDownloader.guessFileName("https://example.com/dl/system.img.xz?dl=1"))
        assertEquals("gsi-image", UrlImageDownloader.guessFileName("https://example.com/"))
    }
}
