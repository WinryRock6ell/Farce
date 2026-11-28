package com.jotnotes.app.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.jotnotes.app.data.TextSpan

enum class StyleKind { BOLD, ITALIC, UNDERLINE }

/** Translucent marker colors, readable on both light and dark note backgrounds. */
private val HIGHLIGHT_ARGB = listOf(0x66FFE066, 0x66A5E887, 0x6682C8F2, 0x66F5A9C0)

fun highlightColor(index: Int): Color =
    if (index in 1..HIGHLIGHT_ARGB.size) Color(HIGHLIGHT_ARGB[index - 1]) else Color.Transparent

/** Same palette as a raw ARGB int, for the PDF renderer. */
fun highlightArgb(index: Int): Int =
    if (index in 1..HIGHLIGHT_ARGB.size) HIGHLIGHT_ARGB[index - 1] else 0

private fun TextSpan.has(kind: StyleKind): Boolean = when (kind) {
    StyleKind.BOLD -> bold
    StyleKind.ITALIC -> italic
    StyleKind.UNDERLINE -> underline
}

private fun TextSpan.with(kind: StyleKind, on: Boolean): TextSpan = when (kind) {
    StyleKind.BOLD -> copy(bold = on)
    StyleKind.ITALIC -> copy(italic = on)
    StyleKind.UNDERLINE -> copy(underline = on)
}

/** Builds the styled string the editor renders. */
fun toAnnotated(text: String, spans: List<TextSpan>): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        val start = span.start.coerceIn(0, text.length)
        val end = span.end.coerceIn(0, text.length)
        if (end <= start) return@forEach
        addStyle(
            SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                textDecoration = if (span.underline) TextDecoration.Underline else null,
                background = if (span.highlight > 0) highlightColor(span.highlight) else Color.Transparent,
            ),
            start,
            end,
        )
    }
}

/** True when every character in `[start, end)` already carries [kind]. */
fun isActive(spans: List<TextSpan>, start: Int, end: Int, kind: StyleKind): Boolean {
    if (start >= end) return false
    var position = start
    for (span in spans.sortedBy { it.start }) {
        if (span.end <= position) continue
        if (span.start > position) return false
        if (!span.has(kind)) return false
        position = span.end
        if (position >= end) return true
    }
    return false
}

/** True when every character in `[start, end)` already uses [index] as its highlight. */
fun isHighlighted(spans: List<TextSpan>, start: Int, end: Int, index: Int): Boolean {
    if (start >= end || index <= 0) return false
    var position = start
    for (span in spans.sortedBy { it.start }) {
        if (span.end <= position) continue
        if (span.start > position) return false
        if (span.highlight != index) return false
        position = span.end
        if (position >= end) return true
    }
    return false
}

/** Turns [kind] on or off for the whole selection. */
fun toggleStyle(spans: List<TextSpan>, start: Int, end: Int, kind: StyleKind): List<TextSpan> {
    if (start >= end) return spans
    val turnOn = !isActive(spans, start, end, kind)
    return applyRange(spans, start, end) { it.with(kind, turnOn) }
}

/** Paints [index] over the selection, or clears it when the selection already uses it. */
fun toggleHighlight(spans: List<TextSpan>, start: Int, end: Int, index: Int): List<TextSpan> {
    if (start >= end || index <= 0) return spans
    val clear = isHighlighted(spans, start, end, index)
    return applyRange(spans, start, end) {
        it.copy(highlight = if (clear) 0 else index)
    }
}

/**
 * Rewrites every style in `[start, end)`: the range is rebuilt as a gapless run of
 * spans (fresh empty spans fill unstyled gaps) so [transform] always has something
 * to modify — that was the bug that made the format buttons do nothing.
 */
private fun applyRange(
    spans: List<TextSpan>,
    start: Int,
    end: Int,
    transform: (TextSpan) -> TextSpan,
): List<TextSpan> {
    val cutSpans = cut(cut(spans, start), end)
    val inside = cutSpans.filter { it.start >= start && it.end <= end }.sortedBy { it.start }
    val outside = cutSpans.filterNot { it.start >= start && it.end <= end }

    val segments = ArrayList<TextSpan>()
    var cursor = start
    for (span in inside) {
        if (span.start > cursor) segments.add(TextSpan(cursor, span.start))
        segments.add(span)
        cursor = maxOf(cursor, span.end)
    }
    if (cursor < end) segments.add(TextSpan(cursor, end))

    return normalizeSpans(outside + segments.map(transform))
}

/** Splits spans that cross [at] so a boundary exists there. */
private fun cut(spans: List<TextSpan>, at: Int): List<TextSpan> = spans.flatMap { span ->
    if (at <= span.start || at >= span.end) listOf(span) else listOf(span.copy(end = at), span.copy(start = at))
}

fun normalizeSpans(spans: List<TextSpan>): List<TextSpan> {
    val sorted = spans.filterNot { it.isEmpty }.sortedBy { it.start }
    if (sorted.isEmpty()) return emptyList()
    val result = ArrayList<TextSpan>(sorted.size)
    for (span in sorted) {
        val last = result.lastOrNull()
        if (last != null && last.end == span.start &&
            last.bold == span.bold && last.italic == span.italic &&
            last.underline == span.underline && last.highlight == span.highlight
        ) {
            result[result.size - 1] = last.copy(end = span.end)
        } else {
            result.add(span)
        }
    }
    return result
}

/**
 * Keeps spans aligned while the text changes: everything before the edit stays,
 * everything after it shifts, and spans crossing the edit grow or shrink.
 */
fun remapSpans(spans: List<TextSpan>, oldText: String, newText: String): List<TextSpan> {
    if (oldText == newText || spans.isEmpty()) return spans
    val prefix = commonPrefix(oldText, newText)
    val suffix = commonSuffix(oldText, newText, prefix)
    val oldEnd = oldText.length - suffix
    val inserted = (newText.length - suffix) - prefix
    val delta = newText.length - oldText.length

    fun mapStart(position: Int): Int = when {
        position <= prefix -> position
        position >= oldEnd -> position + delta
        else -> prefix
    }

    fun mapEnd(position: Int): Int = when {
        position <= prefix -> position
        position >= oldEnd -> position + delta
        else -> prefix + inserted
    }

    return normalizeSpans(
        spans.mapNotNull { span ->
            val start = mapStart(span.start).coerceIn(0, newText.length)
            val end = mapEnd(span.end).coerceIn(0, newText.length)
            if (end <= start) null else span.copy(start = start, end = end)
        },
    )
}

private fun commonPrefix(a: String, b: String): Int {
    val limit = minOf(a.length, b.length)
    var index = 0
    while (index < limit && a[index] == b[index]) index++
    return index
}

private fun commonSuffix(a: String, b: String, prefix: Int): Int {
    var index = 0
    while (index < a.length - prefix && index < b.length - prefix &&
        a[a.length - 1 - index] == b[b.length - 1 - index]
    ) {
        index++
    }
    return index
}

private val BULLET = Regex("^•\\s+")
private val NUMBER = Regex("^\\d+\\.\\s+")

data class MarkerResult(val text: String, val selectionStart: Int, val selectionEnd: Int)

/**
 * OneNote-style list markers: prefixes every selected line with "• " or "1. ",
 * or removes them when every selected line already has one.
 */
fun toggleLineMarkers(text: String, start: Int, end: Int, numbered: Boolean): MarkerResult {
    val blockStart = text.lastIndexOf('\n', start - 1) + 1
    val blockEnd = text.indexOf('\n', end).let { if (it < 0) text.length else it }
    val block = text.substring(blockStart, blockEnd)
    val lines = block.split("\n")
    val marker = if (numbered) NUMBER else BULLET
    val allMarked = lines.any { it.isNotBlank() } && lines.all { it.isBlank() || marker.containsMatchIn(it) }

    var counter = 1
    val rebuilt = lines.joinToString("\n") { line ->
        val stripped = line.replaceFirst(marker, "")
        when {
            allMarked -> stripped
            line.isBlank() -> line
            numbered -> "${counter++}. $stripped"
            else -> "• $stripped"
        }
    }

    val firstNew = rebuilt.substringBefore("\n")
    val delta = firstNew.length - lines.first().length
    val newText = text.substring(0, blockStart) + rebuilt + text.substring(blockEnd)
    val lengthChange = rebuilt.length - block.length
    return MarkerResult(
        text = newText,
        selectionStart = (start + delta).coerceIn(0, newText.length),
        selectionEnd = (end + lengthChange).coerceIn(0, newText.length),
    )
}

/**
 * The marker the next line should get after pressing Enter inside [line].
 * Returns null for a blank item, which ends the list instead of continuing it.
 */
fun nextListMarker(line: String): String? {
    val trimmed = line.trimStart()
    val bullet = BULLET.find(trimmed)
    if (bullet != null) {
        val rest = trimmed.removeRange(bullet.range).trim()
        return if (rest.isEmpty()) null else "• "
    }
    val number = Regex("^(\\d+)\\.\\s+").find(trimmed)
    if (number != null) {
        val rest = trimmed.removeRange(number.range).trim()
        if (rest.isEmpty()) return null
        val next = number.groupValues[1].toIntOrNull()?.plus(1) ?: 1
        return "$next. "
    }
    return null
}

/** True when [line] is only a list marker, used to end a list on Enter. */
fun isBlankListItem(line: String): Boolean {
    val trimmed = line.trimStart()
    if (BULLET.find(trimmed)?.range?.last == trimmed.lastIndex) return true
    val number = Regex("^(\\d+)\\.\\s+").find(trimmed) ?: return false
    return number.range.last == trimmed.lastIndex
}

/** Plain text rendering for previews: strips list markers, keeps the words. */
fun plainPreview(text: String, limit: Int = 120): String =
    text.replace(BULLET, "").replace(NUMBER, "").replace(Regex("\\s+"), " ").trim().take(limit)

/** Splits a block's spans at [at] so the text can be cut into two blocks. */
fun splitSpans(spans: List<TextSpan>, at: Int): Pair<List<TextSpan>, List<TextSpan>> {
    val left = mutableListOf<TextSpan>()
    val right = mutableListOf<TextSpan>()
    spans.forEach { span ->
        when {
            span.end <= at -> left.add(span)
            span.start >= at -> right.add(span.copy(start = span.start - at, end = span.end - at))
            else -> {
                left.add(span.copy(end = at))
                right.add(span.copy(start = 0, end = span.end - at))
            }
        }
    }
    return normalizeSpans(left) to normalizeSpans(right)
}
