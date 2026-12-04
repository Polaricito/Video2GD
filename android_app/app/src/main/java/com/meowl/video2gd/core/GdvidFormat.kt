package com.meowl.video2gd.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

object GdvidConstants {
    val MAGIC = "GDVID001".toByteArray(Charsets.US_ASCII)
    const val VERSION = 1

    const val MODE_RUNTIME_RGB = 0
    const val MODE_VANILLA_RGB = 1
    const val MODE_VANILLA_RECTS = 2

    const val FLAG_HAS_AUDIO = 1 shl 0
    const val FLAG_RLE_RGB = 1 shl 1

    const val HEADER_SIZE = 32
}

data class RgbColor(val r: Int, val g: Int, val b: Int)

data class GdvidRect(
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val colorIdx: Int,
)

data class GdvidData(
    val mode: Int,
    val width: Int,
    val height: Int,
    val fps: Float,
    val pixelObjectId: Int = 211,
    val deltaThreshold: Int = 12,
    val name: String = "Video2GD",
    val audioMp3: ByteArray = ByteArray(0),
    val palette: List<RgbColor> = emptyList(),
    // Mode 0 & 1: N frames, each ByteArray is width * height * 3 RGB bytes
    val framesRgb: List<ByteArray> = emptyList(),
    // Mode 2: N frames of merged rectangles
    val framesRects: List<List<GdvidRect>> = emptyList(),
    val rleCompressed: Boolean = true,
) {
    val frameCount: Int
        get() = if (mode == GdvidConstants.MODE_VANILLA_RECTS) framesRects.size else framesRgb.size

    val durationSeconds: Float
        get() = if (fps > 0f) frameCount.toFloat() / fps else 0f
}

object GdvidCodec {

    fun encodeRgbRle(rgbBytes: ByteArray): ByteArray {
        val totalPixels = rgbBytes.size / 3
        if (totalPixels == 0) return ByteArray(0)
        val out = ByteArrayOutputStream(rgbBytes.size / 2 + 16)
        var i = 0
        while (i < totalPixels) {
            val base = i * 3
            val r0 = rgbBytes[base]
            val g0 = rgbBytes[base + 1]
            val b0 = rgbBytes[base + 2]

            var run = 1
            val maxRepeat = minOf(129, totalPixels - i)
            while (run < maxRepeat) {
                val p = (i + run) * 3
                if (rgbBytes[p] != r0 || rgbBytes[p + 1] != g0 || rgbBytes[p + 2] != b0) break
                run++
            }

            if (run >= 2) {
                out.write(128 + (run - 2))
                out.write(r0.toInt() and 0xFF)
                out.write(g0.toInt() and 0xFF)
                out.write(b0.toInt() and 0xFF)
                i += run
            } else {
                val litStart = i
                i++
                while (i < totalPixels && (i - litStart) < 128) {
                    if (i + 1 < totalPixels) {
                        val p1 = i * 3
                        val p2 = (i + 1) * 3
                        if (rgbBytes[p1] == rgbBytes[p2] &&
                            rgbBytes[p1 + 1] == rgbBytes[p2 + 1] &&
                            rgbBytes[p1 + 2] == rgbBytes[p2 + 2]
                        ) {
                            break
                        }
                    }
                    i++
                }
                val litLen = i - litStart
                out.write(litLen - 1)
                out.write(rgbBytes, litStart * 3, litLen * 3)
            }
        }
        return out.toByteArray()
    }

    fun decodeRgbRle(payload: ByteArray, width: Int, height: Int): ByteArray {
        val expectedBytes = width * height * 3
        val out = ByteArray(expectedBytes)
        var pos = 0
        var outPos = 0

        while (pos < payload.size) {
            val ctrl = payload[pos++].toInt() and 0xFF
            if (ctrl < 128) {
                val count = ctrl + 1
                val byteLen = count * 3
                require(pos + byteLen <= payload.size && outPos + byteLen <= expectedBytes) {
                    "Truncated or overflowing literal run in .gdvid RLE frame"
                }
                System.arraycopy(payload, pos, out, outPos, byteLen)
                pos += byteLen
                outPos += byteLen
            } else {
                val count = (ctrl - 128) + 2
                val byteLen = count * 3
                require(pos + 3 <= payload.size && outPos + byteLen <= expectedBytes) {
                    "Truncated or overflowing repeat run in .gdvid RLE frame"
                }
                val r = payload[pos++]
                val g = payload[pos++]
                val b = payload[pos++]
                for (k in 0 until count) {
                    out[outPos++] = r
                    out[outPos++] = g
                    out[outPos++] = b
                }
            }
        }

        require(outPos == expectedBytes) {
            "Decoded RLE pixel byte count mismatch: got $outPos, expected $expectedBytes"
        }
        return out
    }

    fun writeGdvidBytes(
        mode: Int,
        width: Int,
        height: Int,
        fps: Float,
        pixelObjectId: Int = 211,
        deltaThreshold: Int = 12,
        name: String = "Video2GD",
        audioMp3: ByteArray = ByteArray(0),
        palette: List<RgbColor> = emptyList(),
        framesRgb: List<ByteArray> = emptyList(),
        framesRects: List<List<GdvidRect>> = emptyList(),
        useRle: Boolean = true,
    ): ByteArray {
        require(mode in 0..2) { "Invalid .gdvid mode: $mode" }
        val isRects = (mode == GdvidConstants.MODE_VANILLA_RECTS)
        val frameCount = if (isRects) framesRects.size else framesRgb.size
        val paletteSize = if (isRects) palette.size else 0
        if (isRects) {
            require(paletteSize in 2..64) { "Palette size must be 2..64 for Vanilla Rects mode" }
        }

        val rleFlag = if (!isRects && useRle) GdvidConstants.FLAG_RLE_RGB else 0
        val audioFlag = if (audioMp3.isNotEmpty()) GdvidConstants.FLAG_HAS_AUDIO else 0
        val flags = audioFlag or rleFlag

        val rawName = name.toByteArray(Charsets.UTF_8)
        val nameBytes = if (rawName.size > 65535) rawName.copyOf(65535) else rawName

        val baos = ByteArrayOutputStream(65536)
        val hdr = ByteBuffer.allocate(GdvidConstants.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put(GdvidConstants.MAGIC)
        hdr.putShort(GdvidConstants.VERSION.toShort())
        hdr.put(mode.toByte())
        hdr.put(flags.toByte())
        hdr.putShort(width.toShort())
        hdr.putShort(height.toShort())
        hdr.putFloat(fps)
        hdr.putInt(frameCount)
        hdr.putShort(pixelObjectId.toShort())
        hdr.putShort(paletteSize.toShort())
        hdr.put(deltaThreshold.coerceIn(0, 255).toByte())
        hdr.put(0.toByte())
        hdr.put(0.toByte())
        hdr.put(0.toByte())
        baos.write(hdr.array())

        val le2 = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
        le2.putShort(nameBytes.size.toShort())
        baos.write(le2.array())
        baos.write(nameBytes)

        val le4 = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        le4.putInt(audioMp3.size)
        baos.write(le4.array())
        if (audioMp3.isNotEmpty()) {
            baos.write(audioMp3)
        }

        if (paletteSize > 0) {
            for (c in palette) {
                baos.write(c.r and 0xFF)
                baos.write(c.g and 0xFF)
                baos.write(c.b and 0xFF)
            }
        }

        if (isRects) {
            val rectBuf = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
            for (rects in framesRects) {
                le4.clear()
                le4.putInt(rects.size)
                baos.write(le4.array())
                for (r in rects) {
                    rectBuf.clear()
                    rectBuf.putShort(r.x.toShort())
                    rectBuf.putShort(r.y.toShort())
                    rectBuf.putShort(r.w.toShort())
                    rectBuf.putShort(r.h.toShort())
                    rectBuf.put(r.colorIdx.toByte())
                    baos.write(rectBuf.array())
                }
            }
        } else {
            for (frame in framesRgb) {
                if (useRle) {
                    val encoded = encodeRgbRle(frame)
                    le4.clear()
                    le4.putInt(encoded.size)
                    baos.write(le4.array())
                    baos.write(encoded)
                } else {
                    baos.write(frame)
                }
            }
        }
        return baos.toByteArray()
    }

    fun writeGdvidFile(
        outputFile: File,
        mode: Int,
        width: Int,
        height: Int,
        fps: Float,
        pixelObjectId: Int = 211,
        deltaThreshold: Int = 12,
        name: String = "Video2GD",
        audioMp3: ByteArray = ByteArray(0),
        palette: List<RgbColor> = emptyList(),
        framesRgb: List<ByteArray> = emptyList(),
        framesRects: List<List<GdvidRect>> = emptyList(),
        useRle: Boolean = true,
    ): Long {
        outputFile.parentFile?.mkdirs()
        val bytes = writeGdvidBytes(
            mode = mode,
            width = width,
            height = height,
            fps = fps,
            pixelObjectId = pixelObjectId,
            deltaThreshold = deltaThreshold,
            name = name,
            audioMp3 = audioMp3,
            palette = palette,
            framesRgb = framesRgb,
            framesRects = framesRects,
            useRle = useRle,
        )
        outputFile.writeBytes(bytes)
        return bytes.size.toLong()
    }

    fun readGdvid(file: File): GdvidData = readGdvid(file.readBytes())

    fun readGdvid(raw: ByteArray): GdvidData {
        require(raw.size >= GdvidConstants.HEADER_SIZE) {
            "File too small to be a valid .gdvid"
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(8)
        buf.get(magic)
        require(magic.contentEquals(GdvidConstants.MAGIC)) {
            "Invalid magic header (not GDVID001)"
        }

        val version = buf.short.toInt() and 0xFFFF
        require(version == GdvidConstants.VERSION) { "Unsupported .gdvid version: $version" }

        val mode = buf.get().toInt() and 0xFF
        val flags = buf.get().toInt() and 0xFF
        val width = buf.short.toInt() and 0xFFFF
        val height = buf.short.toInt() and 0xFFFF
        val fps = buf.float
        val frameCount = buf.int.toLong() and 0xFFFFFFFFL
        val pixelObjectId = buf.short.toInt() and 0xFFFF
        val paletteSize = buf.short.toInt() and 0xFFFF
        val deltaThreshold = buf.get().toInt() and 0xFF
        buf.get()
        buf.get()
        buf.get()

        val nameLen = buf.short.toInt() and 0xFFFF
        val nameBytes = ByteArray(nameLen)
        buf.get(nameBytes)
        val name = nameBytes.toString(Charsets.UTF_8)

        val audioLen = buf.int
        val audioMp3 = if (audioLen > 0) {
            ByteArray(audioLen).also { buf.get(it) }
        } else {
            ByteArray(0)
        }

        val palette = ArrayList<RgbColor>(paletteSize)
        for (i in 0 until paletteSize) {
            val r = buf.get().toInt() and 0xFF
            val g = buf.get().toInt() and 0xFF
            val b = buf.get().toInt() and 0xFF
            palette.add(RgbColor(r, g, b))
        }

        val useRle = (flags and GdvidConstants.FLAG_RLE_RGB) != 0

        if (mode == GdvidConstants.MODE_VANILLA_RECTS) {
            val framesRects = ArrayList<List<GdvidRect>>(frameCount.toInt())
            for (f in 0 until frameCount.toInt()) {
                val rectCount = buf.int
                val rects = ArrayList<GdvidRect>(rectCount)
                for (j in 0 until rectCount) {
                    val rx = buf.short.toInt() and 0xFFFF
                    val ry = buf.short.toInt() and 0xFFFF
                    val rw = buf.short.toInt() and 0xFFFF
                    val rh = buf.short.toInt() and 0xFFFF
                    val cIdx = buf.get().toInt() and 0xFF
                    rects.add(GdvidRect(rx, ry, rw, rh, cIdx))
                }
                framesRects.add(rects)
            }
            return GdvidData(
                mode = mode,
                width = width,
                height = height,
                fps = fps,
                pixelObjectId = pixelObjectId,
                deltaThreshold = deltaThreshold,
                name = name,
                audioMp3 = audioMp3,
                palette = palette,
                framesRects = framesRects,
                rleCompressed = false,
            )
        }

        val rawFrameSize = width * height * 3
        val framesRgb = ArrayList<ByteArray>(frameCount.toInt())
        for (i in 0 until frameCount.toInt()) {
            if (useRle) {
                val byteLen = buf.int
                val payload = ByteArray(byteLen)
                buf.get(payload)
                framesRgb.add(decodeRgbRle(payload, width, height))
            } else {
                val frame = ByteArray(rawFrameSize)
                buf.get(frame)
                framesRgb.add(frame)
            }
        }
        return GdvidData(
            mode = mode,
            width = width,
            height = height,
            fps = fps,
            pixelObjectId = pixelObjectId,
            deltaThreshold = deltaThreshold,
            name = name,
            audioMp3 = audioMp3,
            palette = palette,
            framesRgb = framesRgb,
            rleCompressed = useRle,
        )
    }
}
