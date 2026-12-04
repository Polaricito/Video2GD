package com.meowl.video2gd.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class GdvidAndMp3Test {

    @Test
    fun testRleRoundtrip() {
        val w = 32
        val h = 18
        val frame = ByteArray(w * h * 3)
        for (y in 2 until 8) {
            for (x in 4 until 20) {
                val base = (y * w + x) * 3
                frame[base] = 255.toByte()
                frame[base + 1] = 100.toByte()
                frame[base + 2] = 50.toByte()
            }
        }
        val encoded = GdvidCodec.encodeRgbRle(frame)
        val decoded = GdvidCodec.decodeRgbRle(encoded, w, h)
        assertArrayEquals(frame, decoded)
    }

    @Test
    fun testGdvidRuntimeAndVanillaRgbRoundtrip() {
        val w = 16
        val h = 9
        val frames = List(3) { f ->
            ByteArray(w * h * 3).also { buf ->
                for (p in 0 until w * h) {
                    buf[p * 3] = ((p + f * 17) and 0xFF).toByte()
                    buf[p * 3 + 1] = ((p * 2) and 0xFF).toByte()
                    buf[p * 3 + 2] = 99.toByte()
                }
            }
        }
        val fakeAudio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)

        val bytes = GdvidCodec.writeGdvidBytes(
            mode = GdvidConstants.MODE_RUNTIME_RGB,
            width = w,
            height = h,
            fps = 24f,
            pixelObjectId = 211,
            deltaThreshold = 12,
            name = "Android Test",
            audioMp3 = fakeAudio,
            framesRgb = frames,
            useRle = true,
        )

        val loaded = GdvidCodec.readGdvid(bytes)
        assertEquals(GdvidConstants.MODE_RUNTIME_RGB, loaded.mode)
        assertEquals(w, loaded.width)
        assertEquals(h, loaded.height)
        assertEquals(24f, loaded.fps, 0.001f)
        assertEquals(3, loaded.frameCount)
        assertEquals("Android Test", loaded.name)
        assertArrayEquals(fakeAudio, loaded.audioMp3)
        for (i in frames.indices) {
            assertArrayEquals(frames[i], loaded.framesRgb[i])
        }

        assertNull(GdvidProcessor.validateModeLimits(GdvidConstants.MODE_RUNTIME_RGB, 128, 72, 200, true))
        assertTrue(GdvidProcessor.validateModeLimits(GdvidConstants.MODE_VANILLA_RGB, 40, 30, 100, true) != null)
    }

    @Test
    fun testGreedyMeshingAndVanillaRectsRoundtrip() {
        val w = 30
        val h = 20
        val frame = ByteArray(w * h * 3) { 255.toByte() }
        for (y in 5 until 10) {
            for (x in 5 until 15) {
                val b = (y * w + x) * 3
                frame[b] = 0; frame[b + 1] = 0; frame[b + 2] = 0
            }
        }
        val greedy = GdvidProcessor.buildGreedyFrames(
            framesRgb = listOf(frame),
            width = w,
            height = h,
            paletteSize = 2,
            bwMode = true,
            dither = false,
            skipBg = true,
        )
        assertEquals(2, greedy.palette.size)
        assertEquals(2, greedy.framesRects[0].size)

        val raw = GdvidCodec.writeGdvidBytes(
            mode = GdvidConstants.MODE_VANILLA_RECTS,
            width = w,
            height = h,
            fps = 15f,
            name = "BadApple",
            palette = greedy.palette,
            framesRects = greedy.framesRects,
        )
        val loaded = GdvidCodec.readGdvid(raw)
        assertEquals(GdvidConstants.MODE_VANILLA_RECTS, loaded.mode)
        val recon = GdvidProcessor.reconstructRectsFrame(loaded.framesRects[0], loaded.palette, w, h)
        assertArrayEquals(frame, recon)
    }

    @Test
    fun testPureMp3EncoderProducesValidMp3Header() {
        val sampleRate = 44100
        val channels = 2
        val seconds = 1
        val pcm = ShortArray(sampleRate * channels * seconds)
        for (i in 0 until sampleRate * seconds) {
            val s = (sin(2.0 * PI * 440.0 * i / sampleRate) * 16000.0).toInt().toShort()
            pcm[i * 2] = s
            pcm[i * 2 + 1] = s
        }
        val mp3 = PureMp3Encoder.encodePcm16ToMp3(pcm, sampleRate, channels, 128)
        assertTrue("MP3 output should not be empty", mp3.size > 1000)

        var foundSync = false
        for (i in 0 until mp3.size - 1) {
            val b0 = mp3[i].toInt() and 0xFF
            val b1 = mp3[i + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                foundSync = true
                break
            }
        }
        assertTrue("MP3 output must contain a valid MPEG frame sync header", foundSync)
    }
}
