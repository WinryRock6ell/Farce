package com.jotnotes.app.ui.theme

import androidx.compose.ui.graphics.Color

private val LIGHT = listOf(
    Color(0xFFF7F8FB),
    Color(0xFFEAF1FA),
    Color(0xFFE9F3EA),
    Color(0xFFFAF2E2),
    Color(0xFFF9ECEF),
    Color(0xFFEFEDF8),
)

private val DARK = listOf(
    Color(0xFF191C1F),
    Color(0xFF16202A),
    Color(0xFF16231A),
    Color(0xFF231D14),
    Color(0xFF241A1E),
    Color(0xFF1D1A26),
)

private val NAMES = listOf("纸白", "雾蓝", "苔绿", "米黄", "暮粉", "灰紫")

fun noteBackground(index: Int, dark: Boolean): Color =
    (if (dark) DARK else LIGHT)[index.coerceIn(0, LIGHT.lastIndex)]

fun paletteSwatches(dark: Boolean): List<Color> = if (dark) DARK else LIGHT

fun paletteName(index: Int): String = NAMES[index.coerceIn(0, NAMES.lastIndex)]
