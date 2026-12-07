package com.luminus.dsuloader.image

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class SparseHeader(
    val blockSize: Int,
    val totalBlocks: Long,
    val totalChunks: Int,
    val headerSize: Int,
    val chunkHeaderSize: Int,
) {
    val rawSizeBytes: Long get() = totalBlocks * blockSize.toLong()
}

object SparseImage {
    const val MAGIC: Int = 0xED26FF3A.toInt()
    const val HEADER_SIZE = 28
    const val CHUNK_HEADER_SIZE = 12

    const val CHUNK_TYPE_RAW: Int = 0xCAC1
    const val CHUNK_TYPE_FILL: Int = 0xCAC2
    const val CHUNK_TYPE_DONT_CARE: Int = 0xCAC3
    const val CHUNK_TYPE_CRC32: Int = 0xCAC4

    fun isSparseMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return readU32LE(bytes, 0) == MAGIC
    }

    fun parseHeader(bytes: ByteArray): SparseHeader {
        if (bytes.size < HEADER_SIZE) throw IOException("Sparse header too short")
        val magic = readU32LE(bytes, 0)
        if (magic != MAGIC) throw IOException("Not a sparse image")
        val major = readU16LE(bytes, 4)
        val minor = readU16LE(bytes, 6)
        if (major != 1) throw IOException("Unsupported sparse version $major.$minor")
        val fileHdrSz = readU16LE(bytes, 8)
        val chunkHdrSz = readU16LE(bytes, 10)
        val blkSz = readU32LE(bytes, 12)
        val totalBlks = readU32LE(bytes, 16).toLong() and 0xFFFFFFFFL
        val totalChunks = readU32LE(bytes, 20)
        val imageChecksum = readU32LE(bytes, 24) // unused
        if (fileHdrSz < HEADER_SIZE) throw IOException("Invalid sparse file header size")
        if (chunkHdrSz < CHUNK_HEADER_SIZE) throw IOException("Invalid sparse chunk header size")
        if (blkSz <= 0 || blkSz % 4 != 0) throw IOException("Invalid sparse block size")
        if (totalBlks < 0) throw IOException("Invalid sparse block count")
        return SparseHeader(
            blockSize = blkSz,
            totalBlocks = totalBlks,
            totalChunks = totalChunks,
            headerSize = fileHdrSz,
            chunkHeaderSize = chunkHdrSz,
        )
    }

    /**
     * Converts a sparse image stream to raw image bytes.
     * [input] must be positioned at the beginning of the sparse image (magic).
     * Returns the number of raw bytes written.
     */
    fun unsparse(
        input: InputStream,
        output: OutputStream,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
        shouldCancel: (() -> Boolean)? = null,
    ): Long {
        val headerBytes = ByteArray(HEADER_SIZE)
        readFully(input, headerBytes, 0, HEADER_SIZE)
        val header = parseHeader(headerBytes)

        // Skip any extra file header bytes.
        val remainingHeader = header.headerSize - HEADER_SIZE
        if (remainingHeader > 0) skipFully(input, remainingHeader.toLong())

        val totalRaw = header.rawSizeBytes
        var written: Long = 0
        val chunkHdr = ByteArray(CHUNK_HEADER_SIZE)
        val buffer = ByteArray(DEFAULT_BUFFER)

        for (i in 0 until header.totalChunks) {
            if (shouldCancel?.invoke() == true) throw IOException("Cancelled")
            readFully(input, chunkHdr, 0, CHUNK_HEADER_SIZE)
            val chunkType = readU16LE(chunkHdr, 0)
            // reserved1 at 2 ignored
            val chunkSzBlocks = readU32LE(chunkHdr, 4).toLong() and 0xFFFFFFFFL
            val totalSz = readU32LE(chunkHdr, 8).toLong() and 0xFFFFFFFFL

            val chunkDataBytes = totalSz - header.chunkHeaderSize
            if (chunkDataBytes < 0) throw IOException("Invalid sparse chunk size")
            val chunkRawBytes = chunkSzBlocks * header.blockSize.toLong()
            if (chunkRawBytes < 0) throw IOException("Invalid sparse chunk raw size")

            when (chunkType) {
                CHUNK_TYPE_RAW -> {
                    if (chunkDataBytes != chunkRawBytes) {
                        throw IOException("RAW chunk size mismatch")
                    }
                    var remaining = chunkRawBytes
                    while (remaining > 0) {
                        if (shouldCancel?.invoke() == true) throw IOException("Cancelled")
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val n = input.read(buffer, 0, toRead)
                        if (n < 0) throw EOFException("Unexpected EOF in RAW chunk")
                        output.write(buffer, 0, n)
                        written += n
                        remaining -= n
                        onProgress?.invoke(written, totalRaw)
                    }
                }
                CHUNK_TYPE_FILL -> {
                    if (chunkDataBytes != 4L) throw IOException("FILL chunk size mismatch")
                    val fillBytes = ByteArray(4)
                    readFully(input, fillBytes, 0, 4)
                    fillBuffer(buffer, fillBytes)
                    var remaining = chunkRawBytes
                    while (remaining > 0) {
                        if (shouldCancel?.invoke() == true) throw IOException("Cancelled")
                        val toWrite = minOf(buffer.size.toLong(), remaining).toInt()
                        output.write(buffer, 0, toWrite)
                        written += toWrite
                        remaining -= toWrite
                        onProgress?.invoke(written, totalRaw)
                    }
                }
                CHUNK_TYPE_DONT_CARE -> {
                    // No payload; write zeros to produce a valid raw image.
                    // Some sparse files may still carry payload bytes (rare) - skip them.
                    if (chunkDataBytes > 0) skipFully(input, chunkDataBytes)
                    java.util.Arrays.fill(buffer, 0.toByte())
                    var remaining = chunkRawBytes
                    while (remaining > 0) {
                        if (shouldCancel?.invoke() == true) throw IOException("Cancelled")
                        val toWrite = minOf(buffer.size.toLong(), remaining).toInt()
                        output.write(buffer, 0, toWrite)
                        written += toWrite
                        remaining -= toWrite
                        onProgress?.invoke(written, totalRaw)
                    }
                }
                CHUNK_TYPE_CRC32 -> {
                    if (chunkDataBytes > 0) skipFully(input, chunkDataBytes)
                    // CRC chunk doesn't contribute to raw output.
                }
                else -> throw IOException("Unknown sparse chunk type: 0x${chunkType.toString(16)}")
            }
        }

        if (written != totalRaw) {
            // Not fatal in all cases, but indicates mismatch; still return written.
        }
        onProgress?.invoke(written, totalRaw)
        return written
    }

    private fun fillBuffer(buffer: ByteArray, pattern: ByteArray) {
        var i = 0
        while (i < buffer.size) {
            val n = minOf(pattern.size, buffer.size - i)
            System.arraycopy(pattern, 0, buffer, i, n)
            i += n
        }
    }

    fun readU16LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun readU32LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int) {
        var pos = offset
        var remaining = length
        while (remaining > 0) {
            val n = input.read(buffer, pos, remaining)
            if (n < 0) throw EOFException("Unexpected EOF")
            pos += n
            remaining -= n
        }
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var remaining = bytes
        val scratch = ByteArray(minOf(DEFAULT_BUFFER.toLong(), remaining).toInt().coerceAtLeast(1))
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
                continue
            }
            val toRead = minOf(scratch.size.toLong(), remaining).toInt()
            val n = input.read(scratch, 0, toRead)
            if (n < 0) throw EOFException("Unexpected EOF while skipping")
            remaining -= n
        }
    }

    private const val DEFAULT_BUFFER = 128 * 1024
}
