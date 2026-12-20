package dev.chungjungsoo.gptmobile.presentation.ui.chat

import android.content.ClipData
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.compose.LocalMarkdownTypography
import com.mikepenz.markdown.compose.LocalReferenceLinkHandler
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownParagraph
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.markdownAnimations
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownInlineContent
import com.mikepenz.markdown.model.rememberMarkdownState
import dev.chungjungsoo.gptmobile.R
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CLIPBOARD_LABEL_CODE = "code"
private const val DISPLAY_MATH_PLACEHOLDER_PREFIX = "CHAT_MATH_DISPLAY_"
private const val DISPLAY_MATH_PLACEHOLDER_SUFFIX = "_TOKEN"
private const val DISPLAY_MATH_PLACEHOLDER_TEST_NONCE = "test"
private const val DISPLAY_MATH_NONCE = "m"
private const val COPIED_FEEDBACK_DURATION_MS = 2_000L
private const val CODE_BLOCK_COLLAPSE_THRESHOLD_LINES = 30
private const val CODE_BLOCK_PREVIEW_LINES = 24
private const val MAX_HIGHLIGHT_CHARS = 24_000

@Composable
fun ChatMarkdown(
    content: String,
    contentIdentity: Any = content,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!fitsDirectTextField(content)) {
        LongFormattedChatMarkdown(
            content = content,
            contentIdentity = contentIdentity,
            isStreaming = isStreaming,
            modifier = modifier
        )
    } else {
        ShortChatMarkdown(
            content = content,
            contentIdentity = contentIdentity,
            isStreaming = isStreaming,
            modifier = modifier
        )
    }
}

@Composable
private fun LongFormattedChatMarkdown(
    content: String,
    contentIdentity: Any,
    isStreaming: Boolean,
    modifier: Modifier
) {
    val renderedContent = rememberPresentedStreamText(
        received = content,
        isTerminal = !isStreaming,
        contentIdentity = contentIdentity
    )
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val highlightsBuilder = remember(isDarkTheme) {
        Highlights.Builder().theme(SyntaxThemes.atom(isDarkTheme))
    }
    val copyCodeToClipboard: (String) -> Unit = remember(clipboard, scope) {
        { code ->
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(CLIPBOARD_LABEL_CODE, code)))
            }
        }
    }
    val segments = remember(renderedContent) {
        splitRichMessageSegments(renderedContent)
    }
    val codeStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 19.sp
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEachIndexed { index, segment ->
            when (segment) {
                is RichMessageSegment.Markdown -> {
                    val proseSlices = remember(segment.content) {
                        splitMarkdownForBoundedRender(segment.content)
                    }
                    proseSlices.forEachIndexed { sliceIndex, slice ->
                        if (fitsDirectTextField(slice)) {
                            ShortChatMarkdown(
                                content = slice,
                                contentIdentity = "$contentIdentity-md-$index-$sliceIndex",
                                isStreaming = isStreaming && index == segments.lastIndex && sliceIndex == proseSlices.lastIndex,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LargeMessageText(
                                text = slice,
                                isStreaming = isStreaming && index == segments.lastIndex && sliceIndex == proseSlices.lastIndex,
                                contentIdentity = "$contentIdentity-lg-$index-$sliceIndex",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                is RichMessageSegment.CodeBlock -> {
                    CodeBlockWithCopy(
                        code = segment.code,
                        language = segment.language,
                        codeIdentity = "$contentIdentity-code-$index",
                        isStreaming = isStreaming && !segment.isClosed && index == segments.lastIndex,
                        onCopyCode = copyCodeToClipboard,
                        codeStyle = codeStyle,
                        highlightsBuilder = highlightsBuilder
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortChatMarkdown(
    content: String,
    contentIdentity: Any,
    isStreaming: Boolean,
    modifier: Modifier
) {
    val renderedContent = rememberPresentedStreamText(
        received = content,
        isTerminal = !isStreaming,
        contentIdentity = contentIdentity
    )
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val parsed = remember(renderedContent) {
        ChatMarkdownCache.cached(renderedContent) ?: parseChatMarkdown(renderedContent).also {
            ChatMarkdownCache.store(renderedContent, it)
        }
    }
    val displayMathNonce = remember(contentIdentity) { DISPLAY_MATH_NONCE }
    val highlightsBuilder = remember(isDarkTheme) {
        Highlights.Builder().theme(SyntaxThemes.atom(isDarkTheme))
    }
    val combinedMarkdown = remember(parsed.blocks, displayMathNonce) {
        buildCombinedMarkdown(parsed.blocks, displayMathNonce)
    }
    val inlineMathByPlaceholder = remember(parsed.inlineMath) {
        parsed.inlineMath.associateBy { it.placeholder }
    }
    val displayMathByPlaceholder = remember(parsed.blocks, displayMathNonce) {
        parsed.blocks
            .filterIsInstance<ChatMarkdownBlock.DisplayMath>()
            .mapIndexed { index, block ->
                createDisplayMathPlaceholder(index, displayMathNonce) to block
            }
            .toMap()
    }
    val annotator = remember(inlineMathByPlaceholder) {
        markdownAnnotator { source, child ->
            val text = source.substring(child.startOffset, child.endOffset)
            if (!containsInlineMathPlaceholder(text)) {
                false
            } else {
                appendTextWithInlineMath(this, text, inlineMathByPlaceholder)
                true
            }
        }
    }
    val inlineContent = remember(parsed.inlineMath) {
        parsed.inlineMath.associate { token ->
            token.placeholder to InlineTextContent(
                placeholder = Placeholder(
                    width = inlineMathWidth(token.tex),
                    height = inlineMathHeight(token.tex),
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                )
            ) {
                InlineMathView(token.tex)
            }
        }
    }
    val copyCodeToClipboard: (String) -> Unit = remember(clipboard, scope) {
        { code ->
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(CLIPBOARD_LABEL_CODE, code)))
            }
        }
    }
    val components = remember(highlightsBuilder, copyCodeToClipboard, displayMathByPlaceholder, annotator) {
        markdownComponents(
            codeBlock = {
                MarkdownCodeBlock(it.content, it.node, it.typography.code) { code, language, style ->
                    CodeBlockWithCopy(
                        code = code,
                        language = language,
                        codeIdentity = "$contentIdentity-cb-${it.node.startOffset}",
                        isStreaming = isStreaming,
                        onCopyCode = copyCodeToClipboard,
                        codeStyle = style,
                        highlightsBuilder = highlightsBuilder
                    )
                }
            },
            codeFence = {
                MarkdownCodeFence(it.content, it.node, it.typography.code) { code, language, style ->
                    CodeBlockWithCopy(
                        code = code,
                        language = language,
                        codeIdentity = "$contentIdentity-cf-${it.node.startOffset}",
                        isStreaming = isStreaming,
                        onCopyCode = copyCodeToClipboard,
                        codeStyle = style,
                        highlightsBuilder = highlightsBuilder
                    )
                }
            },
            paragraph = { model ->
                val paragraphText = extractNodeText(model.content, model.node).trim()
                val displayMathBlocks = resolveDisplayMathParagraph(
                    paragraphText = paragraphText,
                    displayMathByPlaceholder = displayMathByPlaceholder
                )
                if (displayMathBlocks != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                    ) {
                        displayMathBlocks.forEach { displayMath ->
                            DisplayMathView(
                                tex = displayMath.tex,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wrapContentHeight()
                            )
                        }
                    }
                } else {
                    DefaultParagraph(model.content, model.node, model.typography.paragraph, annotator)
                }
            }
        )
    }
    key(contentIdentity) {
        val markdownState = rememberMarkdownState(
            content = combinedMarkdown,
            retainState = true
        )
        val animations = markdownAnimations(animateTextSize = { this })

        Markdown(
            markdownState = markdownState,
            inlineContent = markdownInlineContent(inlineContent),
            annotator = annotator,
            components = components,
            typography = chatMarkdownTypography(),
            animations = animations,
            modifier = modifier
        )
    }
}

@Composable
private fun CodeBlockWithCopy(
    code: String,
    language: String?,
    codeIdentity: Any,
    isStreaming: Boolean,
    onCopyCode: (String) -> Unit,
    codeStyle: TextStyle,
    highlightsBuilder: Highlights.Builder
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor = if (isDarkTheme) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val headerColor = if (isDarkTheme) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
    }
    val label = displayLanguageLabel(language) ?: stringResource(R.string.code)
    val totalLines = remember(code) { countCodeLines(code) }
    val isCollapsible = totalLines > CODE_BLOCK_COLLAPSE_THRESHOLD_LINES && !isStreaming
    var isExpanded by rememberSaveable(codeIdentity) { mutableStateOf(false) }
    var copied by remember(codeIdentity) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_FEEDBACK_DURATION_MS)
            copied = false
        }
    }

    val displayedCode = remember(code, isCollapsible, isExpanded, isStreaming, totalLines) {
        when {
            isStreaming && totalLines > CODE_BLOCK_COLLAPSE_THRESHOLD_LINES -> {
                code.split('\n').takeLast(CODE_BLOCK_PREVIEW_LINES).joinToString("\n")
            }

            isCollapsible && !isExpanded -> {
                code.split('\n').take(CODE_BLOCK_PREVIEW_LINES).joinToString("\n")
            }

            else -> code
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("code_block_card"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        tonalElevation = if (isDarkTheme) 0.dp else 1.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkTheme) 0.55f else 0.7f)
        )
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerColor)
                    .padding(start = 14.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (totalLines >= 2) {
                        Text(
                            text = " · ${stringResource(R.string.code_lines_count, totalLines)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
                TextButton(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("copy_code_button"),
                    onClick = {
                        onCopyCode(code)
                        copied = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "copy state"
                    ) { isCopied ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(if (isCopied) R.string.copied else R.string.copy_code),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            HighlightedCodeContent(
                code = displayedCode,
                language = language,
                style = codeStyle.copy(
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                highlightsBuilder = highlightsBuilder
            )
            if (isCollapsible) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                TextButton(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("toggle_code_expand_button"),
                    onClick = { isExpanded = !isExpanded },
                    shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isExpanded) {
                            stringResource(R.string.collapse_code)
                        } else {
                            stringResource(R.string.show_all_code_lines, totalLines)
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightedCodeContent(
    code: String,
    language: String?,
    style: TextStyle,
    highlightsBuilder: Highlights.Builder
) {
    val highlightedCode by produceState(
        initialValue = AnnotatedString(code),
        key1 = code,
        key2 = language,
        key3 = highlightsBuilder
    ) {
        value = withContext(Dispatchers.Default) {
            buildHighlightedAnnotatedString(code, language, highlightsBuilder)
        }
    }
    val chunkRanges = remember(code) { codeChunkRanges(code) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        chunkRanges.forEach { range ->
            val endExclusive = (range.last + 1).coerceAtMost(highlightedCode.length)
            val start = range.first.coerceIn(0, endExclusive)
            Text(
                text = highlightedCode.subSequence(start, endExclusive),
                style = style,
                softWrap = false
            )
        }
    }
}

private fun buildHighlightedAnnotatedString(
    code: String,
    language: String?,
    highlightsBuilder: Highlights.Builder
): AnnotatedString {
    if (code.isEmpty() || code.length > MAX_HIGHLIGHT_CHARS) {
        return AnnotatedString(code)
    }
    val syntaxLanguage = resolveSyntaxLanguage(language)
    val codeHighlights = runCatching {
        highlightsBuilder
            .code(code)
            .let { if (syntaxLanguage != null) it.language(syntaxLanguage) else it }
            .build()
            .getHighlights()
    }.getOrDefault(emptyList())

    return AnnotatedString.Builder(code).apply {
        codeHighlights.forEach { highlight ->
            val start = highlight.location.start.coerceIn(0, code.length)
            val end = highlight.location.end.coerceIn(start, code.length)
            if (start == end) return@forEach
            val spanStyle = when (highlight) {
                is ColorHighlight -> SpanStyle(color = Color(highlight.rgb).copy(alpha = 1f))
                is BoldHighlight -> SpanStyle(fontWeight = FontWeight.Bold)
            }
            addStyle(
                style = spanStyle,
                start = start,
                end = end
            )
        }
    }.toAnnotatedString()
}

private fun appendTextWithInlineMath(
    builder: androidx.compose.ui.text.AnnotatedString.Builder,
    text: String,
    inlineMathByPlaceholder: Map<String, InlineMathToken>
) {
    var cursor = 0
    while (cursor < text.length) {
        val nextToken = inlineMathByPlaceholder.keys
            .mapNotNull { placeholder ->
                val start = text.indexOf(placeholder, cursor)
                if (start == -1) null else placeholder to start
            }
            .minByOrNull { it.second }

        if (nextToken == null) {
            builder.append(text.substring(cursor))
            return
        }

        val (placeholder, start) = nextToken
        if (start > cursor) {
            builder.append(text.substring(cursor, start))
        }
        builder.appendInlineContent(placeholder, "[math]")
        cursor = start + placeholder.length
    }
}

private fun inlineMathWidth(tex: String) = (tex.length.coerceIn(2, 24) * 0.55f).em

private fun inlineMathHeight(tex: String) = when {
    tex.containsDisplaySizedMath() -> 3.2.em
    tex.containsSuperscriptOrSubscriptMath() -> 2.1.em
    else -> 1.6.em
}

private fun resolveDisplayMathParagraph(
    paragraphText: String,
    displayMathByPlaceholder: Map<String, ChatMarkdownBlock.DisplayMath>
): List<ChatMarkdownBlock.DisplayMath>? {
    if (paragraphText.isEmpty()) return null

    val placeholders = displayMathByPlaceholder.keys
        .filter(paragraphText::contains)
    if (placeholders.isEmpty()) return null

    val nonPlaceholderText = placeholders.fold(paragraphText) { current, placeholder ->
        current.replace(placeholder, " ")
    }
    if (nonPlaceholderText.isNotBlank()) return null

    return placeholders.mapNotNull(displayMathByPlaceholder::get)
}

private fun String.containsDisplaySizedMath(): Boolean = listOf(
    "\\frac",
    "\\dfrac",
    "\\tfrac",
    "\\sum",
    "\\prod",
    "\\int",
    "\\oint",
    "\\lim",
    "\\begin",
    "\\left",
    "\\right",
    "\\over"
).any(::contains)

private fun String.containsSuperscriptOrSubscriptMath(): Boolean = contains('^') || contains('_')

internal fun buildCombinedMarkdown(
    blocks: List<ChatMarkdownBlock>,
    nonce: String = DISPLAY_MATH_PLACEHOLDER_TEST_NONCE
): String = buildString {
    var displayMathIndex = 0
    blocks.forEach { block ->
        when (block) {
            is ChatMarkdownBlock.Markdown -> append(block.content)

            is ChatMarkdownBlock.DisplayMath -> appendDisplayMathPlaceholder(
                createDisplayMathPlaceholder(displayMathIndex++, nonce)
            )
        }
    }
}

private fun StringBuilder.appendDisplayMathPlaceholder(placeholder: String) {
    val linePrefix = currentLinePrefix().orEmpty()
    if (!isEmpty() && !endsWithBlankLine()) {
        if (last() != '\n') {
            appendLine()
        }
        appendLine()
    }
    if (linePrefix.isNotEmpty()) {
        append(linePrefix)
    }
    append(placeholder)
    appendLine()
    appendLine()
}

private fun StringBuilder.endsWithBlankLine(): Boolean = length >= 2 && this[length - 1] == '\n' && this[length - 2] == '\n'

private fun StringBuilder.currentLinePrefix(): String? {
    val lineStart = lastIndexOf('\n').let { if (it == -1) 0 else it + 1 }
    if (lineStart == length) return ""

    val currentLine = substring(lineStart, length)
    return currentLine.takeIf { line ->
        line.all { character ->
            character == ' ' || character == '\t' || character == '>'
        }
    }
}

private fun createDisplayMathPlaceholder(
    index: Int,
    nonce: String
): String = "\uE000$DISPLAY_MATH_PLACEHOLDER_PREFIX${nonce}_$index$DISPLAY_MATH_PLACEHOLDER_SUFFIX\uE001"

@Composable
private fun chatMarkdownTypography() = markdownTypography(
    h1 = MaterialTheme.typography.headlineMedium,
    h2 = MaterialTheme.typography.headlineSmall,
    h3 = MaterialTheme.typography.titleLarge,
    h4 = MaterialTheme.typography.titleMedium,
    h5 = MaterialTheme.typography.titleSmall,
    h6 = MaterialTheme.typography.labelLarge,
    text = MaterialTheme.typography.bodyMedium,
    paragraph = MaterialTheme.typography.bodyMedium,
    ordered = MaterialTheme.typography.bodyMedium,
    bullet = MaterialTheme.typography.bodyMedium,
    list = MaterialTheme.typography.bodyMedium,
    code = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    inlineCode = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        background = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
    )
)

@Composable
private fun DefaultParagraph(
    content: String,
    node: org.intellij.markdown.ast.ASTNode,
    style: TextStyle,
    annotator: MarkdownAnnotator
) {
    MarkdownParagraph(
        content,
        node,
        Modifier,
        style,
        annotatorSettings(
            LocalMarkdownTypography.current.textLink,
            LocalMarkdownTypography.current.inlineCode.toSpanStyle(),
            annotator,
            LocalReferenceLinkHandler.current,
            LocalUriHandler.current,
            null
        )
    )
}

private fun extractNodeText(
    content: String,
    node: org.intellij.markdown.ast.ASTNode
): String = content.substring(node.startOffset, node.endOffset)
