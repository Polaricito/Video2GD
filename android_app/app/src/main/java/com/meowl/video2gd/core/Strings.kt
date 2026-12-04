package com.meowl.video2gd.core

data class PresetSpec(
    val key: String,
    val labelEs: String,
    val labelEn: String,
    val mode: Int,
    val width: Int,
    val height: Int,
    val fps: Float,
    val delta: Int,
    val palette: Int,
    val bw: Boolean,
)

object AppCatalog {
    val presets = listOf(
        PresetSpec("rt_64", "Tiempo Real 64×36 @ 24fps", "Realtime 64×36 @ 24fps", 0, 64, 36, 24f, 12, 8, false),
        PresetSpec("rt_96", "Tiempo Real HD 96×54 @ 24fps", "Realtime HD 96×54 @ 24fps", 0, 96, 54, 24f, 12, 8, false),
        PresetSpec("rt_128", "Tiempo Real Full 128×72 @ 24fps", "Realtime Full 128×72 @ 24fps", 0, 128, 72, 24f, 12, 8, false),
        PresetSpec("rt_160", "Tiempo Real Ultra 160×90 @ 24fps", "Realtime Ultra 160×90 @ 24fps", 0, 160, 90, 24f, 12, 8, false),
        PresetSpec("rt_128_30", "Tiempo Real Fluido 128×72 @ 30fps", "Realtime Smooth 128×72 @ 30fps", 0, 128, 72, 30f, 12, 8, false),
        PresetSpec("vrgb_32", "Vanilla RGB 32×18 @ 12fps", "Vanilla RGB 32×18 @ 12fps", 1, 32, 18, 12f, 14, 8, false),
        PresetSpec("vrgb_38", "Vanilla RGB 38×21 @ 10fps", "Vanilla RGB 38×21 @ 10fps", 1, 38, 21, 10f, 16, 8, false),
        PresetSpec("ba_64", "Vanilla Bad Apple 64×36 @ 15fps (B/N)", "Vanilla Bad Apple 64×36 @ 15fps (B/W)", 2, 64, 36, 15f, 12, 2, true),
        PresetSpec("anime_56", "Vanilla Anime 56×32 @ 12fps (12 col.)", "Vanilla Anime 56×32 @ 12fps (12 col.)", 2, 56, 32, 12f, 12, 12, false),
    )

    val gdObjects = listOf(
        Triple(211, "Bloque Sólido Blanco (ID 211)", "White Solid Block (ID 211)"),
        Triple(1, "Bloque Clásico Tintable (ID 1)", "Tintable Classic Block (ID 1)"),
        Triple(1764, "Círculo / Punto Sólido (ID 1764)", "Solid Circle / Dot (ID 1764)"),
        Triple(1888, "Glow Cuadrado Suave (ID 1888)", "Soft Square Glow (ID 1888)"),
        Triple(725, "Píxel Pequeño / Orbe (ID 725)", "Small Pixel / Deco Orb (ID 725)"),
    )
}

object S {
    fun isEn(lang: String) = lang == "en"

    fun modeLabel(lang: String, mode: Int): String = when (mode) {
        0 -> if (isEn(lang)) "Realtime (Mod)" else "Tiempo Real (Mod)"
        1 -> "Vanilla RGB (899)"
        else -> if (isEn(lang)) "Vanilla Rects (1049)" else "Vanilla Rects (1049)"
    }

    fun fitLabel(lang: String, fit: String): String = when (fit) {
        "cover" -> if (isEn(lang)) "Cover (Fill)" else "Llenar"
        "stretch" -> if (isEn(lang)) "Stretch" else "Estirar"
        else -> if (isEn(lang)) "Contain" else "Contener"
    }

    fun navConvert(lang: String) = if (isEn(lang)) "Convert" else "Convertir"
    fun navViewer(lang: String) = if (isEn(lang)) "Viewer" else "Visor"
    fun navGeode(lang: String) = "Geode"
    fun navSettings(lang: String) = if (isEn(lang)) "Settings" else "Ajustes"
}
