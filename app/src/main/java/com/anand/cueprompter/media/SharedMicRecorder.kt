package com.anand.cueprompter.media

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Opens ONE AudioRecord mic stream (16 kHz mono PCM16) and fans each chunk out to:
 *  1) Offline Vosk speech recognition (via onPcmChunk)
 *  2) Optional AAC-LC .m4a file encoding (via MediaCodec + MediaMuxer) when recording video
 *
 * Uses a CountDownLatch on stopAudioRecordingAndAwait() so the .m4a file is guaranteed
 * to be flushed, finalized (moov atom written), and closed BEFORE muxVideoAndAudioToGallery runs.
 */
class SharedMicRecorder(
    private val onPcmChunk: (bytes: ByteArray, length: Int, rmsNormalized: Float) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val recordingAudio = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var pendingAudioFile: File? = null

    @Volatile
    private var encoderFinishLatch: CountDownLatch? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running.getAndSet(true)) return
        workerThread = Thread({
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_BYTES * 2)

            val record = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            }.onFailure {
                Log.e(TAG, "AudioRecord creation failed", it)
            }.getOrNull()

            if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                running.set(false)
                record?.release()
                encoderFinishLatch?.countDown()
                return@Thread
            }
            audioRecord = record
            val pcmBuf = ByteArray(CHUNK_BYTES)

            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var muxerTrack = -1
            var muxerStarted = false
            var totalSamplesWritten = 0L
            val bufferInfo = MediaCodec.BufferInfo()

            fun closeEncoder() {
                if (codec == null && muxer == null) {
                    encoderFinishLatch?.countDown()
                    return
                }
                Log.d(TAG, "Closing AAC encoder (samplesWritten=$totalSamplesWritten, muxerStarted=$muxerStarted)")
                runCatching {
                    codec?.let { activeCodec ->
                        val inIdx = activeCodec.dequeueInputBuffer(50_000)
                        if (inIdx >= 0) {
                            activeCodec.queueInputBuffer(
                                inIdx, 0, 0,
                                totalSamplesWritten * 1_000_000L / SAMPLE_RATE,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                        }
                        drainCodec(activeCodec, muxer, muxerTrack, muxerStarted, bufferInfo, endOfStream = true) { track, started ->
                            muxerTrack = track
                            muxerStarted = started
                        }
                    }
                }.onFailure { Log.e(TAG, "Error flushing AAC encoder", it) }

                runCatching { codec?.stop(); codec?.release() }
                    .onFailure { Log.e(TAG, "Error releasing codec", it) }
                runCatching { if (muxerStarted) muxer?.stop(); muxer?.release() }
                    .onFailure { Log.e(TAG, "Error stopping audio muxer", it) }

                val finishedFile = pendingAudioFile
                Log.d(TAG, "AAC encoder closed. File=${finishedFile?.name} size=${finishedFile?.length() ?: -1}")
                codec = null
                muxer = null
                muxerTrack = -1
                muxerStarted = false
                totalSamplesWritten = 0L
                encoderFinishLatch?.countDown()
            }

            try {
                record.startRecording()
                while (running.get()) {
                    val read = record.read(pcmBuf, 0, pcmBuf.size)
                    if (read <= 0) continue

                    if (recordingAudio.get() && codec == null) {
                        val targetFile = pendingAudioFile
                        if (targetFile != null) {
                            runCatching {
                                val fmt = MediaFormat.createAudioFormat(
                                    MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1
                                ).apply {
                                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                                    setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK_BYTES * 4)
                                }
                                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                                    configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                                    start()
                                }
                                muxer = MediaMuxer(targetFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                totalSamplesWritten = 0L
                                Log.d(TAG, "Started AAC encoder -> ${targetFile.absolutePath}")
                            }.onFailure {
                                Log.e(TAG, "Failed to start AAC encoder", it)
                                codec = null
                                muxer = null
                            }
                        }
                    } else if (!recordingAudio.get() && codec != null) {
                        closeEncoder()
                    }

                    val rms = computeRms(pcmBuf, read)
                    onPcmChunk(pcmBuf, read, rms)

                    codec?.let { activeCodec ->
                        val inIdx = activeCodec.dequeueInputBuffer(20_000)
                        if (inIdx >= 0) {
                            val inBuf = activeCodec.getInputBuffer(inIdx)
                            inBuf?.clear()
                            inBuf?.put(pcmBuf, 0, read)
                            val ptsUs = totalSamplesWritten * 1_000_000L / SAMPLE_RATE
                            activeCodec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                            totalSamplesWritten += (read / 2).toLong()
                        }
                        drainCodec(activeCodec, muxer, muxerTrack, muxerStarted, bufferInfo, endOfStream = false) { track, started ->
                            muxerTrack = track
                            muxerStarted = started
                        }
                    }
                }
            } finally {
                closeEncoder()
                runCatching { record.stop() }
                runCatching { record.release() }
                audioRecord = null
            }
        }, "CueSharedMicThread").apply { start() }
    }

    fun startAudioRecording(outputFile: File) {
        val prevLatch = encoderFinishLatch
        if (prevLatch != null && prevLatch.count > 0) {
            runCatching { prevLatch.await(1000L, TimeUnit.MILLISECONDS) }
        }
        pendingAudioFile = outputFile
        encoderFinishLatch = CountDownLatch(1)
        recordingAudio.set(true)
        if (!running.get()) start()
    }

    /**
     * Signals the encoder to stop and blocks until the .m4a file is completely finalized
     * and closed on disk (moov atom written).
     */
    fun stopAudioRecordingAndAwait(timeoutMs: Long = 2000L) {
        val latch = encoderFinishLatch
        recordingAudio.set(false)
        if (latch != null && running.get()) {
            runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
        }
    }

    fun stop() {
        val latch = encoderFinishLatch
        recordingAudio.set(false)
        running.set(false)
        runCatching { latch?.await(1500L, TimeUnit.MILLISECONDS) }
        runCatching { workerThread?.join(1500L) }
        workerThread = null
    }

    private fun drainCodec(
        codec: MediaCodec,
        muxer: MediaMuxer?,
        currentTrack: Int,
        currentlyStarted: Boolean,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onState: (track: Int, started: Boolean) -> Unit
    ) {
        var track = currentTrack
        var started = currentlyStarted
        var tries = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 20_000 else 0)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++tries > 40) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!started && muxer != null) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        started = true
                        onState(track, started)
                        Log.d(TAG, "Audio muxer started (track=$track, fmt=${codec.outputFormat})")
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0 && started && muxer != null &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(track, outBuf, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    private fun computeRms(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toDouble()
            sum += sample * sample
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sum / count) / 8000.0
        return rms.toFloat().coerceIn(0f, 1f)
    }

    companion object {
        private const val TAG = "CueAudio"
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = 2048

        data class MuxResult(val uri: Uri?, val hasAudio: Boolean, val error: String? = null)

        fun muxVideoAndAudioToGallery(
            context: Context,
            videoFile: File,
            audioFile: File,
            displayName: String
        ): MuxResult {
            val tempOut = File(context.cacheDir, "muxed_${System.currentTimeMillis()}.mp4")
            var videoExtractor: MediaExtractor? = null
            var audioExtractor: MediaExtractor? = null
            var muxer: MediaMuxer? = null
            return try {
                Log.d(TAG, "Muxing video=${videoFile.length()} bytes, audio=${audioFile.length()} bytes")
                videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }

                audioExtractor = if (audioFile.exists() && audioFile.length() > 128) {
                    runCatching {
                        MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                    }.onFailure {
                        Log.e(TAG, "Failed to open audio file for muxing", it)
                    }.getOrNull()
                } else {
                    Log.w(TAG, "Audio file missing or too small: exists=${audioFile.exists()} len=${audioFile.length()}")
                    null
                }

                muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                var videoTrackIn = -1
                for (i in 0 until videoExtractor.trackCount) {
                    val mime = videoExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        videoTrackIn = i
                        break
                    }
                }
                if (videoTrackIn < 0) {
                    return MuxResult(null, false, "No video track found")
                }
                videoExtractor.selectTrack(videoTrackIn)
                val videoTrackOut = muxer.addTrack(videoExtractor.getTrackFormat(videoTrackIn))

                var audioTrackOut = -1
                if (audioExtractor != null) {
                    for (i in 0 until audioExtractor.trackCount) {
                        val mime = audioExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                        if (mime.startsWith("audio/")) {
                            audioExtractor.selectTrack(i)
                            audioTrackOut = muxer.addTrack(audioExtractor.getTrackFormat(i))
                            break
                        }
                    }
                }

                muxer.start()
                val buf = ByteBuffer.allocate(1024 * 1024)
                val info = MediaCodec.BufferInfo()

                var firstVideoPts = -1L
                while (true) {
                    info.offset = 0
                    info.size = videoExtractor.readSampleData(buf, 0)
                    if (info.size < 0) break
                    val rawPts = videoExtractor.sampleTime
                    if (firstVideoPts < 0L) firstVideoPts = rawPts
                    info.presentationTimeUs = (rawPts - firstVideoPts).coerceAtLeast(0L)
                    info.flags = videoExtractor.sampleFlags
                    muxer.writeSampleData(videoTrackOut, buf, info)
                    videoExtractor.advance()
                }

                var audioSamplesMuxed = 0
                var firstAudioPts = -1L
                if (audioExtractor != null && audioTrackOut >= 0) {
                    while (true) {
                        info.offset = 0
                        info.size = audioExtractor.readSampleData(buf, 0)
                        if (info.size < 0) break
                        val rawPts = audioExtractor.sampleTime
                        if (firstAudioPts < 0L) firstAudioPts = rawPts
                        info.presentationTimeUs = (rawPts - firstAudioPts).coerceAtLeast(0L)
                        info.flags = audioExtractor.sampleFlags
                        muxer.writeSampleData(audioTrackOut, buf, info)
                        audioExtractor.advance()
                        audioSamplesMuxed++
                    }
                }

                muxer.stop()
                muxer.release()
                muxer = null
                Log.d(TAG, "Mux complete: audioSamplesMuxed=$audioSamplesMuxed")

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Cue")
                    }
                }
                val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val copied = runCatching {
                        val outStream = context.contentResolver.openOutputStream(uri)
                            ?: error("openOutputStream returned null")
                        outStream.use { out ->
                            tempOut.inputStream().use { inp -> inp.copyTo(out) }
                        }
                    }.isSuccess
                    if (!copied) {
                        runCatching { context.contentResolver.delete(uri, null, null) }
                        return MuxResult(null, false, "Failed to write video to gallery")
                    }
                }
                MuxResult(uri, hasAudio = audioSamplesMuxed > 0)
            } catch (e: Exception) {
                Log.e(TAG, "Mux failed", e)
                MuxResult(null, false, e.message)
            } finally {
                runCatching { videoExtractor?.release() }
                runCatching { audioExtractor?.release() }
                runCatching { muxer?.release() }
                tempOut.delete()
                videoFile.delete()
                audioFile.delete()
            }
        }
    }
}
