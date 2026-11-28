package com.zero.todo.feature.taskdetail

import java.net.URI

internal data class MarkdownChecklistItem(
    val lineIndex: Int,
    val text: String,
    val checked: Boolean
)

internal data class MarkdownWebLink(val label: String, val url: String)

internal data class MarkdownNoteLine(
    val text: String,
    val start: Int,
    val nextStart: Int,
    val isFence: Boolean,
    val codeBlock: Boolean,
    val checklist: MatchResult?
)

private val lineBreak = Regex("\\r\\n|\\n|\\r")
private val fenceMarker = Regex(" {0,3}(`{3,}|~{3,})(.*)")
private val checklistMarker = Regex("""[ \t]*[-*+][ \t]+\[([ xX])](?:[ \t]+(.*))?""")

internal fun markdownNoteLines(markdown: String): List<MarkdownNoteLine> {
    var fence: String? = null
    var start = 0
    val lines = mutableListOf<MarkdownNoteLine>()

    fun addLine(end: Int, nextStart: Int) {
        val text = markdown.substring(start, end)
        val marker = fenceMarker.matchEntire(text)
        val currentFence = fence
        val isOpening = currentFence == null && marker != null
        val isClosing = currentFence != null && marker != null &&
            marker.groupValues[1].first() == currentFence.first() &&
            marker.groupValues[1].length >= currentFence.length && marker.groupValues[2].isBlank()
        if (isOpening) fence = checkNotNull(marker).groupValues[1]
        if (isClosing) fence = null
        val codeBlock = fence != null
        lines += MarkdownNoteLine(
            text, start, nextStart, isOpening || isClosing, codeBlock,
            if (codeBlock || isClosing) null else checklistMarker.matchEntire(text)
        )
        start = nextStart
    }

    for (separator in lineBreak.findAll(markdown)) {
        addLine(separator.range.first, separator.range.last + 1)
    }
    addLine(markdown.length, markdown.length)
    return lines
}

internal fun markdownChecklistItems(markdown: String): List<MarkdownChecklistItem> =
    markdownNoteLines(markdown).mapIndexedNotNull { index, line ->
        line.checklist?.let { MarkdownChecklistItem(index, it.groupValues[2], it.groupValues[1] != " ") }
    }

internal fun appendMarkdownChecklistItem(markdown: String, input: String): String {
    val label = inlineChecklistLabel(input)
    if (label.isEmpty()) return markdown
    val newline = lineBreak.find(markdown)?.value ?: "\n"
    val item = "- [ ] $label"
    if (markdown.isEmpty()) return item

    val lines = markdownNoteLines(markdown)
    if (lines.last().codeBlock) {
        val opening = lines.last { it.isFence && it.codeBlock }
        return markdown.replaceRange(opening.start, opening.start, item + newline)
    }
    return markdown + (if (lines.last().text.isEmpty()) "" else newline) + item
}

internal fun toggleMarkdownChecklistItem(markdown: String, lineIndex: Int): String {
    val line = markdownNoteLines(markdown).getOrNull(lineIndex) ?: return markdown
    val marker = line.checklist?.groups?.get(1) ?: return markdown
    val index = line.start + marker.range.first
    return markdown.replaceRange(index, index + 1, if (marker.value == " ") "x" else " ")
}

internal fun renameMarkdownChecklistItem(markdown: String, lineIndex: Int, input: String): String {
    val label = inlineChecklistLabel(input)
    if (label.isEmpty()) return markdown
    val line = markdownNoteLines(markdown).getOrNull(lineIndex) ?: return markdown
    val match = line.checklist ?: return markdown
    val oldLabel = match.groups[2]
    return if (oldLabel == null) {
        val end = line.start + line.text.length
        markdown.replaceRange(end, end, " $label")
    } else {
        markdown.replaceRange(line.start + oldLabel.range.first, line.start + oldLabel.range.last + 1, label)
    }
}

internal fun removeMarkdownChecklistItem(markdown: String, lineIndex: Int): String {
    val line = markdownNoteLines(markdown).getOrNull(lineIndex) ?: return markdown
    return if (line.checklist == null) markdown else markdown.removeRange(line.start, line.nextStart)
}

private fun inlineChecklistLabel(text: String): String = text.lineSequence().joinToString(" ") { it.trim() }.trim()

internal data class InlineWebLink(val end: Int, val link: MarkdownWebLink)

/** Finds a link starting at [start], leaving neighboring punctuation in the note. */
internal fun readInlineWebLink(text: String, start: Int): InlineWebLink? {
    return when (text[start]) {
        '[' -> readMarkdownLink(text, start)
        '<' -> {
            val end = text.indexOf('>', start + 1)
            if (end < 0) return null
            val url = text.substring(start + 1, end)
            val link = asWebUrl(url) ?: return null
            InlineWebLink(end + 1, MarkdownWebLink(url, link))
        }
        else -> readBareLink(text, start)
    }
}

private fun readMarkdownLink(text: String, start: Int): InlineWebLink? {
    val labelEnd = text.indexOf("](", start + 1)
    if (labelEnd <= start + 1) return null
    val label = text.substring(start + 1, labelEnd)
    // A failed opening bracket must not swallow another link later on the same line.
    if ('[' in label || ']' in label) return null
    val targetStart = labelEnd + 2
    if (targetStart >= text.length) return null
    val angled = text[targetStart] == '<'
    val urlStart = if (angled) targetStart + 1 else targetStart
    val urlEnd = if (angled) text.indexOf('>', urlStart) else endOfBareUrl(text, urlStart)
    if (urlEnd < urlStart) return null
    val close = if (angled) urlEnd + 1 else urlEnd
    if (text.getOrNull(close) != ')') return null
    val url = asWebUrl(text.substring(urlStart, urlEnd)) ?: return null
    return InlineWebLink(close + 1, MarkdownWebLink(label, url))
}

private fun readBareLink(text: String, start: Int): InlineWebLink? {
    val previous = text.getOrNull(start - 1)
    if (previous != null && (previous in 'a'..'z' || previous in 'A'..'Z' || previous in '0'..'9' || previous in "_@")) {
        return null
    }
    if (!hasWebPrefix(text, start)) return null
    var end = endOfBareUrl(text, start)
    while (end > start) {
        val last = text[end - 1]
        if (last == ']' && '[' in text.substring(start, end)) break
        if (last !in ".,;:!?]") break
        end--
    }
    val label = text.substring(start, end)
    val url = asWebUrl(label) ?: return null
    return InlineWebLink(end, MarkdownWebLink(label, url))
}

private fun endOfBareUrl(text: String, start: Int): Int {
    var end = start
    var parentheses = 0
    while (end < text.length) {
        val char = text[end]
        if (char.isWhitespace() || char in "\"'<>`，。；：！？、」』】》）") break
        if (char == '(') parentheses++
        if (char == ')') {
            if (parentheses == 0) break
            parentheses--
        }
        end++
    }
    return end
}

private fun hasWebPrefix(value: String, offset: Int): Boolean =
    value.startsWith("https://", offset, ignoreCase = true) ||
        value.startsWith("http://", offset, ignoreCase = true) ||
        value.startsWith("www.", offset, ignoreCase = true)

private fun asWebUrl(value: String): String? {
    if (!hasWebPrefix(value, 0)) return null
    val candidate = if (value.startsWith("www.", ignoreCase = true)) "https://$value" else value
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    return candidate.takeIf { !uri.rawAuthority.isNullOrBlank() }
}
