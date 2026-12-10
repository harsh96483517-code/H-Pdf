// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import kotlin.math.abs
import kotlin.math.roundToInt

internal val pageBackgroundSwatches = listOf(
    0xFF000000.toInt(),
    0xFF121212.toInt(),
    0xFF323232.toInt(),
    0xFF808080.toInt(),
    0xFFCECECE.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFF4ECD8.toInt(),
)

private val hexColorPattern = Regex("^#?[0-9A-Fa-f]{6}$")

internal fun parseHexColor(text: String): Int? {
    val value = text.trim()
    if (!hexColorPattern.matches(value)) return null
    return (0xFF000000 or value.removePrefix("#").toLong(16)).toInt()
}

internal fun formatHexColor(color: Int): String {
    return "#%06X".format(color and 0xFFFFFF)
}

internal data class Hsl(val hue: Int, val saturation: Int, val lightness: Int)

internal fun hslToColor(hsl: Hsl): Int {
    val hue = hsl.hue.coerceIn(0, 360) % 360 / 60f
    val saturation = hsl.saturation.coerceIn(0, 100) / 100f
    val lightness = hsl.lightness.coerceIn(0, 100) / 100f
    val chroma = (1 - abs(2 * lightness - 1)) * saturation
    val second = chroma * (1 - abs(hue % 2 - 1))
    val (red, green, blue) = when (hue.toInt()) {
        0 -> Triple(chroma, second, 0f)
        1 -> Triple(second, chroma, 0f)
        2 -> Triple(0f, chroma, second)
        3 -> Triple(0f, second, chroma)
        4 -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val match = lightness - chroma / 2
    fun channel(value: Float) = ((value + match) * 255).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
}

internal fun colorToHsl(color: Int): Hsl {
    val red = (color shr 16 and 0xFF) / 255f
    val green = (color shr 8 and 0xFF) / 255f
    val blue = (color and 0xFF) / 255f
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2
    val delta = max - min
    if (delta == 0f) return Hsl(0, 0, (lightness * 100).roundToInt())
    val saturation = delta / (1 - abs(2 * lightness - 1))
    val hue = when (max) {
        red -> 60 * (((green - blue) / delta) % 6)
        green -> 60 * ((blue - red) / delta + 2)
        else -> 60 * ((red - green) / delta + 4)
    }
    return Hsl(
        ((hue + 360) % 360).roundToInt() % 360,
        (saturation * 100).roundToInt().coerceIn(0, 100),
        (lightness * 100).roundToInt().coerceIn(0, 100),
    )
}
