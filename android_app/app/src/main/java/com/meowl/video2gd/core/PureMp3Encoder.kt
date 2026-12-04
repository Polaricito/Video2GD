package com.meowl.video2gd.core

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.GetAudio
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM / Android MP3 encoder wrapping jump3r's internal LAME classes
 * without depending on desktop javax.sound.sampled APIs.
 */
object PureMp3Encoder {

    fun encodePcm16ToMp3(
        pcm16Interleaved: ShortArray,
        sampleRate: Int,
        channels: Int,
        bitrateKbps: Int = 128,
    ): ByteArray {
        if (pcm16Interleaved.isEmpty() || channels !in 1..2 || sampleRate <= 0) {
            return ByteArray(0)
        }

        val lame = Lame()
        val ga = GainAnalysis()
        val bs = BitStream()
        val presets = Presets()
        val qupvt = QuantizePVT()
        val qu = Quantize()
        val vbr = VBRTag()
        val ver = Version()
        val id3 = ID3Tag()
        val rv = Reservoir()
        val tak = Takehiro()
        val parse = Parse()
        val gaud = GetAudio()
        val mpg = MPGLib()
        val intf = Interface()
        val common = Common()

        lame.setModules(ga, bs, presets, qupvt, qu, vbr, ver, id3, mpg)
        bs.setModules(ga, mpg, ver, vbr)
        id3.setModules(bs, ver)
        presets.setModules(lame)
        qu.setModules(bs, rv, qupvt, tak)
        qupvt.setModules(tak, rv, lame.enc.psy)
        rv.setModules(bs)
        tak.setModules(qupvt)
        vbr.setModules(lame, bs, ver)
        gaud.setModules(parse, mpg)
        parse.setModules(ver, id3, presets)
        mpg.setModules(intf, common)
        intf.setModules(vbr, common)

        val gfp = lame.lame_init()
        id3.id3tag_init(gfp)
        gfp.num_channels = channels
        gfp.in_samplerate = sampleRate
        gfp.brate = bitrateKbps
        gfp.mode = if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
        gfp.quality = 5
        gfp.VBR = VbrMode.vbr_off
        gfp.bWriteVbrTag = false

        val initRc = lame.lame_init_params(gfp)
        check(initRc >= 0) { "LAME lame_init_params failed with code $initRc" }

        val totalSamplesPerChannel = pcm16Interleaved.size / channels
        val chunkSamples = 1152
        val leftInt = IntArray(chunkSamples)
        val rightInt = IntArray(chunkSamples)
        val mp3Buf = ByteArray(max(8192, (1.25 * chunkSamples + 7200).toInt()))
        val out = ByteArrayOutputStream(totalSamplesPerChannel / 4 + 4096)

        try {
            var offset = 0
            while (offset < totalSamplesPerChannel) {
                val n = min(chunkSamples, totalSamplesPerChannel - offset)
                if (channels == 1) {
                    for (i in 0 until n) {
                        val s = pcm16Interleaved[offset + i].toInt() shl 16
                        leftInt[i] = s
                        rightInt[i] = s
                    }
                } else {
                    var idx = offset * 2
                    for (i in 0 until n) {
                        leftInt[i] = pcm16Interleaved[idx++].toInt() shl 16
                        rightInt[i] = pcm16Interleaved[idx++].toInt() shl 16
                    }
                }
                val encoded = lame.lame_encode_buffer_int(gfp, leftInt, rightInt, n, mp3Buf, 0, mp3Buf.size)
                if (encoded > 0) {
                    out.write(mp3Buf, 0, encoded)
                }
                offset += n
            }
            val flushed = lame.lame_encode_flush(gfp, mp3Buf, 0, mp3Buf.size)
            if (flushed > 0) {
                out.write(mp3Buf, 0, flushed)
            }
        } finally {
            lame.lame_close(gfp)
        }

        return out.toByteArray()
    }
}
