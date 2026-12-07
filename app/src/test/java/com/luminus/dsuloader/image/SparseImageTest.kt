package com.luminus.dsuloader.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SparseImageTest {

    @Test
    fun detectsSparseMagic() {
        val header = sparseHeader(blockSize = 4096, totalBlocks = 2, totalChunks = 1)
        assertTrue(SparseImage.isSparseMagic(header))
        assertFalse(SparseImage.isSparseMagic(byteArrayOf(0x00, 0x00, 0x00, 0x00)))
        assertFalse(SparseImage.isSparseMagic(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)))
    }

    @Test
    fun parsesHeaderAndComputesRawSize() {
        val bytes = sparseHeader(blockSize = 4096, totalBlocks = 256, totalChunks = 2)
        val header = SparseImage.parseHeader(bytes)
        assertEquals(4096, header.blockSize)
        assertEquals(256L, header.totalBlocks)
        assertEquals(2, header.totalChunks)
        assertEquals(4096L * 256L, header.rawSizeBytes)
    }

    @Test
    fun convertsRawFillAndDontCareChunks() {
        val blockSize = 4
        val rawData = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8) // 2 blocks
        val fillValue = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte())
        val image = buildSparseImage(
            blockSize = blockSize,
            chunks = listOf(
                SparseChunk.Raw(rawData),          // 2 blocks
                SparseChunk.Fill(fillValue, 1),     // 1 block
                SparseChunk.DontCare(1),            // 1 block
            ),
        )

        val out = ByteArrayOutputStream()
        val written = SparseImage.unsparse(ByteArrayInputStream(image), out)

        val expected = ByteArrayOutputStream().apply {
            write(rawData)
            write(fillValue) // 1 block = 4 bytes
            write(byteArrayOf(0, 0, 0, 0))
        }.toByteArray()

        assertEquals(expected.size.toLong(), written)
        assertArrayEquals(expected, out.toByteArray())
    }

    @Test
    fun countsBytesThroughCrcChunk() {
        val blockSize = 4
        val rawData = byteArrayOf(9, 8, 7, 6)
        val image = buildSparseImage(
            blockSize = blockSize,
            chunks = listOf(
                SparseChunk.Raw(rawData),
                SparseChunk.Crc32(),
            ),
        )
        val out = ByteArrayOutputStream()
        val written = SparseImage.unsparse(ByteArrayInputStream(image), out)
        assertEquals(4L, written)
        assertArrayEquals(rawData, out.toByteArray())
    }

    private sealed interface SparseChunk {
        data class Raw(val data: ByteArray) : SparseChunk
        data class Fill(val value4: ByteArray, val blocks: Int) : SparseChunk
        data class DontCare(val blocks: Int) : SparseChunk
        class Crc32 : SparseChunk
    }

    private fun buildSparseImage(blockSize: Int, chunks: List<SparseChunk>): ByteArray {
        val totalBlocks = chunks.sumOf { chunk ->
            when (chunk) {
                is SparseChunk.Raw -> chunk.data.size / blockSize
                is SparseChunk.Fill -> chunk.blocks
                is SparseChunk.DontCare -> chunk.blocks
                is SparseChunk.Crc32 -> 0
            }
        }
        val out = ByteArrayOutputStream()
        out.write(sparseHeader(blockSize = blockSize, totalBlocks = totalBlocks, totalChunks = chunks.size))
        chunks.forEach { chunk ->
            when (chunk) {
                is SparseChunk.Raw -> {
                    out.write(chunkHeader(type = SparseImage.CHUNK_TYPE_RAW, blocks = chunk.data.size / blockSize, totalSize = SparseImage.CHUNK_HEADER_SIZE + chunk.data.size))
                    out.write(chunk.data)
                }
                is SparseChunk.Fill -> {
                    out.write(chunkHeader(type = SparseImage.CHUNK_TYPE_FILL, blocks = chunk.blocks, totalSize = SparseImage.CHUNK_HEADER_SIZE + 4))
                    out.write(chunk.value4)
                }
                is SparseChunk.DontCare -> {
                    out.write(chunkHeader(type = SparseImage.CHUNK_TYPE_DONT_CARE, blocks = chunk.blocks, totalSize = SparseImage.CHUNK_HEADER_SIZE))
                }
                is SparseChunk.Crc32 -> {
                    out.write(chunkHeader(type = SparseImage.CHUNK_TYPE_CRC32, blocks = 0, totalSize = SparseImage.CHUNK_HEADER_SIZE + 4))
                    out.write(byteArrayOf(0, 0, 0, 0))
                }
            }
        }
        return out.toByteArray()
    }

    private fun sparseHeader(blockSize: Int, totalBlocks: Int, totalChunks: Int): ByteArray {
        val buf = ByteBuffer.allocate(SparseImage.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(SparseImage.MAGIC)
        buf.putShort(1) // major
        buf.putShort(0) // minor
        buf.putShort(SparseImage.HEADER_SIZE.toShort())
        buf.putShort(SparseImage.CHUNK_HEADER_SIZE.toShort())
        buf.putInt(blockSize)
        buf.putInt(totalBlocks)
        buf.putInt(totalChunks)
        buf.putInt(0) // checksum
        return buf.array()
    }

    private fun chunkHeader(type: Int, blocks: Int, totalSize: Int): ByteArray {
        val buf = ByteBuffer.allocate(SparseImage.CHUNK_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(type.toShort())
        buf.putShort(0) // reserved
        buf.putInt(blocks)
        buf.putInt(totalSize)
        return buf.array()
    }
}
