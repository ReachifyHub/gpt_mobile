package dev.chungjungsoo.gptmobile.presentation.ui.chat

import dev.snipme.highlights.model.SyntaxLanguage
import java.util.Locale

internal sealed interface RichMessageSegment {
    data class Markdown(val content: String) : RichMessageSegment

    data class CodeBlock(
        val language: String?,
        val code: String,
        val isClosed: Boolean
    ) : RichMessageSegment
}

private const val MAX_RICH_FENCE_INDENT = 3
private const val CODE_CHUNK_MAX_LINES = 32
private const val CODE_CHUNK_MAX_CHARS = 3_200

/**
 * Splits a markdown message into alternating prose and fenced code block segments.
 * Handles backtick/tilde fences, 0–3 leading spaces, longer closing fences, and
 * unclosed fences produced while a response is still streaming.
 */
internal fun splitRichMessageSegments(content: String): List<RichMessageSegment> {
    if (content.isEmpty()) return emptyList()

    val normalized = if ('\r' in content) content.replace("\r\n", "\n").replace('\r', '\n') else content
    val segments = mutableListOf<RichMessageSegment>()
    val proseBuffer = StringBuilder()
    var index = 0

    while (index < normalized.length) {
        val lineEnd = normalized.indexOf('\n', index).let { if (it == -1) normalized.length else it }
        val line = normalized.substring(index, lineEnd)
        val opening = parseOpeningFence(line)

        if (opening != null) {
            if (proseBuffer.isNotBlank()) {
                segments += RichMessageSegment.Markdown(proseBuffer.toString())
            }
            proseBuffer.clear()

            val codeBuffer = StringBuilder()
            var cursor = if (lineEnd < normalized.length) lineEnd + 1 else normalized.length
            var isClosed = false

            while (cursor < normalized.length) {
                val innerEnd = normalized.indexOf('\n', cursor).let { if (it == -1) normalized.length else it }
                val innerLine = normalized.substring(cursor, innerEnd)
                if (isClosingFence(innerLine, opening.marker, opening.length)) {
                    isClosed = true
                    cursor = if (innerEnd < normalized.length) innerEnd + 1 else normalized.length
                    break
                }
                if (codeBuffer.isNotEmpty()) {
                    codeBuffer.append('\n')
                }
                codeBuffer.append(innerLine)
                cursor = if (innerEnd < normalized.length) innerEnd + 1 else normalized.length
            }

            segments += RichMessageSegment.CodeBlock(
                language = opening.language,
                code = codeBuffer.toString(),
                isClosed = isClosed
            )
            index = cursor
        } else {
            proseBuffer.append(line)
            if (lineEnd < normalized.length) {
                proseBuffer.append('\n')
                index = lineEnd + 1
            } else {
                index = normalized.length
            }
        }
    }

    if (proseBuffer.isNotBlank()) {
        segments += RichMessageSegment.Markdown(proseBuffer.toString())
    }
    return segments
}

/**
 * Splits a long markdown prose segment into safe slices that each satisfy [fitsDirectTextField],
 * preferring blank-line paragraph boundaries so formatting stays intact.
 */
internal fun splitMarkdownForBoundedRender(markdown: String): List<String> {
    if (markdown.isBlank()) return emptyList()
    if (fitsDirectTextField(markdown)) return listOf(markdown)

    val paragraphs = markdown.split(Regex("\\n{2,}"))
        .map { it.trim('\n') }
        .filter { it.isNotBlank() }

    val chunks = mutableListOf<String>()
    val current = StringBuilder()

    fun flushCurrent() {
        if (current.isNotEmpty()) {
            chunks += current.toString()
            current.clear()
        }
    }

    paragraphs.forEach { paragraph ->
        val candidate = if (current.isEmpty()) paragraph else "$current\n\n$paragraph"
        if (fitsDirectTextField(candidate)) {
            current.clear()
            current.append(candidate)
            return@forEach
        }

        flushCurrent()

        if (fitsDirectTextField(paragraph)) {
            current.append(paragraph)
        } else {
            chunks += splitOversizedParagraphByLines(paragraph)
        }
    }

    flushCurrent()
    return chunks
}

private fun splitOversizedParagraphByLines(paragraph: String): List<String> {
    val lines = paragraph.split('\n')
    val chunks = mutableListOf<String>()
    val current = StringBuilder()

    lines.forEach { line ->
        val candidate = if (current.isEmpty()) line else "$current\n$line"
        if (fitsDirectTextField(candidate)) {
            current.clear()
            current.append(candidate)
        } else {
            if (current.isNotEmpty()) {
                chunks += current.toString()
                current.clear()
            }
            if (fitsDirectTextField(line)) {
                current.append(line)
            } else {
                var offset = 0
                while (offset < line.length) {
                    val end = (offset + DIRECT_FIELD_MAX_CHARS).coerceAtMost(line.length)
                    chunks += line.substring(offset, end)
                    offset = end
                }
            }
        }
    }

    if (current.isNotEmpty()) {
        chunks += current.toString()
    }
    return chunks
}

/**
 * Slices code into line-aligned ranges `(startOffset, endOffsetExclusive)` where each slice
 * stays safely within Compose's text layout constraint limit.
 */
internal fun codeChunkRanges(
    code: String,
    maxLines: Int = CODE_CHUNK_MAX_LINES,
    maxChars: Int = CODE_CHUNK_MAX_CHARS
): List<IntRange> {
    if (code.isEmpty()) return listOf(0 until 0)

    val ranges = mutableListOf<IntRange>()
    var chunkStart = 0
    var linesInChunk = 0
    var index = 0

    while (index < code.length) {
        val nextNewline = code.indexOf('\n', index)
        val lineEnd = if (nextNewline == -1) code.length else nextNewline
        val lineLength = lineEnd - index

        if (lineLength > maxChars) {
            if (index > chunkStart) {
                ranges += chunkStart until (index - 1).coerceAtLeast(chunkStart)
                chunkStart = index
                linesInChunk = 0
            }
            var sliceStart = index
            while (sliceStart < lineEnd) {
                val sliceEnd = (sliceStart + maxChars).coerceAtMost(lineEnd)
                ranges += sliceStart until sliceEnd
                sliceStart = sliceEnd
            }
            chunkStart = if (nextNewline == -1) code.length else nextNewline + 1
            linesInChunk = 0
            index = chunkStart
            continue
        }

        val candidateChars = lineEnd - chunkStart
        val candidateLines = linesInChunk + 1
        if (index > chunkStart && (candidateChars > maxChars || candidateLines > maxLines)) {
            ranges += chunkStart until (index - 1).coerceAtLeast(chunkStart)
            chunkStart = index
            linesInChunk = 1
        } else {
            linesInChunk = candidateLines
        }

        index = if (nextNewline == -1) code.length else nextNewline + 1
    }

    if (chunkStart < code.length) {
        ranges += chunkStart until code.length
    }
    return ranges
}

internal fun countCodeLines(code: String): Int {
    if (code.isEmpty()) return 0
    var count = 1
    for (i in code.indices) {
        if (code[i] == '\n') count++
    }
    return count
}

internal fun resolveSyntaxLanguage(rawLanguage: String?): SyntaxLanguage? {
    val token = rawLanguage?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    val mapped = LANGUAGE_ALIASES[token]
    if (mapped != null) return mapped
    return SyntaxLanguage.getByName(token)
}

internal fun displayLanguageLabel(rawLanguage: String?): String? {
    val token = rawLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return DISPLAY_LANGUAGE_NAMES[token.lowercase(Locale.ROOT)] ?: token
}

private data class OpeningFence(
    val marker: Char,
    val length: Int,
    val language: String?
)

private fun parseOpeningFence(line: String): OpeningFence? {
    var index = 0
    while (index < line.length && index < MAX_RICH_FENCE_INDENT && line[index] == ' ') {
        index++
    }
    if (index >= line.length) return null
    val marker = line[index]
    if (marker != '`' && marker != '~') return null

    var end = index
    while (end < line.length && line[end] == marker) {
        end++
    }
    val fenceLength = end - index
    if (fenceLength < 3) return null

    val info = line.substring(end).trim()
    // Per CommonMark, backtick info strings cannot contain backticks (that's inline code).
    if (marker == '`' && '`' in info) return null

    val language = info.split(' ', '\t', ',', ';', '{', '}').firstOrNull { it.isNotBlank() }
    return OpeningFence(marker = marker, length = fenceLength, language = language)
}

private fun isClosingFence(line: String, marker: Char, openingLength: Int): Boolean {
    var index = 0
    while (index < line.length && index < MAX_RICH_FENCE_INDENT && line[index] == ' ') {
        index++
    }
    var end = index
    while (end < line.length && line[end] == marker) {
        end++
    }
    if (end - index < openingLength) return false
    for (cursor in end until line.length) {
        if (line[cursor] != ' ' && line[cursor] != '\t') return false
    }
    return true
}

private val LANGUAGE_ALIASES: Map<String, SyntaxLanguage> = mapOf(
    "gd" to SyntaxLanguage.PYTHON,
    "gdscript" to SyntaxLanguage.PYTHON,
    "godot" to SyntaxLanguage.PYTHON,
    "py" to SyntaxLanguage.PYTHON,
    "python3" to SyntaxLanguage.PYTHON,
    "pyi" to SyntaxLanguage.PYTHON,
    "kt" to SyntaxLanguage.KOTLIN,
    "kts" to SyntaxLanguage.KOTLIN,
    "js" to SyntaxLanguage.JAVASCRIPT,
    "jsx" to SyntaxLanguage.JAVASCRIPT,
    "mjs" to SyntaxLanguage.JAVASCRIPT,
    "cjs" to SyntaxLanguage.JAVASCRIPT,
    "node" to SyntaxLanguage.JAVASCRIPT,
    "ts" to SyntaxLanguage.TYPESCRIPT,
    "tsx" to SyntaxLanguage.TYPESCRIPT,
    "mts" to SyntaxLanguage.TYPESCRIPT,
    "cts" to SyntaxLanguage.TYPESCRIPT,
    "cs" to SyntaxLanguage.CSHARP,
    "c#" to SyntaxLanguage.CSHARP,
    "c++" to SyntaxLanguage.CPP,
    "cc" to SyntaxLanguage.CPP,
    "cxx" to SyntaxLanguage.CPP,
    "hpp" to SyntaxLanguage.CPP,
    "hh" to SyntaxLanguage.CPP,
    "hxx" to SyntaxLanguage.CPP,
    "h++" to SyntaxLanguage.CPP,
    "h" to SyntaxLanguage.C,
    "objc" to SyntaxLanguage.C,
    "obj-c" to SyntaxLanguage.C,
    "objective-c" to SyntaxLanguage.C,
    "sh" to SyntaxLanguage.SHELL,
    "bash" to SyntaxLanguage.SHELL,
    "zsh" to SyntaxLanguage.SHELL,
    "fish" to SyntaxLanguage.SHELL,
    "console" to SyntaxLanguage.SHELL,
    "terminal" to SyntaxLanguage.SHELL,
    "rs" to SyntaxLanguage.RUST,
    "rb" to SyntaxLanguage.RUBY,
    "golang" to SyntaxLanguage.GO,
    "coffee" to SyntaxLanguage.COFFEESCRIPT,
    "pl" to SyntaxLanguage.PERL,
    "pm" to SyntaxLanguage.PERL
)

private val DISPLAY_LANGUAGE_NAMES: Map<String, String> = mapOf(
    "gd" to "GDScript",
    "gdscript" to "GDScript",
    "gdshader" to "GDShader",
    "glsl" to "GLSL",
    "hlsl" to "HLSL",
    "py" to "Python",
    "python" to "Python",
    "python3" to "Python",
    "kt" to "Kotlin",
    "kts" to "Kotlin",
    "kotlin" to "Kotlin",
    "js" to "JavaScript",
    "jsx" to "JSX",
    "javascript" to "JavaScript",
    "ts" to "TypeScript",
    "tsx" to "TSX",
    "typescript" to "TypeScript",
    "java" to "Java",
    "cs" to "C#",
    "c#" to "C#",
    "csharp" to "C#",
    "c" to "C",
    "cpp" to "C++",
    "c++" to "C++",
    "cc" to "C++",
    "rs" to "Rust",
    "rust" to "Rust",
    "go" to "Go",
    "golang" to "Go",
    "rb" to "Ruby",
    "ruby" to "Ruby",
    "php" to "PHP",
    "swift" to "Swift",
    "dart" to "Dart",
    "sh" to "Shell",
    "bash" to "Bash",
    "zsh" to "Zsh",
    "shell" to "Shell",
    "powershell" to "PowerShell",
    "ps1" to "PowerShell",
    "sql" to "SQL",
    "json" to "JSON",
    "jsonc" to "JSON",
    "xml" to "XML",
    "html" to "HTML",
    "css" to "CSS",
    "scss" to "SCSS",
    "yaml" to "YAML",
    "yml" to "YAML",
    "toml" to "TOML",
    "md" to "Markdown",
    "markdown" to "Markdown",
    "dockerfile" to "Dockerfile",
    "gradle" to "Gradle",
    "groovy" to "Groovy",
    "lua" to "Lua"
)
