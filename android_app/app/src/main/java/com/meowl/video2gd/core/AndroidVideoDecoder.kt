package com.meowl.video2gd.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class AndroidVideoInfo(
    val uri: Uri,
    val displayName: String,
    val width: Int,
    val height: Int,
    val durationSec: Float,
    val fps: Float,
    val hasAudio: Boolean,
)

object AndroidVideoDecoder {

    fun queryDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "video.mp4" } ?: "video.mp4"
    }

    fun probeVideo(context: Context, uri: Uri): AndroidVideoInfo {
        val displayName = queryDisplayName(context, uri)
        val retriever = MediaMetadataRetriever()
        var w = 0
        var h = 0
        var durSec = 0f
        var fps = 30f
        var hasAudio = false

        try {
            retriever.setDataSource(context, uri)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                w = rawH
                h = rawW
            } else {
                w = rawW
                h = rawH
            }
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            durSec = durMs / 1000f
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()?.let {
                if (it > 0f) fps = it
            }
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        val f = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        if (f > 0f) fps = f
                    }
                    if ((w == 0 || h == 0) && fmt.containsKey(MediaFormat.KEY_WIDTH) && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        w = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { extractor.release() }
        }

        return AndroidVideoInfo(
            uri = uri,
            displayName = displayName,
            width = max(2, w),
            height = max(2, h),
            durationSec = max(0.1f, durSec),
            fps = fps.coerceIn(1f, 120f),
            hasAudio = hasAudio,
        )
    }

    fun extractFrames(
        context: Context,
        uri: Uri,
        targetW: Int,
        targetH: Int,
        fps: Float,
        startSec: Float,
        endSec: Float,
        fitMode: String,
        onProgress: (Float) -> Unit = {},
    ): List<ByteArray> {
        val clipDur = max(0.1f, endSec - startSec)
        val totalFrames = max(1, floor(clipDur * fps).toInt())
        val frames = ArrayList<ByteArray>(totalFrames)

        val retriever = MediaMetadataRetriever()
        val outBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pxBuf = IntArray(targetW * targetH)
        var lastRgb: ByteArray? = null

        try {
            retriever.setDataSource(context, uri)
            for (i in 0 until totalFrames) {
                val tUs = ((startSec + i.toFloat() / fps) * 1_000_000f).toLong().coerceAtLeast(0L)
                var bmp = retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

                if (bmp == null) {
                    val fallback = lastRgb ?: ByteArray(targetW * targetH * 3)
                    frames.add(fallback.copyOf())
                } else {
                    canvas.drawColor(Color.BLACK)
                    val sw = bmp.width.toFloat()
                    val sh = bmp.height.toFloat()
                    val tw = targetW.toFloat()
                    val th = targetH.toFloat()

                    val srcRect: Rect
                    val dstRect: RectF
                    when (fitMode) {
                        "cover" -> {
                            val scale = max(tw / sw, th / sh)
                            val cropW = tw / scale
                            val cropH = th / scale
                            val left = ((sw - cropW) * 0.5f).toInt().coerceIn(0, bmp.width - 1)
                            val top = ((sh - cropH) * 0.5f).toInt().coerceIn(0, bmp.height - 1)
                            val right = (left + cropW.toInt()).coerceIn(left + 1, bmp.width)
                            val bottom = (top + cropH.toInt()).coerceIn(top + 1, bmp.height)
                            srcRect = Rect(left, top, right, bottom)
                            dstRect = RectF(0f, 0f, tw, th)
                        }
                        "stretch" -> {
                            srcRect = Rect(0, 0, bmp.width, bmp.height)
                            dstRect = RectF(0f, 0f, tw, th)
                        }
                        else -> { // contain
                            val scale = min(tw / sw, th / sh)
                            val dw = sw * scale
                            val dh = sh * scale
                            val dx = (tw - dw) * 0.5f
                            val dy = (th - dh) * 0.5f
                            srcRect = Rect(0, 0, bmp.width, bmp.height)
                            dstRect = RectF(dx, dy, dx + dw, dy + dh)
                        }
                    }

                    canvas.drawBitmap(bmp, srcRect, dstRect, paint)
                    bmp.recycle()

                    outBmp.getPixels(pxBuf, 0, targetW, 0, 0, targetW, targetH)
                    val rgb = ByteArray(targetW * targetH * 3)
                    var outIdx = 0
                    for (px in pxBuf) {
                        rgb[outIdx++] = ((px ushr 16) and 0xFF).toByte()
                        rgb[outIdx++] = ((px ushr 8) and 0xFF).toByte()
                        rgb[outIdx++] = (px and 0xFF).toByte()
                    }
                    lastRgb = rgb
                    frames.add(rgb)
                }

                if (i == totalFrames - 1 || i % 8 == 0) {
                    onProgress((i + 1).toFloat() / totalFrames.toFloat())
                }
            }
        } finally {
            outBmp.recycle()
            runCatching { retriever.release() }
        }
        return frames
    }

    fun extractAudioMp3(
        context: Context,
        uri: Uri,
        startSec: Float,
        endSec: Float,
        onProgress: (Float) -> Unit = {},
    ): ByteArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrack < 0 || trackFormat == null) return ByteArray(0)

            extractor.selectTrack(audioTrack)
            val startUs = (startSec * 1_000_000f).toLong().coerceAtLeast(0L)
            val endUs = (endSec * 1_000_000f).toLong().coerceAtLeast(startUs + 100_000L)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val pcmBytes = ByteArrayOutputStream(262144)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTime = extractor.sampleTime
                        if (sampleSize < 0 || sampleTime > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                            val span = max(1L, endUs - startUs)
                            onProgress(((sampleTime - startUs).toFloat() / span.toFloat()).coerceIn(0f, 0.8f))
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && info.presentationTimeUs >= startUs - 50_000L) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            pcmBytes.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawPcm = pcmBytes.toByteArray()
            if (rawPcm.size < 4) return ByteArray(0)

            val shortBuf = java.nio.ByteBuffer.wrap(rawPcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val rawShorts = ShortArray(shortBuf.remaining())
            shortBuf.get(rawShorts)

            // Downmix >2 channels to stereo if surround audio
            val targetChannels = if (channels > 2) 2 else channels.coerceIn(1, 2)
            val pcm16 = if (channels <= 2) {
                rawShorts
            } else {
                val sampleCount = rawShorts.size / channels
                ShortArray(sampleCount * 2).also { out ->
                    for (i in 0 until sampleCount) {
                        out[i * 2] = rawShorts[i * channels]
                        out[i * 2 + 1] = rawShorts[i * channels + 1]
                    }
                }
            }

            onProgress(0.85f)
            val mp3 = PureMp3Encoder.encodePcm16ToMp3(pcm16, sampleRate, targetChannels, bitrateKbps = 128)
            onProgress(1f)
            return mp3
        } catch (_: Exception) {
            return ByteArray(0)
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
