package com.ai.assistance.operit.core.chat.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class XmlEscaperTest {

    @Test
    fun unescape_isSinglePassAndDoesNotDoubleDecodeLiteralEntities() {
        val raw =
            "{&quot;command&quot;:&quot;sed &apos;s/&amp;quot;/\\\\&quot;/g&apos; file.xml&quot;}"

        val unescaped = XmlEscaper.unescape(raw, stripCdata = true)

        assertEquals(
            """{"command":"sed 's/&quot;/\\"/g' file.xml"}""",
            unescaped
        )
    }

    @Test
    fun escapeAndUnescape_roundTripAllEntities() {
        val original = """<tag attr="v&1" single='&lt;&gt;&quot;&apos;&amp;'>body</tag>"""
        val escaped = XmlEscaper.escape(original)
        assertEquals(original, XmlEscaper.unescape(escaped))
    }

    @Test
    fun unescape_stripsCdataOnlyWhenRequested() {
        val wrapped = "<![CDATA[a &amp; b]]>"
        assertEquals("<![CDATA[a & b]]>", XmlEscaper.unescape(wrapped, stripCdata = false))
        assertEquals("a & b", XmlEscaper.unescape(wrapped, stripCdata = true))
    }
}
