package org.futo.inputmethod.updates

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class BsPatchTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun applyReconstructsTargetFromBsdiff40Patch() {
        val oldBytes = "Hello Tanglish Keyboard v1! Shared suffix content.".toByteArray(Charsets.UTF_8)
        val expectedNewBytes = "Hello Tanglish Keyboard v2!! Shared suffix content + extra.".toByteArray(Charsets.UTF_8)

        // Build a valid BSDIFF40 patch:
        // Block 1: add 25 bytes ("Hello Tanglish Keyboard v" -> exact diff 0, then '2'-'1'=1), copy 1 byte ('!'), seek +1
        // Actually simplest valid patch: add = 0, copy = expectedNewBytes.size into extra stream.
        // Plus test diff stream: add = oldBytes.size, diff[i] = expected[i] - old[i], copy remaining extra bytes.
        val addLen = oldBytes.size
        val copyLen = expectedNewBytes.size - oldBytes.size

        val ctrlBytes = ByteArrayOutputStream().apply {
            write(encodeOfft(addLen.toLong()))
            write(encodeOfft(copyLen.toLong()))
            write(encodeOfft(0L))
        }.toByteArray()

        val diffRaw = ByteArray(addLen) { i ->
            ((expectedNewBytes[i].toInt() - oldBytes[i].toInt()) and 0xFF).toByte()
        }
        val extraRaw = expectedNewBytes.copyOfRange(addLen, expectedNewBytes.size)

        val ctrlBz2 = bzip2(ctrlBytes)
        val diffBz2 = bzip2(diffRaw)
        val extraBz2 = bzip2(extraRaw)

        val patchBytes = ByteArrayOutputStream().apply {
            write("BSDIFF40".toByteArray(Charsets.US_ASCII))
            write(encodeOfft(ctrlBz2.size.toLong()))
            write(encodeOfft(diffBz2.size.toLong()))
            write(encodeOfft(expectedNewBytes.size.toLong()))
            write(ctrlBz2)
            write(diffBz2)
            write(extraBz2)
        }.toByteArray()

        val oldFile = File(tempFolder.root, "old.apk").apply { writeBytes(oldBytes) }
        val patchFile = File(tempFolder.root, "update.bsdiff").apply { writeBytes(patchBytes) }
        val outFile = File(tempFolder.root, "new.apk")

        BsPatch.apply(oldFile, patchFile, outFile)

        assertArrayEquals(expectedNewBytes, outFile.readBytes())
    }

    private fun bzip2(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        BZip2CompressorOutputStream(baos).use { it.write(data) }
        return baos.toByteArray()
    }

    private fun encodeOfft(value: Long): ByteArray {
        val out = ByteArray(8)
        var y = if (value < 0) -value else value
        for (i in 0..7) {
            out[i] = (y and 0xFF).toByte()
            y = y ushr 8
        }
        if (value < 0) {
            out[7] = (out[7].toInt() or 0x80).toByte()
        }
        return out
    }
}
