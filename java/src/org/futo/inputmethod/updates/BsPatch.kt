package org.futo.inputmethod.updates

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import kotlin.math.min

/**
 * Applies a standard BSDIFF40 binary delta patch to [oldFile], writing the reconstructed
 * target binary to [outFile] using bounded streaming buffers.
 */
object BsPatch {
    private val MAGIC = "BSDIFF40".toByteArray(Charsets.US_ASCII)
    private const val HEADER_SIZE = 32
    private const val CHUNK_SIZE = 64 * 1024

    fun apply(oldFile: File, patchFile: File, outFile: File) {
        val header = ByteArray(HEADER_SIZE)
        FileInputStream(patchFile).use { fis ->
            readFully(fis, header)
        }
        for (i in MAGIC.indices) {
            if (header[i] != MAGIC[i]) {
                throw IOException("Invalid bsdiff header")
            }
        }

        val ctrlLen = decodeOfft(header, 8)
        val diffLen = decodeOfft(header, 16)
        val newSize = decodeOfft(header, 24)
        if (ctrlLen < 0 || diffLen < 0 || newSize < 0) {
            throw IOException("Corrupt bsdiff header lengths")
        }

        val diffOffset = HEADER_SIZE.toLong() + ctrlLen
        val extraOffset = diffOffset + diffLen

        RandomAccessFile(oldFile, "r").use { oldRaf ->
            val oldSize = oldRaf.length()
            openBzip2At(patchFile, HEADER_SIZE.toLong()).use { ctrlStream ->
                openBzip2At(patchFile, diffOffset).use { diffStream ->
                    openBzip2At(patchFile, extraOffset).use { extraStream ->
                        BufferedOutputStream(FileOutputStream(outFile), CHUNK_SIZE).use { out ->
                            val ctrlBuf = ByteArray(24)
                            val diffBuf = ByteArray(CHUNK_SIZE)
                            val oldBuf = ByteArray(CHUNK_SIZE)
                            val extraBuf = ByteArray(CHUNK_SIZE)

                            var oldPos = 0L
                            var newPos = 0L

                            while (newPos < newSize) {
                                readFully(ctrlStream, ctrlBuf)
                                val addLen = decodeOfft(ctrlBuf, 0)
                                val copyLen = decodeOfft(ctrlBuf, 8)
                                val seekOffset = decodeOfft(ctrlBuf, 16)

                                if (addLen < 0 || copyLen < 0 || newPos + addLen > newSize) {
                                    throw IOException("Corrupt bsdiff control block")
                                }

                                var remainingAdd = addLen
                                while (remainingAdd > 0) {
                                    val toRead = min(remainingAdd, CHUNK_SIZE.toLong()).toInt()
                                    readFully(diffStream, diffBuf, toRead)
                                    val availableOld = if (oldPos in 0 until oldSize) {
                                        min(toRead.toLong(), oldSize - oldPos).toInt()
                                    } else {
                                        0
                                    }
                                    if (availableOld > 0) {
                                        oldRaf.seek(oldPos)
                                        oldRaf.readFully(oldBuf, 0, availableOld)
                                    }
                                    for (i in 0 until toRead) {
                                        val oldByte = if (i < availableOld) oldBuf[i].toInt() else 0
                                        diffBuf[i] = ((diffBuf[i].toInt() + oldByte) and 0xFF).toByte()
                                    }
                                    out.write(diffBuf, 0, toRead)
                                    oldPos += toRead
                                    newPos += toRead
                                    remainingAdd -= toRead
                                }

                                if (newPos + copyLen > newSize) {
                                    throw IOException("Corrupt bsdiff extra length")
                                }
                                var remainingCopy = copyLen
                                while (remainingCopy > 0) {
                                    val toRead = min(remainingCopy, CHUNK_SIZE.toLong()).toInt()
                                    readFully(extraStream, extraBuf, toRead)
                                    out.write(extraBuf, 0, toRead)
                                    newPos += toRead
                                    remainingCopy -= toRead
                                }

                                oldPos += seekOffset
                            }
                        }
                    }
                }
            }
        }
    }

    private fun openBzip2At(file: File, offset: Long): BZip2CompressorInputStream {
        val fis = FileInputStream(file)
        try {
            skipFully(fis, offset)
            return BZip2CompressorInputStream(BufferedInputStream(fis, CHUNK_SIZE))
        } catch (t: Throwable) {
            fis.close()
            throw t
        }
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = stream.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (stream.read() < 0) throw IOException("Unexpected EOF skipping patch stream")
                remaining--
            }
        }
    }

    private fun readFully(stream: InputStream, buffer: ByteArray, length: Int = buffer.size) {
        var offset = 0
        while (offset < length) {
            val read = stream.read(buffer, offset, length - offset)
            if (read < 0) throw IOException("Unexpected EOF reading patch stream")
            offset += read
        }
    }

    /** Decodes a bsdiff 64-bit sign-magnitude little-endian integer. */
    private fun decodeOfft(buf: ByteArray, offset: Int): Long {
        var y = (buf[offset + 7].toInt() and 0x7F).toLong()
        for (i in 6 downTo 0) {
            y = (y shl 8) or (buf[offset + i].toInt() and 0xFF).toLong()
        }
        return if ((buf[offset + 7].toInt() and 0x80) != 0) -y else y
    }
}
