package com.zachgrosser.memo

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.StatFs
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.abs

fun recordingStore(filesDir: File) = RecordingStore(filesDir, ::mediaDuration)

fun storageInfo(dir: File): StorageInfo {
    val stat = StatFs(dir.path)
    return StorageInfo(freeBytes = stat.availableBytes, totalBytes = stat.totalBytes)
}

fun mediaDuration(file: File): Long? = runCatching {
    MediaMetadataRetriever().use { retriever ->
        retriever.setDataSource(file.path)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    }
}.getOrNull()

interface AudioRecorder {
    fun start()
    fun pause()
    fun resume()
    fun amplitude(): Int
    fun stop(): Boolean
    fun release()
}

fun recorderFor(quality: Quality, file: File): AudioRecorder = when (quality) {
    Quality.Standard -> M4aRecorder(file)
    Quality.Lossless -> WavRecorder(file)
}

class M4aRecorder(private val file: File) : AudioRecorder {

    // Tools can't get a Context, so this uses the old constructor.
    @Suppress("DEPRECATION")
    private val recorder = MediaRecorder()
    private var started = false

    override fun start() {
        file.parentFile?.mkdirs()
        file.delete()
        recorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(44_100)
            setAudioEncodingBitRate(64_000)
            setOutputFile(file.path)
            prepare()
            start()
        }
        started = true
    }

    override fun pause() = recorder.pause()

    override fun resume() = recorder.resume()

    override fun amplitude(): Int = if (started) runCatching { recorder.maxAmplitude }.getOrDefault(0) else 0

    override fun stop(): Boolean {
        val ok = started && runCatching { recorder.stop() }.isSuccess
        started = false
        recorder.release()
        return ok
    }

    override fun release() {
        started = false
        recorder.release()
    }
}

// Reads the microphone with AudioRecord rather than LightAudioCapture, whose flow keeps
// only the newest buffer when the reader falls behind: a lossless file can't skip any.
class WavRecorder(private val file: File) : AudioRecorder {

    private var record: AudioRecord? = null
    private var writer: WavWriter? = null
    private var reader: Thread? = null
    private val peak = AtomicInteger(0)

    @Volatile private var running = false
    @Volatile private var paused = false

    @SuppressLint("MissingPermission")
    override fun start() {
        val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minBytes > 0) { "Unsupported audio format" }
        val newRecord = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBytes * 4, SAMPLE_RATE))
            .build()
        if (newRecord.state != AudioRecord.STATE_INITIALIZED) {
            newRecord.release()
            error("Microphone unavailable")
        }
        file.parentFile?.mkdirs()
        val newWriter = WavWriter(file, SAMPLE_RATE)
        try {
            newRecord.startRecording()
        } catch (e: Exception) {
            newRecord.release()
            newWriter.close()
            throw e
        }
        record = newRecord
        writer = newWriter
        running = true
        reader = thread(name = "WavRecorder") {
            val buffer = ShortArray(SAMPLE_RATE / 10)
            while (running) {
                val read = newRecord.read(buffer, 0, buffer.size)
                if (read <= 0 || paused) continue
                newWriter.write(buffer, read)
                var max = 0
                for (i in 0 until read) max = maxOf(max, abs(buffer[i].toInt()))
                peak.accumulateAndGet(max) { a, b -> maxOf(a, b) }
            }
        }
    }

    override fun pause() {
        paused = true
    }

    override fun resume() {
        paused = false
    }

    override fun amplitude(): Int = if (paused) 0 else peak.getAndSet(0).coerceAtMost(32767)

    override fun stop(): Boolean {
        running = false
        record?.let { runCatching { it.stop() } }
        reader?.join(1_000)
        record?.release()
        val bytes = writer?.let { runCatching { it.close() }; it.dataBytes } ?: 0
        record = null
        writer = null
        reader = null
        return bytes > 0
    }

    override fun release() {
        stop()
    }

    companion object {
        const val SAMPLE_RATE = 44_100
    }
}

class Player(file: File) {

    private val player = MediaPlayer().apply {
        setDataSource(file.path)
        prepare()
    }

    val durationMillis: Long get() = player.duration.toLong().coerceAtLeast(0)
    val positionMillis: Long get() = player.currentPosition.toLong()

    private var speed = 1f

    fun setOnCompletion(onComplete: () -> Unit) = player.setOnCompletionListener { onComplete() }

    fun play() {
        // Setting the speed while paused would start playback, so it's applied here.
        player.playbackParams = PlaybackParams().setSpeed(speed)
        player.start()
    }

    fun pause() {
        if (player.isPlaying) player.pause()
    }

    fun seekTo(millis: Long) = player.seekTo(millis.coerceIn(0, durationMillis), MediaPlayer.SEEK_CLOSEST)

    fun setSpeed(newSpeed: Float) {
        speed = newSpeed
        if (player.isPlaying) player.playbackParams = PlaybackParams().setSpeed(speed)
    }

    fun release() = player.release()
}
