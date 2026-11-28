package com.jotnotes.app.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/** A rendered markdown block. Kept deliberately small: notes are text, not documents. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String, val ordered: Boolean, val number: Int) : MdBlock
    data class Todo(val text: String, val done: Boolean, val line: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Image(val alt: String, val target: String) : MdBlock
    data object Rule : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val TODO = Regex("^[-*+]\\s+\\[([ xX])]\\s+(.*)$")
private val BULLET = Regex("^[-*+]\\s+(.*)$")
private val ORDERED = Regex("^(\\d+)[.)]\\s+(.*)$")
private val QUOTE = Regex("^>\\s?(.*)$")
private val IMAGE_LINE = Regex("^!\\[([^\\]]*)]\\(([^)]*)\\)$")
private val FENCE = Regex("^```.*$")
private val RULE = Regex("^([-*_])(\\s*\\1){2,}$")

fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val lines = source.replace("\r\n", "\n").split("\n")
    val paragraph = StringBuilder()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks.add(MdBlock.Paragraph(paragraph.toString().trim()))
            paragraph.clear()
        }
    }

    var index = 0
    while (index < lines.size) {
        val trimmed = lines[index].trim()
        when {
            trimmed.isEmpty() -> flushParagraph()

            FENCE.matches(trimmed) -> {
                flushParagraph()
                val code = StringBuilder()
                index++
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    code.append(lines[index]).append('\n')
                    index++
                }
                blocks.add(MdBlock.Code(code.toString().trimEnd('\n')))
            }

            RULE.matches(trimmed) -> {
                flushParagraph()
                blocks.add(MdBlock.Rule)
            }

            HEADING.matches(trimmed) -> {
                flushParagraph()
                val match = HEADING.find(trimmed)
                if (match != null) {
                    blocks.add(MdBlock.Heading(match.groupValues[1].length, match.groupValues[2]))
                }
            }

            IMAGE_LINE.matches(trimmed) -> {
                flushParagraph()
                val match = IMAGE_LINE.find(trimmed)
                if (match != null) {
                    blocks.add(MdBlock.Image(match.groupValues[1], match.groupValues[2]))
                }
            }

            TODO.matches(trimmed) -> {
                flushParagraph()
                val match = TODO.find(trimmed)
                if (match != null) {
                    val done = match.groupValues[1] != " "
                    blocks.add(MdBlock.Todo(match.groupValues[2], done, index))
                }
            }

            BULLET.matches(trimmed) -> {
                flushParagraph()
                blocks.add(MdBlock.Bullet(trimmed.substring(1).trim(), ordered = false, number = 0))
            }

            ORDERED.matches(trimmed) -> {
                flushParagraph()
                val match = ORDERED.find(trimmed)
                if (match != null) {
                    blocks.add(
                        MdBlock.Bullet(
                            text = match.groupValues[2],
                            ordered = true,
                            number = match.groupValues[1].toIntOrNull() ?: 1,
                        ),
                    )
                }
            }

            QUOTE.matches(trimmed) -> {
                flushParagraph()
                val match = QUOTE.find(trimmed)
                if (match != null) blocks.add(MdBlock.Quote(match.groupValues[1]))
            }

            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
        index++
    }
    flushParagraph()
    return blocks
}

private val INLINE = Regex(
    "\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`]+)`|\\*(.+?)\\*|_([^_]+)_|~~(.+?)~~|\\[([^\\]]+)]\\(([^)]+)\\)",
)

/** Renders inline markdown (bold, italic, code, strike-through, links) into a span. */
fun inlineMarkdown(
    text: String,
    codeStyle: SpanStyle,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (match in INLINE.findAll(text)) {
        if (match.range.first > last) {
            append(text.substring(last, match.range.first))
        }
        val groups = match.groups
        val bold = groups[1] ?: groups[2]
        val code = groups[3]
        val italic = groups[4] ?: groups[5]
        val strike = groups[6]
        val linkText = groups[7]
        when {
            bold != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold.value) }
            code != null -> withStyle(codeStyle) { append(code.value) }
            italic != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic.value) }
            strike != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                append(strike.value)
            }

            linkText != null -> withStyle(SpanStyle(color = linkColor)) { append(linkText.value) }
            else -> append(match.value)
        }
        last = match.range.last + 1
    }
    if (last < text.length) append(text.substring(last))
}

/** Marks every case-insensitive occurrence of [query] with [style]. */fun highlightMatches(text: String, query: String, style: SpanStyle): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val lowerText = text.lowercase()
    val needle = query.lowercase()
    return buildAnnotatedString {
        var index = 0
        while (true) {
            val found = lowerText.indexOf(needle, index)
            if (found < 0) {
                append(text.substring(index))
                break
            }
            if (found > index) append(text.substring(index, found))
            withStyle(style) { append(text.substring(found, found + needle.length)) }
            index = found + needle.length
        }
    }
}

/** Returns `done to text` when [line] is a checkbox item, otherwise `null`. */
fun parseTodoLine(line: String): Pair<Boolean, String>? {
    val match = TODO.find(line.trim()) ?: return null
    return (match.groupValues[1] != " ") to match.groupValues[2]
}

/**
 * Flips `- [ ]` to `- [x]` (or back) while keeping indentation and the bullet
 * character untouched. Returns `null` when the line is not a checkbox item.
 */
fun toggleTodoLine(line: String): String? {
    if (!TODO.matches(line.trim())) return null
    val unchecked = line.indexOf("[ ]")
    if (unchecked >= 0) return line.replaceRange(unchecked, unchecked + 3, "[x]")
    val lower = line.indexOf("[x]")
    val upper = line.indexOf("[X]")
    val at = if (lower >= 0) lower else upper
    if (at < 0) return null
    return line.replaceRange(at, at + 3, "[ ]")
}
