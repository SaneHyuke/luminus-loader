package com.luminus.dsuloader.image

import android.content.ContentResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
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

            val rawSize: Long = when {
                image.container == GsiImage.Container.DSU_ARCHIVE && !extractZipEntry -> {
                    // Copy DSU package as-is.
                    copyStream(openSource(image), destination, sourceLength(image), startedAt) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                }
                image.container == GsiImage.Container.DSU_ARCHIVE && extractZipEntry -> {
                    extractZipSystemImage(image, destination, startedAt) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                }
                image.container == GsiImage.Container.ZIP_IMAGE -> {
                    extractZipSystemImage(image, destination, startedAt) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                }
                image.container == GsiImage.Container.GZIP_IMAGE -> {
                    // Already gzipped for DSU; copy through while counting compressed bytes.
                    copyStream(openSource(image), destination, sourceLength(image), startedAt) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                    image.systemImageSizeBytes ?: -1L
                }
                image.container == GsiImage.Container.XZ_IMAGE -> {
                    streamDecompressToGzip(
                        openSource = { XZInputStream(openSource(image).buffered()) },
                        destination = destination,
                        totalBytes = image.systemImageSizeBytes,
                        onProgress = { bytes, total -> emit(PreparationProgress.Phase.PREPARING, bytes, total) },
                    )
                }
                image.container == GsiImage.Container.RAW_IMAGE -> {
                    streamRawToGzip(image, destination) { bytes, total ->
                        emit(PreparationProgress.Phase.PREPARING, bytes, total)
                    }
                }
                else -> error("Unsupported image container: ${image.container}")
            }

            val finalRawSize = if (rawSize > 0L) rawSize else (image.systemImageSizeBytes ?: 0L)
            val done = PreparationProgress(
                phase = PreparationProgress.Phase.DONE,
                bytesProcessed = finalRawSize,
                totalBytes = finalRawSize,
                percent = 100,
                bytesPerSecond = null,
            )
            _progress.value = done
            PreparedImage(destination, finalRawSize)
        } catch (ce: CancellationException) {
            runCatching { if (destination.exists()) destination.delete() }
            _progress.value = PreparationProgress(phase = PreparationProgress.Phase.CANCELLED, message = ce.message)
            throw ce
        } catch (t: Throwable) {
            runCatching { if (destination.exists()) destination.delete() }
            _progress.value = PreparationProgress(phase = PreparationProgress.Phase.ERROR, message = t.message)
            throw t
        }
    }

    private suspend fun streamRawToGzip(
        image: GsiImage,
        destination: File,
        onProgress: suspend (Long, Long?) -> Unit,
    ): Long {
        val total = image.systemImageSizeBytes ?: sourceLength(image)
        var rawSize = 0L
        openSource(image).buffered().use { input ->
            FileOutputStream(destination).buffered().use { output ->
                GZIPOutputStream(output).use { gzip ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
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
        }
        onProgress(rawSize, total ?: rawSize)
        return rawSize
    }

    private suspend fun streamDecompressToGzip(
        openSource: () -> InputStream,
        destination: File,
        totalBytes: Long?,
        onProgress: suspend (Long, Long?) -> Unit,
    ): Long {
        var rawSize = 0L
        openSource().use { input ->
            FileOutputStream(destination).buffered().use { output ->
                GZIPOutputStream(output).use { gzip ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        rawSize += count.toLong()
                        gzip.write(buffer, 0, count)
                        if (rawSize - lastReport >= REPORT_EVERY_BYTES) {
                            onProgress(rawSize, totalBytes)
                            lastReport = rawSize
                        }
                    }
                }
            }
        }
        onProgress(rawSize, totalBytes ?: rawSize)
        return rawSize
    }

    private suspend fun extractZipSystemImage(
        image: GsiImage,
        destination: File,
        startedAt: Long,
        onProgress: suspend (Long, Long?) -> Unit,
    ): Long {
        val targetName = image.zipSystemEntryName ?: "system.img"
        val total = image.systemImageSizeBytes
        var rawSize = 0L
        var found = false
        val stream = resolver.openInputStream(image.source) ?: error("Unable to open image")
        ZipInputStream(stream.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name.startsWith('/') || name.split('/').any { it == ".." }) {
                    error("Unsafe ZIP entry")
                }
                if (!entry.isDirectory && name == targetName) {
                    found = true
                    val entryTotal = entry.size.takeIf { it > 0 } ?: total
                    FileOutputStream(destination).buffered().use { output ->
                        GZIPOutputStream(output).use { gzip ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            var lastReport = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = zip.read(buffer)
                                if (count < 0) break
                                rawSize += count.toLong()
                                gzip.write(buffer, 0, count)
                                if (rawSize - lastReport >= REPORT_EVERY_BYTES) {
                                    onProgress(rawSize, entryTotal)
                                    lastReport = rawSize
                                }
                            }
                        }
                    }
                    onProgress(rawSize, entryTotal ?: rawSize)
                    zip.closeEntry()
                    break
                }
                zip.closeEntry()
            }
        }
        if (!found) error("System image entry not found in ZIP")
        return rawSize
    }

    private suspend fun copyStream(
        input: InputStream,
        destination: File,
        total: Long?,
        startedAt: Long,
        onProgress: suspend (Long, Long?) -> Unit,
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

data class PreparedImage(val file: File, val rawSizeBytes: Long)
