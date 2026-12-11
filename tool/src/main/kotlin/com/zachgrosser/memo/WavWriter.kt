package com.zachgrosser.memo

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

// 16-bit mono PCM with a standard 44-byte header. The header's sizes are written by close().
class WavWriter(file: File, private val sampleRate: Int) {

    private val out = RandomAccessFile(file, "rw")
    private var bytes = ByteArray(0)

    var dataBytes = 0L
        private set

    init {
        out.setLength(0)
        out.write(header(0))
    }

    fun write(samples: ShortArray, count: Int = samples.size) {
        if (bytes.size < count * 2) bytes = ByteArray(count * 2)
        for (i in 0 until count) {
            val s = samples[i].toInt()
            bytes[i * 2] = s.toByte()
            bytes[i * 2 + 1] = (s shr 8).toByte()
        }
        out.write(bytes, 0, count * 2)
        dataBytes += count * 2
    }

    fun close() {
        out.seek(0)
        out.write(header(dataBytes))
        out.close()
    }

    private fun header(dataSize: Long): ByteArray {
        val h = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt((36 + dataSize).toInt())
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16)
        h.putShort(1) // PCM
        h.putShort(1) // mono
        h.putInt(sampleRate)
        h.putInt(sampleRate * 2) // bytes per second
        h.putShort(2) // bytes per frame
        h.putShort(16)
        h.put("data".toByteArray()).putInt(dataSize.toInt())
        return h.array()
    }

    companion object {
        const val HEADER_BYTES = 44
    }
}
