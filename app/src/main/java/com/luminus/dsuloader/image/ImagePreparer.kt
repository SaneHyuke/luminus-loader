package com.luminus.dsuloader.image

import android.content.ContentResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipInputStream

data class PreparationProgress(
    val phase: Phase = Phase.IDLE,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long? = null,
    val percent: Int? = null,
    val bytesPerSecond: Long? = null,
    val message: String? = null,
) {
    enum class Phase { IDLE, PREPARING, DONE, ERROR, CANCELLED }
}

data class PreparedImage(
    val file: File,
    val rawSizeBytes: Long,
    val wasSparse: Boolean = false,
)

class ImagePreparer(private val resolver: ContentResolver) {
    private val _progress = MutableStateFlow(PreparationProgress())
    val progress: StateFlow<PreparationProgress> = _progress.asStateFlow()

    suspend fun prepare(
        image: GsiImage,
        destination: File,
        extractZipEntry: Boolean = false,
    ): PreparedImage = withContext(Dispatchers.IO) {
        val startedAt = System.nanoTime()
        var lastBytes = 0L
        var lastTime = startedAt

        fun emit(phase: PreparationProgress.Phase, bytesProcessed: Long, totalBytes: Long?, msg: String? = null) {
            val now = System.nanoTime()
            val elapsedNs = now - lastTime
            val speed = if (elapsedNs > 200_000_000L) {
                val deltaBytes = bytesProcessed - lastBytes
                val bps = (deltaBytes * 1_000_000_000L) / elapsedNs
                lastBytes = bytesProcessed
                lastTime = now
                bps
            } else null
            val percent = if (totalBytes != null && totalBytes > 0L) {
                ((bytesProcessed * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else null
            _progress.value = PreparationProgress(phase, bytesProcessed, totalBytes, percent, speed, msg)
        }

        try {
            emit(PreparationProgress.Phase.PREPARING, 0L, image.systemImageSizeBytes)
            destination.parentFile?.let { if (!it.exists()) it.mkdirs() }

            var wasSparse = false
            val rawSize: Long = when {
                image.container == GsiImage.Container.DSU_ARCHIVE && !extractZipEntry -> {
                    // Copy DSU package as-is.
                    copyStream(openSource(image), destination, sourceLength(image)) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                }
                image.container == GsiImage.Container.DSU_ARCHIVE && extractZipEntry -> {
                    val r = extractZipSystemImageToGzip(image, destination) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                    wasSparse = r.second
                    r.first
                }
                image.container == GsiImage.Container.ZIP_IMAGE -> {
                    val r = extractZipSystemImageToGzip(image, destination) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                    wasSparse = r.second
                    r.first
                }
                image.container == GsiImage.Container.GZIP_IMAGE -> {
                    // Decompress to inspect for sparse, then gzip back.
                    val r = streamDecompressedToGzip(
                        openDecompressed = { GZIPInputStream(openSource(image).buffered()) },
                        destination = destination,
                        knownTotal = image.systemImageSizeBytes,
                        onProgress = { bytes, total -> emit(PreparationProgress.Phase.PREPARING, bytes, total) },
                    )
                    wasSparse = r.second
                    r.first
                }
                image.container == GsiImage.Container.XZ_IMAGE -> {
                    val r = streamDecompressedToGzip(
                        openDecompressed = { XZInputStream(openSource(image).buffered()) },
                        destination = destination,
                        knownTotal = image.systemImageSizeBytes,
                        onProgress = { bytes, total -> emit(PreparationProgress.Phase.PREPARING, bytes, total) },
                    )
                    wasSparse = r.second
                    r.first
                }
                image.container == GsiImage.Container.RAW_IMAGE -> {
                    val r = streamRawLikeToGzip(openSource(image).buffered(), destination, image.systemImageSizeBytes ?: sourceLength(image)) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                    wasSparse = r.second
                    r.first
                }
                else -> error("Unsupported image container: ${image.container}")
            }

            val finalRawSize = if (rawSize > 0L) rawSize else (image.systemImageSizeBytes ?: 0L)
            _progress.value = PreparationProgress(
                phase = PreparationProgress.Phase.DONE,
                bytesProcessed = finalRawSize,
                totalBytes = finalRawSize,
                percent = 100,
                bytesPerSecond = null,
            )
            PreparedImage(destination, finalRawSize, wasSparse)
        } catch (ce: CancellationException) {
            runCatching { if (destination.exists()) destination.delete() }
            _progress.value = PreparationProgress(phase = PreparationProgress.Phase.CANCELLED, message = ce.message)
            throw ce
        } catch (t: Throwable) {
            runCatching { if (destination.exists()) destination.delete() }
            if (!currentCoroutineContext().isActive) {
                val cancel = CancellationException("Cancelled")
                _progress.value = PreparationProgress(phase = PreparationProgress.Phase.CANCELLED, message = cancel.message)
                throw cancel
            }
            _progress.value = PreparationProgress(phase = PreparationProgress.Phase.ERROR, message = t.message)
            throw t
        }
    }

    private suspend fun streamDecompressedToGzip(
        openDecompressed: () -> InputStream,
        destination: File,
        knownTotal: Long?,
        onProgress: (Long, Long?) -> Unit,
    ): Pair<Long, Boolean> {
        openDecompressed().use { input ->
            return streamRawLikeToGzip(input, destination, knownTotal, onProgress)
        }
    }

    /**
     * Reads a raw (or sparse) image stream, converts sparse->raw if needed, and writes gzipped output.
     * Returns (rawBytesWritten, wasSparse).
     */
    private suspend fun streamRawLikeToGzip(
        input: InputStream,
        destination: File,
        knownTotal: Long?,
        onProgress: (Long, Long?) -> Unit,
    ): Pair<Long, Boolean> {
        val prefix = ByteArray(SparseImage.HEADER_SIZE)
        val prefixRead = readUpTo(input, prefix)
        val combined: InputStream = SequenceInputStream(ByteArrayInputStream(prefix, 0, prefixRead), input)

        val isSparse = prefixRead >= 4 && SparseImage.isSparseMagic(prefix.copyOfRange(0, 4))
        if (isSparse) {
            if (prefixRead < SparseImage.HEADER_SIZE) {
                // Read remaining header bytes if needed
                val full = prefix.copyOf(SparseImage.HEADER_SIZE)
                var off = prefixRead
                while (off < full.size) {
                    val n = input.read(full, off, full.size - off)
                    if (n < 0) break
                    off += n
                }
                if (off < SparseImage.HEADER_SIZE) error("Truncated sparse header")
                // rebuild combined with full header
                val combinedFull: InputStream = SequenceInputStream(ByteArrayInputStream(full, 0, off), input)
                val header = SparseImage.parseHeader(full)
                val totalRaw = header.rawSizeBytes
                val ctx = currentCoroutineContext()
                var rawSize = 0L
                FileOutputStream(destination).buffered().use { output ->
                    GZIPOutputStream(output).use { gzip ->
                        var lastReport = 0L
                        rawSize = SparseImage.unsparse(
                            input = combinedFull,
                            output = gzip,
                            onProgress = { bytes, total ->
                                if (bytes - lastReport >= REPORT_EVERY_BYTES) {
                                    onProgress(bytes, total)
                                    lastReport = bytes
                                }
                            },
                            shouldCancel = { !ctx.isActive },
                        )
                    }
                }
                onProgress(rawSize, totalRaw)
                return rawSize to true
            }
            val header = SparseImage.parseHeader(prefix.copyOf(SparseImage.HEADER_SIZE))
            val totalRaw = header.rawSizeBytes
            val ctx = currentCoroutineContext()
            var rawSize = 0L
            FileOutputStream(destination).buffered().use { output ->
                GZIPOutputStream(output).use { gzip ->
                    var lastReport = 0L
                    rawSize = SparseImage.unsparse(
                        input = combined,
                        output = gzip,
                        onProgress = { bytes, total ->
                            if (bytes - lastReport >= REPORT_EVERY_BYTES) {
                                onProgress(bytes, total)
                                lastReport = bytes
                            }
                        },
                        shouldCancel = { !ctx.isActive },
                    )
                }
            }
            onProgress(rawSize, totalRaw)
            return rawSize to true
        }

        // Non-sparse: stream through to gzip
        var rawSize = 0L
        val total = knownTotal
        FileOutputStream(destination).buffered().use { output ->
            GZIPOutputStream(output).use { gzip ->
                val buffer = ByteArray(BUFFER_SIZE)
                var lastReport = 0L
                // write prefix first
                if (prefixRead > 0) {
                    gzip.write(prefix, 0, prefixRead)
                    rawSize += prefixRead.toLong()
                }
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = combined.read(buffer)
                    if (count < 0) break
                    rawSize += count.toLong()
                    gzip.write(buffer, 0, count)
                    if (rawSize - lastReport >= REPORT_EVERY_BYTES) {
                        onProgress(rawSize, total)
                        lastReport = rawSize
                    }
                }
            }
        }
        onProgress(rawSize, total ?: rawSize)
        return rawSize to false
    }

    private suspend fun extractZipSystemImageToGzip(
        image: GsiImage,
        destination: File,
        onProgress: (Long, Long?) -> Unit,
    ): Pair<Long, Boolean> {
        val targetName = image.zipSystemEntryName ?: "system.img"
        val total = image.systemImageSizeBytes
        val stream = resolver.openInputStream(image.source) ?: error("Unable to open image")
        ZipInputStream(stream.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name.startsWith('/') || name.split('/').any { it == ".." }) {
                    error("Unsafe ZIP entry")
                }
                if (!entry.isDirectory && name == targetName) {
                    val entryTotal = entry.size.takeIf { it > 0 } ?: total
                    // Don't close zip here; pass zip as the input (it will be positioned at entry data)
                    val result = streamRawLikeToGzip(zip, destination, entryTotal, onProgress)
                    zip.closeEntry()
                    return result
                }
                zip.closeEntry()
            }
        }
        error("System image entry not found in ZIP")
    }

    private suspend fun copyStream(
        input: InputStream,
        destination: File,
        total: Long?,
        onProgress: (Long, Long?) -> Unit,
    ): Long {
        var copied = 0L
        input.buffered().use { source ->
            FileOutputStream(destination).buffered().use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                var lastReport = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    copied += count.toLong()
                    output.write(buffer, 0, count)
                    if (copied - lastReport >= REPORT_EVERY_BYTES) {
                        onProgress(copied, total)
                        lastReport = copied
                    }
                }
            }
        }
        onProgress(copied, total ?: copied)
        return copied
    }

    private fun readUpTo(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n < 0) break
            offset += n
        }
        return offset
    }

    private fun openSource(image: GsiImage): InputStream =
        resolver.openInputStream(image.source) ?: error("Unable to open image")

    private fun sourceLength(image: GsiImage): Long? = try {
        resolver.openAssetFileDescriptor(image.source, "r")?.use { it.length.takeIf { l -> l > 0 } }
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val BUFFER_SIZE = 128 * 1024
        private const val REPORT_EVERY_BYTES = 1024 * 1024L
    }
}

/** Simple passthrough OutputStream that counts bytes. */
private class CountingOutputStream(
    private val delegate: OutputStream,
    private val onCount: (Long) -> Unit,
) : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(b: Int) {
        delegate.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        delegate.write(b, off, len)
        count += len
        onCount(count)
    }

    override fun flush() = delegate.flush()
    override fun close() = delegate.close()
}
