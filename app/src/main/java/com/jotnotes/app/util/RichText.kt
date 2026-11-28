package com.jotnotes.app.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.jotnotes.app.data.TextSpan

enum class StyleKind { BOLD, ITALIC, UNDERLINE }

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

/** Builds the styled string the editor and previews render. */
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

/** Turns [kind] on or off for the whole selection and returns a normalized list. */
fun toggleStyle(spans: List<TextSpan>, start: Int, end: Int, kind: StyleKind): List<TextSpan> {
    if (start >= end) return spans
    val turnOn = !isActive(spans, start, end, kind)
    val cutSpans = cut(cut(spans, start), end)

    val inside = cutSpans.filter { it.start >= start && it.end <= end }.sortedBy { it.start }
    val outside = cutSpans.filterNot { it.start >= start && it.end <= end }

    // Rebuild the selection as a gapless sequence: unstyled gaps must become real
    // spans, otherwise turning a style on would have nothing to modify.
    val segments = ArrayList<TextSpan>()
    var cursor = start
    for (span in inside) {
        if (span.start > cursor) segments.add(TextSpan(cursor, span.start))
        segments.add(span)
        cursor = maxOf(cursor, span.end)
    }
    if (cursor < end) segments.add(TextSpan(cursor, end))

    val updated = segments.mapNotNull { span ->
        val segmentStart = span.start.coerceIn(start, end)
        val segmentEnd = span.end.coerceIn(start, end)
        if (segmentEnd <= segmentStart) null else span.with(kind, turnOn).copy(start = segmentStart, end = segmentEnd)
    }
    return normalizeSpans(outside + updated)
}

/** Splits spans that cross [at] so a boundary exists there. */
private fun cut(spans: List<TextSpan>, at: Int): List<TextSpan> = spans.flatMap { span ->
    if (at <= span.start || at >= span.end) {
        listOf(span)
    } else {
        listOf(span.copy(end = at), span.copy(start = at))
    }
}

fun normalizeSpans(spans: List<TextSpan>): List<TextSpan> {
    val sorted = spans.filterNot { it.isEmpty }.sortedBy { it.start }
    if (sorted.isEmpty()) return emptyList()
    val result = ArrayList<TextSpan>(sorted.size)
    for (span in sorted) {
        val last = result.lastOrNull()
        if (last != null && last.end == span.start &&
            last.bold == span.bold && last.italic == span.italic && last.underline == span.underline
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

/** Plain text rendering for previews: strips list markers, keeps the words. */
fun plainPreview(text: String, limit: Int = 120): String =
    text.replace(BULLET, "").replace(NUMBER, "").replace(Regex("\\s+"), " ").trim().take(limit)
