package com.zachgrosser.memo

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class WavWriterTest {

    private val dir: File = Files.createTempDirectory("wav").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun writesAStandardHeaderAndLittleEndianSamples() {
        val file = File(dir, "a.wav")
        val writer = WavWriter(file, 44_100)
        writer.write(shortArrayOf(1, -2, 0x1234))
        writer.write(shortArrayOf(7, 8, 9), count = 1)
        writer.close()

        val bytes = file.readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44 + 8, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(36 + 8, b.getInt(4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertEquals("fmt ", String(bytes, 12, 4))
        assertEquals(1, b.getShort(20).toInt())
        assertEquals(1, b.getShort(22).toInt())
        assertEquals(44_100, b.getInt(24))
        assertEquals(88_200, b.getInt(28))
        assertEquals(16, b.getShort(34).toInt())
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(8, b.getInt(40))
        assertEquals(listOf<Short>(1, -2, 0x1234, 7), (0 until 4).map { b.getShort(44 + it * 2) })
    }

    @Test
    fun emptyRecordingHasAnEmptyDataChunk() {
        val file = File(dir, "b.wav")
        val writer = WavWriter(file, 44_100)
        writer.close()
        assertEquals(0L, writer.dataBytes)
        assertEquals(44, file.length().toInt())
    }
}
