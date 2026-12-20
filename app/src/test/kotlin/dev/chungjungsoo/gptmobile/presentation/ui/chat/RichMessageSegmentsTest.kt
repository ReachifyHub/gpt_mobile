package dev.chungjungsoo.gptmobile.presentation.ui.chat

import dev.snipme.highlights.model.SyntaxLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMessageSegmentsTest {

    @Test
    fun `splits prose and fenced code blocks cleanly`() {
        val message = """
            Here is a Godot script:

            ```gdscript
            extends Node2D

            func _ready():
                print("hi")
            ```

            Let me know if you want changes.
        """.trimIndent()

        val segments = splitRichMessageSegments(message)

        assertEquals(3, segments.size)
        assertTrue(segments[0] is RichMessageSegment.Markdown)
        val codeBlock = segments[1] as RichMessageSegment.CodeBlock
        assertEquals("gdscript", codeBlock.language)
        assertTrue(codeBlock.isClosed)
        assertEquals("extends Node2D\n\nfunc _ready():\n    print(\"hi\")", codeBlock.code)
        assertTrue(segments[2] is RichMessageSegment.Markdown)
    }

    @Test
    fun `keeps unclosed streaming fence as its own code block`() {
        val message = "Starting code:\n```kotlin\nfun hello() {\n    println(\"hi\")"

        val segments = splitRichMessageSegments(message)

        assertEquals(2, segments.size)
        val codeBlock = segments[1] as RichMessageSegment.CodeBlock
        assertEquals("kotlin", codeBlock.language)
        assertFalse(codeBlock.isClosed)
        assertEquals("fun hello() {\n    println(\"hi\")", codeBlock.code)
    }

    @Test
    fun `handles tilde fence and nested shorter backticks`() {
        val message = """
            ````markdown
            Example:
            ```py
            print(1)
            ```
            ````
        """.trimIndent()

        val segments = splitRichMessageSegments(message)

        assertEquals(1, segments.size)
        val block = segments.single() as RichMessageSegment.CodeBlock
        assertEquals("markdown", block.language)
        assertTrue(block.isClosed)
        assertTrue(block.code.contains("```py"))
    }

    @Test
    fun `maps common language aliases and display labels`() {
        assertEquals(SyntaxLanguage.PYTHON, resolveSyntaxLanguage("gdscript"))
        assertEquals(SyntaxLanguage.PYTHON, resolveSyntaxLanguage("gd"))
        assertEquals(SyntaxLanguage.PYTHON, resolveSyntaxLanguage("py"))
        assertEquals(SyntaxLanguage.KOTLIN, resolveSyntaxLanguage("kt"))
        assertEquals(SyntaxLanguage.JAVASCRIPT, resolveSyntaxLanguage("js"))
        assertEquals(SyntaxLanguage.TYPESCRIPT, resolveSyntaxLanguage("tsx"))
        assertEquals(SyntaxLanguage.SHELL, resolveSyntaxLanguage("bash"))
        assertEquals(SyntaxLanguage.CSHARP, resolveSyntaxLanguage("c#"))
        assertEquals(SyntaxLanguage.CPP, resolveSyntaxLanguage("c++"))
        assertEquals(SyntaxLanguage.RUST, resolveSyntaxLanguage("rs"))
        assertEquals(SyntaxLanguage.GO, resolveSyntaxLanguage("golang"))

        assertEquals("GDScript", displayLanguageLabel("gdscript"))
        assertEquals("C++", displayLanguageLabel("cpp"))
        assertEquals("C#", displayLanguageLabel("cs"))
        assertEquals("JavaScript", displayLanguageLabel("js"))
        assertEquals("Kotlin", displayLanguageLabel("kt"))
    }

    @Test
    fun `chunks long code blocks safely without losing lines`() {
        val code = (1..100).joinToString("\n") { "var line_$it = $it" }

        val ranges = codeChunkRanges(code, maxLines = 32, maxChars = 3_200)

        assertTrue(ranges.size >= 4)
        val reconstructed = ranges.joinToString("\n") { code.substring(it.first, it.last + 1) }
        assertEquals(code, reconstructed)
    }

    @Test
    fun `splits oversized markdown prose into bounded slices`() {
        val paragraph = "This is a paragraph explaining Godot signals and node lifecycle."
        val longProse = (1..60).joinToString("\n\n") { "$it. $paragraph" }

        val slices = splitMarkdownForBoundedRender(longProse)

        assertTrue(slices.size > 1)
        assertTrue(slices.all { fitsDirectTextField(it) })
    }
}
