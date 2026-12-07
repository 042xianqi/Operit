package com.ai.assistance.operit.data.theme.script

import com.ai.assistance.operit.data.theme.script.authoring.ThemeContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTextDecoratorsTest {
    @Test fun appliesOnlyTheDeclaredMessageTypeAndMatchesEveryNonemptyOccurrence() {
        val rules = decode(rule("dialogue", "userMessage", """{"source":"“[^”]+”","flags":""}"""))
        val text = MessageTextBlock("甲“🙂”乙“对话”丙")
        assertTrue(rules.hasRules(MessageTextType.User))
        assertFalse(rules.hasRules(MessageTextType.Ai))
        assertEquals(listOf("“🙂”", "“对话”"), rules.match(MessageTextType.User, text).map { text.text.substring(it.start, it.end) })
        assertTrue(rules.match(MessageTextType.Ai, text).isEmpty())
    }

    @Test fun mergesMatchingRulesPerPropertyWithStableDeclarationOrder() {
        val rules = decode(
            rule("aside", match = """{"markdown":"emphasis"}""", style = """{"fontStyle":"italic","family":"serif","color":"#202020"}"""),
            rule("speechA", match = """{"source":"xyz","flags":""}""", style = """{"color":"#CBCBCB","scale":1.2,"weight":700,"stroke":{"width":1.5}}""", priority = 10),
            rule("speechB", match = """{"source":"y","flags":"g"}""", style = """{"color":"#444444","letterSpacing":0.5}""", priority = 10),
        )
        val result = rules.match(MessageTextType.Ai, MessageTextBlock("axyzb", listOf(DecorationTextRange(0, 5))))
        assertEquals(listOf(0, 1, 2, 3, 4), result.map { it.start })
        assertTrue(result.all { it.style.fontStyle == "italic" && it.style.family == "serif" })
        val overlap = result[2].style
        assertEquals("#444444", overlap.color)
        assertEquals(700, overlap.weight)
        assertEquals(1.2f, overlap.scale)
        assertEquals(0.5f, overlap.letterSpacing)
        assertEquals(1.5f, overlap.stroke?.width)
    }

    @Test fun ignoresZeroWidthMatchesAndKeepsNativeInlineRanges() {
        val rules = decode(
            rule("start", match = """{"source":"^","flags":"gu"}"""),
            rule("always", match = """{"source":".","flags":"gu"}"""),
        )
        val result = rules.match(MessageTextType.Ai, MessageTextBlock("😀XY", protected = listOf(DecorationTextRange(2, 3))))
        assertEquals(listOf(0 to 2, 3 to 4), result.map { it.start to it.end })
    }

    @Test fun rejectsExpensiveCountedRepeatsBeforeCompilingAndCapsProgramSize() {
        for (pattern in listOf("((x{500}){500}){500}", "[ab]{512}y")) {
            val failure = assertThrows(ThemeContractException::class.java) {
                decode(rule("repeat", match = """{"source":"$pattern","flags":"g"}"""))
            }
            assertEquals(listOf("repeat", "match"), failure.path)
            assertTrue(failure.reason.contains("budget"))
        }
        assertEquals(1, decode(rule("repeat", match = """{"source":"a{2,5}","flags":"g"}""")).match(
            MessageTextType.Ai, MessageTextBlock("aaaa"),
        ).size)
    }

    @Test fun cancelledWorkDoesNotPublishAnIncompleteResult() {
        val rules = decode(rule("sample", match = """{"source":".","flags":"g"}"""))
        val block = MessageTextBlock("abcdef")
        var checks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            rules.match(MessageTextType.Ai, block) {
                if (++checks == 3) throw java.util.concurrent.CancellationException()
            }
        }
        assertEquals(null, rules.cached(MessageTextType.Ai, block))
        assertEquals(listOf(0 to 6), rules.match(MessageTextType.Ai, block).map { it.start to it.end })
    }

    @Test fun decoratesTheCurrentBlockAfterAClosingDelimiterAndReusesOtherBlocks() {
        val rules = decode(rule("speech", match = """{"source":"“[^”]+”","flags":"g"}"""))
        val complete = MessageTextBlock("“前段”")
        val first = rules.match(MessageTextType.Ai, complete)
        assertTrue(rules.match(MessageTextType.Ai, MessageTextBlock("“尾段")).isEmpty())
        assertEquals(1, rules.match(MessageTextType.Ai, MessageTextBlock("“尾段”")).size)
        assertSame(first, rules.cached(MessageTextType.Ai, complete.copy()))
    }

    @Test fun combinesSupportedFlagsAndMatchesUnicodeText() {
        val rules = decode(rule("flags", match = """{"source":"^ab.中","flags":"imsu"}"""))
        val result = rules.match(MessageTextType.Ai, MessageTextBlock("start\nAB\n中\n"))
        assertEquals(listOf(6 to 10), result.map { it.start to it.end })
    }

    @Test fun namesTheRuleAndFieldWhenRejectingUnsupportedRegExp() {
        for (regex in listOf("""{"source":"a(?=b)","flags":"g"}""", """{"source":"(.)\\1","flags":""}""", """{"source":"abc","flags":"y"}""")) {
            val failure = assertThrows(ThemeContractException::class.java) { decode(rule("unsupported", match = regex)) }
            assertEquals(listOf("unsupported", "match"), failure.path)
        }
    }

    @Test fun validatesTypeNamesPrioritiesAndStyleRanges() {
        val cases = listOf(
            rule("bad_type", "label") to listOf("bad_type", "type"),
            rule("bad_style", style = """{"scale":3}""") to listOf("bad_style", "style", "scale"),
            rule("bad_font", style = """{"family":"asset:missing"}""") to listOf("bad_font", "style", "family"),
            rule("bad_height", style = """{"lineHeight":2}""") to listOf("bad_height", "style", "lineHeight"),
            rule("bad_priority").replace("\"priority\":0", "\"priority\":\"10\"") to listOf("bad_priority", "priority"),
        )
        for ((source, path) in cases) {
            assertEquals(path, assertThrows(ThemeContractException::class.java) { decode(source) }.path)
        }
        assertThrows(ThemeContractException::class.java) { decode(rule("repeat"), rule("repeat")) }
    }

    @Test fun boundsLongBlocksAndEvictsOldEntries() {
        val rules = decode(rule("sample", match = """{"source":".","flags":"g"}"""))
        val long = MessageTextBlock("x".repeat(ThemeTextDecorators.MAX_BLOCK_CHARS + 1))
        assertTrue(rules.match(MessageTextType.Ai, long).isEmpty())
        val first = MessageTextBlock("first")
        rules.match(MessageTextType.Ai, first)
        repeat(150) { rules.match(MessageTextType.Ai, MessageTextBlock("block$it")) }
        assertEquals(null, rules.cached(MessageTextType.Ai, first))
        assertTrue(ThemeTextDecorators.decode("[]", emptyMap()) === ThemeTextDecorators.Empty)
    }

    @Test fun textDecoratorsAreNotAnAppearanceField() {
        assertThrows(ThemeContractException::class.java) {
            ThemeScriptContract.decodeResult(
                """{"apiVersion":1,"message":{"textDecorators":[]}}""",
                ThemeScriptManifest(apiVersion = 1, entry = "assets/main.js"),
            )
        }
    }

    private fun decode(vararg rules: String) = ThemeTextDecorators.decode(rules.joinToString(",", "[", "]"), emptyMap())

    private fun rule(
        name: String,
        type: String = "aiMessage",
        match: String = """{"source":"x","flags":"g"}""",
        style: String = """{"color":"#123456"}""",
        priority: Int = 0,
    ): String = """{"name":"$name","type":"$type","match":$match,"style":$style,"priority":$priority}"""
}
