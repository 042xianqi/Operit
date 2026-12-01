package com.ai.assistance.operit.core.chat.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingJsonXmlConverterEscapeTest {

    @Test fun apostropheInString_isEscapedForXml() {
        val converter = StreamingJsonXmlConverter()
        assertEquals("\n  <param name=\"text\">&apos;</param>", render(converter.feed("{\"text\":\"'\"}")))
    }

    @Test fun quoteInString_isEscapedForXml() {
        val converter = StreamingJsonXmlConverter()
        assertEquals("\n  <param name=\"text\">&quot;</param>", render(converter.feed("{\"text\":\"\\\"\"}")))
    }

    @Test fun unknownEscapeInString_preservesBackslash() {
        val converter = StreamingJsonXmlConverter()
        assertEquals(
            "\n  <param name=\"command\">echo &apos;\\x27hi\\x27&apos;</param>",
            render(converter.feed("{\"command\":\"echo '\\x27hi\\x27'\"}"))
        )
    }

    @Test fun invalidUnicodeEscapeInString_preservesLiteralSequence() {
        val converter = StreamingJsonXmlConverter()
        assertEquals(
            "\n  <param name=\"text\">\\uZZZZ</param>",
            render(converter.feed("{\"text\":\"\\uZZZZ\"}"))
        )
    }

    private fun render(events: List<StreamingJsonXmlConverter.Event>): String {
        return events.joinToString("") { when (it) {
            is StreamingJsonXmlConverter.Event.Tag -> it.text
            is StreamingJsonXmlConverter.Event.Content -> it.text
        } }
    }
}
