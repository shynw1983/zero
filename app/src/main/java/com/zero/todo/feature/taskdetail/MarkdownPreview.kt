package com.zero.todo.feature.taskdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroMonoFontFamily
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerStart
import com.zero.todo.core.designsystem.hairlineDividerTop

/**
 * Renders note content alongside the separate task checklist.
 */
@Composable
fun ZeroMarkdownPreview(
    markdown: String,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val lines = remember(markdown) { markdownNoteLines(markdown).filter { !it.isFence && it.checklist == null } }

    if (lines.all { it.text.isBlank() }) {
        Text(
            text = stringResource(R.string.detail_markdown_empty),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.forEach { line ->
            val trimmed = line.text.trimStart()
            when {
                trimmed.isEmpty() -> Spacer(modifier = Modifier.padding(vertical = 2.dp))
                line.codeBlock -> Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ZeroMonoFontFamily),
                    color = colors.textSecondary
                )
                trimmed.startsWith("### ") -> Text(
                    text = renderInlineMarkdown(trimmed.removePrefix("### "), colors.accent, colors.surfaceElevated, onOpenLink),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                trimmed.startsWith("## ") -> Text(
                    text = renderInlineMarkdown(trimmed.removePrefix("## "), colors.accent, colors.surfaceElevated, onOpenLink),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
                trimmed.startsWith("# ") -> Text(
                    text = renderInlineMarkdown(trimmed.removePrefix("# "), colors.accent, colors.surfaceElevated, onOpenLink),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.accent,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = renderInlineMarkdown(trimmed.drop(2), colors.accent, colors.surfaceElevated, onOpenLink),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                }
                trimmed.startsWith("> ") -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hairlineDividerStart(color = colors.accent, width = 2.dp)
                            .padding(start = 10.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        Text(
                            text = renderInlineMarkdown(trimmed.removePrefix("> "), colors.accent, colors.surfaceElevated, onOpenLink),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
                else -> Text(
                    text = renderInlineMarkdown(line.text, colors.accent, colors.surfaceElevated, onOpenLink),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary
                )
            }
        }
    }
}

@Composable
internal fun MarkdownNoteLinkRows(links: List<MarkdownWebLink>, onOpenLink: (String) -> Unit) {
    if (links.isEmpty()) return
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ZeroSmallShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroSmallShape)
    ) {
        links.forEachIndexed { index, link ->
            val divider = if (index == 0) Modifier else Modifier.hairlineDividerTop()
            Row(
                modifier = divider
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = { onOpenLink(link.url) })
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = link.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

internal fun markdownNoteLinks(markdown: String): List<MarkdownWebLink> =
    markdownNoteLines(markdown).asSequence()
        .filter { !it.isFence && !it.codeBlock && it.checklist == null }
        .flatMap { line ->
            val rendered = renderInlineMarkdown(line.text, Color.Unspecified, Color.Unspecified)
            rendered.getLinkAnnotations(0, rendered.length).mapNotNull { range ->
                val link = range.item as? LinkAnnotation.Url ?: return@mapNotNull null
                MarkdownWebLink(rendered.text.substring(range.start, range.end), link.url)
            }
        }
        .distinctBy { it.url }
        .toList()

internal fun renderInlineMarkdown(
    text: String,
    accent: Color,
    codeBackground: Color,
    onOpenLink: ((String) -> Unit)? = null
): AnnotatedString = buildAnnotatedString {
    val styles = TextLinkStyles(style = SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
    val listener = onOpenLink?.let { open ->
        LinkInteractionListener { annotation ->
            if (annotation is LinkAnnotation.Url) open(annotation.url)
        }
    }
    appendInlineMarkdown(text, accent, codeBackground, styles, listener)
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    accent: Color,
    codeBackground: Color,
    linkStyles: TextLinkStyles,
    listener: LinkInteractionListener?
) {
    var index = 0
    while (index < text.length) {
        if (text.startsWith("**", index)) {
            val end = text.indexOf("**", index + 2)
            if (end > index + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    appendInlineMarkdown(text.substring(index + 2, end), accent, codeBackground, linkStyles, listener)
                }
                index = end + 2
                continue
            }
        } else if (text[index] == '`') {
            val end = text.indexOf('`', index + 1)
            if (end > index + 1) {
                withStyle(SpanStyle(fontFamily = ZeroMonoFontFamily, color = accent, background = codeBackground)) {
                    append(text.substring(index + 1, end))
                }
                index = end + 1
                continue
            }
        }

        val link = readInlineWebLink(text, index)
        if (link != null) {
            withLink(LinkAnnotation.Url(link.link.url, linkStyles, listener)) { append(link.link.label) }
            index = link.end
        } else {
            append(text[index])
            index++
        }
    }
}
