package com.meowl.video2gd.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val MAX_VANILLA_RGB_PIXELS = 950
const val MAX_VANILLA_RECT_FRAMES = 9000

data class EstimateReport(
    val mode: Int,
    val screenObjects: Int,
    val triggerObjects: Int,
    val totalObjects: Int,
    val colorChannelsUsed: Int,
    val groupIdsUsed: Int,
    val estimatedGdvidKb: Float,
    val severity: String, // "green", "yellow", "red"
    val statusLabel: String,
)

data class GreedyBuildResult(
    val palette: List<RgbColor>,
    val framesRects: List<List<GdvidRect>>,
    val bgIdx: Int?,
)

object GdvidProcessor {

    fun validateModeLimits(
        mode: Int,
        width: Int,
        height: Int,
        frameCount: Int,
        isEn: Boolean,
    ): String? {
        if (mode == GdvidConstants.MODE_VANILLA_RGB && width * height > MAX_VANILLA_RGB_PIXELS) {
            return if (isEn) {
                "Vanilla RGB uses 1 Color Channel per pixel (max $MAX_VANILLA_RGB_PIXELS). ${width}×$height = ${width * height} pixels exceeds GD's 999 channel limit."
            } else {
                "Vanilla RGB usa 1 Color Channel por píxel (máx. $MAX_VANILLA_RGB_PIXELS). ${width}×$height = ${width * height} píxeles excede el límite de 999 canales de GD."
            }
        }
        if (mode == GdvidConstants.MODE_VANILLA_RECTS && frameCount > MAX_VANILLA_RECT_FRAMES) {
            return if (isEn) {
                "Vanilla Rectangles uses 1 Group ID per frame (max $MAX_VANILLA_RECT_FRAMES). $frameCount frames exceed GD's group limit."
            } else {
                "Vanilla Rectángulos usa 1 Group ID por fotograma (máx. $MAX_VANILLA_RECT_FRAMES). $frameCount fotogramas exceden el límite de grupos de GD."
            }
        }
        if (mode == GdvidConstants.MODE_RUNTIME_RGB && width * height > 36864) {
            return if (isEn) {
                "Resolution too high (>256×144) exceeds the recommended maximum (36,864 pixels)."
            } else {
                "Resolución extremadamente alta (>256×144) excede el máximo recomendado (36,864 píxeles)."
            }
        }
        return null
    }

    fun countDeltaTriggers(
        framesRgb: List<ByteArray>,
        width: Int,
        height: Int,
        threshold: Int,
    ): Int {
        if (framesRgb.isEmpty()) return 0
        val totalPixels = width * height
        var triggers = totalPixels
        if (framesRgb.size <= 1) return triggers

        val lastSent = framesRgb[0].copyOf()
        val thr = max(0, threshold)
        for (f in 1 until framesRgb.size) {
            val cur = framesRgb[f]
            for (p in 0 until totalPixels) {
                val base = p * 3
                val r = cur[base].toInt() and 0xFF
                val g = cur[base + 1].toInt() and 0xFF
                val b = cur[base + 2].toInt() and 0xFF
                val lr = lastSent[base].toInt() and 0xFF
                val lg = lastSent[base + 1].toInt() and 0xFF
                val lb = lastSent[base + 2].toInt() and 0xFF
                val maxDiff = max(abs(r - lr), max(abs(g - lg), abs(b - lb)))
                val emit = if (thr <= 0) maxDiff > 0 else maxDiff >= thr
                if (emit) {
                    triggers++
                    lastSent[base] = cur[base]
                    lastSent[base + 1] = cur[base + 1]
                    lastSent[base + 2] = cur[base + 2]
                }
            }
        }
        return triggers
    }

    private data class ColorBox(val colors: List<Int>) {
        var rMin = 255; var rMax = 0
        var gMin = 255; var gMax = 0
        var bMin = 255; var bMax = 0

        init {
            for (c in colors) {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (r < rMin) rMin = r; if (r > rMax) rMax = r
                if (g < gMin) gMin = g; if (g > gMax) gMax = g
                if (b < bMin) bMin = b; if (b > bMax) bMax = b
            }
        }

        val maxRange: Int
            get() = max(rMax - rMin, max(gMax - gMin, bMax - bMin))

        fun split(): Pair<ColorBox, ColorBox> {
            val rSpan = rMax - rMin
            val gSpan = gMax - gMin
            val bSpan = bMax - bMin
            val sorted = when {
                rSpan >= gSpan && rSpan >= bSpan -> colors.sortedBy { (it ushr 16) and 0xFF }
                gSpan >= bSpan -> colors.sortedBy { (it ushr 8) and 0xFF }
                else -> colors.sortedBy { it and 0xFF }
            }
            val mid = (sorted.size / 2).coerceIn(1, sorted.size - 1)
            return ColorBox(sorted.subList(0, mid)) to ColorBox(sorted.subList(mid, sorted.size))
        }

        fun average(): RgbColor {
            var sr = 0L; var sg = 0L; var sb = 0L
            for (c in colors) {
                sr += (c ushr 16) and 0xFF
                sg += (c ushr 8) and 0xFF
                sb += c and 0xFF
            }
            val n = max(1, colors.size)
            return RgbColor((sr / n).toInt(), (sg / n).toInt(), (sb / n).toInt())
        }
    }

    fun quantizeFramesPalette(
        framesRgb: List<ByteArray>,
        width: Int,
        height: Int,
        paletteSize: Int = 8,
        bwMode: Boolean = false,
        dither: Boolean = false,
    ): Pair<List<ByteArray>, List<RgbColor>> {
        val totalPixels = width * height
        if (bwMode) {
            val palette = listOf(RgbColor(0, 0, 0), RgbColor(255, 255, 255))
            val bayer = arrayOf(
                floatArrayOf(0.25f * 255f, 0.75f * 255f),
                floatArrayOf(0.95f * 255f, 0.45f * 255f),
            )
            val indexed = framesRgb.map { frame ->
                val out = ByteArray(totalPixels)
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val idx = y * width + x
                        val base = idx * 3
                        val r = frame[base].toInt() and 0xFF
                        val g = frame[base + 1].toInt() and 0xFF
                        val b = frame[base + 2].toInt() and 0xFF
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b
                        val thr = if (dither) bayer[y and 1][x and 1] else 128f
                        out[idx] = if (luma >= thr) 1.toByte() else 0.toByte()
                    }
                }
                out
            }
            return indexed to palette
        }

        val palCount = paletteSize.coerceIn(2, 64)
        // Sample up to 24 evenly spaced frames to build global Median-Cut palette
        val sampleCount = min(framesRgb.size, 24)
        val sampledColors = ArrayList<Int>(sampleCount * min(totalPixels, 2048))
        val pixelStride = max(1, totalPixels / 2048)
        for (s in 0 until sampleCount) {
            val fIdx = if (sampleCount == 1) 0 else (s * (framesRgb.size - 1)) / (sampleCount - 1)
            val frame = framesRgb[fIdx]
            var p = 0
            while (p < totalPixels) {
                val base = p * 3
                val r = frame[base].toInt() and 0xFF
                val g = frame[base + 1].toInt() and 0xFF
                val b = frame[base + 2].toInt() and 0xFF
                sampledColors.add((r shl 16) or (g shl 8) or b)
                p += pixelStride
            }
        }

        val boxes = ArrayList<ColorBox>(palCount)
        if (sampledColors.isEmpty()) {
            boxes.add(ColorBox(listOf(0)))
        } else {
            boxes.add(ColorBox(sampledColors))
        }
        while (boxes.size < palCount) {
            val splittableIdx = boxes.indices
                .filter { boxes[it].colors.size > 1 }
                .maxByOrNull { boxes[it].maxRange } ?: break
            val target = boxes.removeAt(splittableIdx)
            val (a, b) = target.split()
            boxes.add(a)
            boxes.add(b)
        }
        val palette = boxes.map { it.average() }.toMutableList()
        while (palette.size < 2) palette.add(RgbColor(255, 255, 255))

        fun nearestColorIndex(r: Int, g: Int, b: Int): Int {
            var bestIdx = 0
            var bestDist = Int.MAX_VALUE
            for (i in palette.indices) {
                val c = palette[i]
                val dr = r - c.r
                val dg = g - c.g
                val db = b - c.b
                val dist = dr * dr + dg * dg + db * db
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                }
            }
            return bestIdx
        }

        val indexed = framesRgb.map { frame ->
            val out = ByteArray(totalPixels)
            if (!dither) {
                for (i in 0 until totalPixels) {
                    val base = i * 3
                    val r = frame[base].toInt() and 0xFF
                    val g = frame[base + 1].toInt() and 0xFF
                    val b = frame[base + 2].toInt() and 0xFF
                    out[i] = nearestColorIndex(r, g, b).toByte()
                }
            } else {
                val bufR = FloatArray(totalPixels)
                val bufG = FloatArray(totalPixels)
                val bufB = FloatArray(totalPixels)
                for (i in 0 until totalPixels) {
                    val base = i * 3
                    bufR[i] = (frame[base].toInt() and 0xFF).toFloat()
                    bufG[i] = (frame[base + 1].toInt() and 0xFF).toFloat()
                    bufB[i] = (frame[base + 2].toInt() and 0xFF).toFloat()
                }
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val idx = y * width + x
                        val oldR = bufR[idx].roundToInt().coerceIn(0, 255)
                        val oldG = bufG[idx].roundToInt().coerceIn(0, 255)
                        val oldB = bufB[idx].roundToInt().coerceIn(0, 255)
                        val palIdx = nearestColorIndex(oldR, oldG, oldB)
                        out[idx] = palIdx.toByte()
                        val col = palette[palIdx]
                        val er = (oldR - col.r).toFloat()
                        val eg = (oldG - col.g).toFloat()
                        val eb = (oldB - col.b).toFloat()

                        fun diffuse(nx: Int, ny: Int, weight: Float) {
                            if (nx in 0 until width && ny in 0 until height) {
                                val nIdx = ny * width + nx
                                bufR[nIdx] += er * weight
                                bufG[nIdx] += eg * weight
                                bufB[nIdx] += eb * weight
                            }
                        }
                        diffuse(x + 1, y, 7f / 16f)
                        diffuse(x - 1, y + 1, 3f / 16f)
                        diffuse(x, y + 1, 5f / 16f)
                        diffuse(x + 1, y + 1, 1f / 16f)
                    }
                }
            }
            out
        }
        return indexed to palette
    }

    fun greedyMeshFrame(
        indexedFrame: ByteArray,
        width: Int,
        height: Int,
        skipColorIdx: Int? = null,
    ): List<GdvidRect> {
        val visited = BooleanArray(width * height)
        if (skipColorIdx != null) {
            for (i in visited.indices) {
                if ((indexedFrame[i].toInt() and 0xFF) == skipColorIdx) {
                    visited[i] = true
                }
            }
        }
        val rects = ArrayList<GdvidRect>()
        for (y in 0 until height) {
            var x = 0
            while (x < width) {
                val startIdx = y * width + x
                if (visited[startIdx]) {
                    x++
                    continue
                }
                val color = indexedFrame[startIdx].toInt() and 0xFF
                var rw = 1
                while (x + rw < width) {
                    val idx = y * width + x + rw
                    if (visited[idx] || (indexedFrame[idx].toInt() and 0xFF) != color) break
                    rw++
                }
                var rh = 1
                outer@ while (y + rh < height) {
                    val rowOff = (y + rh) * width + x
                    for (dx in 0 until rw) {
                        val idx = rowOff + dx
                        if (visited[idx] || (indexedFrame[idx].toInt() and 0xFF) != color) {
                            break@outer
                        }
                    }
                    rh++
                }
                for (dy in 0 until rh) {
                    val rowOff = (y + dy) * width + x
                    for (dx in 0 until rw) {
                        visited[rowOff + dx] = true
                    }
                }
                rects.add(GdvidRect(x, y, rw, rh, color))
                x += rw
            }
        }
        return rects
    }

    fun buildGreedyFrames(
        framesRgb: List<ByteArray>,
        width: Int,
        height: Int,
        paletteSize: Int = 8,
        bwMode: Boolean = false,
        dither: Boolean = false,
        skipBg: Boolean = true,
    ): GreedyBuildResult {
        val (indexed, palette) = quantizeFramesPalette(
            framesRgb = framesRgb,
            width = width,
            height = height,
            paletteSize = paletteSize,
            bwMode = bwMode,
            dither = dither,
        )
        val bgIdx = if (skipBg) {
            val counts = IntArray(palette.size)
            for (frame in indexed) {
                for (b in frame) {
                    val c = b.toInt() and 0xFF
                    if (c < counts.size) counts[c]++
                }
            }
            counts.indices.maxByOrNull { counts[it] } ?: 0
        } else {
            null
        }

        val framesRects = indexed.map { frame ->
            val rects = greedyMeshFrame(frame, width, height, skipColorIdx = bgIdx).toMutableList()
            if (bgIdx != null) {
                rects.add(0, GdvidRect(0, 0, width, height, bgIdx))
            }
            rects
        }
        return GreedyBuildResult(palette, framesRects, bgIdx)
    }

    fun reconstructRectsFrame(
        rects: List<GdvidRect>,
        palette: List<RgbColor>,
        width: Int,
        height: Int,
    ): ByteArray {
        val canvas = ByteArray(width * height * 3)
        for (r in rects) {
            val col = palette.getOrNull(r.colorIdx) ?: RgbColor(0, 0, 0)
            val yEnd = min(height, r.y + r.h)
            val xEnd = min(width, r.x + r.w)
            for (y in max(0, r.y) until yEnd) {
                for (x in max(0, r.x) until xEnd) {
                    val base = (y * width + x) * 3
                    canvas[base] = col.r.toByte()
                    canvas[base + 1] = col.g.toByte()
                    canvas[base + 2] = col.b.toByte()
                }
            }
        }
        return canvas
    }

    fun estimateLevelStats(
        mode: Int,
        width: Int,
        height: Int,
        frameCount: Int,
        framesRgb: List<ByteArray> = emptyList(),
        deltaThreshold: Int = 12,
        paletteSize: Int = 8,
        framesRects: List<List<GdvidRect>> = emptyList(),
        audioBytesLen: Int = 0,
        isEn: Boolean = false,
    ): EstimateReport {
        val pixels = width * height
        if (mode == GdvidConstants.MODE_RUNTIME_RGB) {
            val screenObjs = pixels
            val triggerObjs = 2
            val totalObjs = screenObjs + triggerObjs
            val estKb = ((frameCount * pixels * 3) * 0.45f + audioBytesLen + 1024f) / 1024f
            val sev = when {
                pixels <= 16000 -> "green"
                pixels <= 30000 -> "yellow"
                else -> "red"
            }
            val label = when {
                isEn && sev == "green" -> "Optimal for Realtime (no duration limit)"
                !isEn && sev == "green" -> "Óptimo para Tiempo Real (sin límite de duración)"
                isEn && sev == "yellow" -> "High resolution (requires good device/PC)"
                !isEn && sev == "yellow" -> "Alta resolución (requiere buena PC/celular)"
                isEn -> "Exceeds recommended object density"
                else -> "Excede densidad recomendada de objetos"
            }
            return EstimateReport(mode, screenObjs, triggerObjs, totalObjs, 0, 1, estKb, sev, label)
        }

        if (mode == GdvidConstants.MODE_VANILLA_RGB) {
            val screenObjs = pixels
            val triggerObjs = if (framesRgb.isNotEmpty()) {
                countDeltaTriggers(framesRgb, width, height, deltaThreshold)
            } else {
                pixels + max(0, frameCount - 1) * (pixels / 4)
            }
            val totalObjs = screenObjs + triggerObjs + 1
            val channels = pixels
            val estKb = ((frameCount * pixels * 3) * 0.45f + audioBytesLen + 1024f) / 1024f
            val sev = when {
                channels > MAX_VANILLA_RGB_PIXELS -> "red"
                totalObjs > 150000 -> "red"
                totalObjs > 80000 -> "yellow"
                else -> "green"
            }
            val label = when {
                channels > MAX_VANILLA_RGB_PIXELS && isEn -> "Exceeds GD's 999 Color Channels!"
                channels > MAX_VANILLA_RGB_PIXELS -> "¡Excede los 999 Color Channels de GD!"
                totalObjs > 150000 && isEn -> "Very heavy for vanilla editor (>150k triggers)"
                totalObjs > 150000 -> "Muy pesado para editor vanilla (>150k triggers)"
                totalObjs > 80000 && isEn -> "Moderate (many triggers)"
                totalObjs > 80000 -> "Moderado (bastantes triggers)"
                isEn -> "100% Vanilla Shareable"
                else -> "Compartible 100% Vanilla"
            }
            return EstimateReport(mode, screenObjs, triggerObjs, totalObjs, channels, 1, estKb, sev, label)
        }

        // Mode 2: Vanilla Greedy Rectangles
        val rectTotal = if (framesRects.isNotEmpty()) {
            framesRects.sumOf { it.size }
        } else {
            frameCount * max(6, pixels / 18)
        }
        val triggerObjs = paletteSize + max(0, frameCount - 1) * 3 + 1
        val totalObjs = rectTotal + triggerObjs
        val groups = frameCount + 1
        val estKb = (rectTotal * 9f + audioBytesLen + 1024f) / 1024f
        val sev = when {
            groups > MAX_VANILLA_RECT_FRAMES -> "red"
            totalObjs > 120000 -> "yellow"
            else -> "green"
        }
        val label = when {
            groups > MAX_VANILLA_RECT_FRAMES && isEn -> "Exceeds GD's 9,999 Group ID limit"
            groups > MAX_VANILLA_RECT_FRAMES -> "Excede el límite de 9,999 Group IDs"
            totalObjs > 120000 && isEn -> "Heavy vanilla level (>120k objects)"
            totalObjs > 120000 -> "Nivel vanilla pesado (>120k objetos)"
            isEn -> "Optimal Vanilla (Greedy Rectangles)"
            else -> "Óptimo Vanilla (Rectángulos optimizados)"
        }
        return EstimateReport(mode, rectTotal, triggerObjs, totalObjs, paletteSize, groups, estKb, sev, label)
    }
}
