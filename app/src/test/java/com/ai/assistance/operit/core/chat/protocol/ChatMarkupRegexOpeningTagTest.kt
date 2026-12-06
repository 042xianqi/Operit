package com.ai.assistance.operit.core.chat.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatMarkupRegexOpeningTagTest {

    @Test fun extractOpeningTagName_readsStatusTag() {
        assertEquals("status", ChatMarkupRegex.extractOpeningTagName("<status type=\"ok\">"))
    }

    @Test fun extractOpeningTagName_readsTagAfterLeadingWhitespace() {
        assertEquals("meta", ChatMarkupRegex.extractOpeningTagName(" \n<meta provider=\"x\">"))
    }

    @Test fun extractOpeningTagName_returnsNullForBrokenTag() {
        assertNull(ChatMarkupRegex.extractOpeningTagName("<"))
    }

    @Test fun extractOpeningTagName_preservesFirstMatchingTagAndCase() {
        assertEquals("tool_Result_8", ChatMarkupRegex.extractOpeningTagName("\n</tool>\n<tool_Result_8"))
    }

    @Test fun extractOpeningTagAttribute_readsOnlyOuterAttributes() {
        val xml = "<tool_result_A7 other-name=\"ignore\" description='name=\"ignore\">' NAME = 'super_admin:terminal'>"
        assertEquals("super_admin:terminal", ChatMarkupRegex.extractOpeningTagAttribute(xml, "name"))
        assertNull(ChatMarkupRegex.extractOpeningTagAttribute("<tool_result><param name=\"inner\"/></tool_result>", "name"))
    }

    @Test fun extractOpeningTagAttribute_handlesPartiallyStreamedTags() {
        assertEquals("read_file", ChatMarkupRegex.extractOpeningTagAttribute("<tool name=\"read_file\"", "name"))
        assertNull(ChatMarkupRegex.extractOpeningTagAttribute("<tool name=\"read_fi", "name"))
        assertNull(ChatMarkupRegex.extractOpeningTagAttribute("<tool name=\"\"/>", "name"))
    }

    @Test fun extractOpeningTagAttribute_ignoresThePayloadOfLargeToolResults() {
        val xml = "<tool_result status=\"ok\">" + "终端输出\n".repeat(270_000) + "<param name=\"tail\"/></tool_result>"
        repeat(24) {
            assertEquals("tool_result", ChatMarkupRegex.extractOpeningTagName(xml))
            assertNull(ChatMarkupRegex.extractOpeningTagAttribute(xml, "name"))
        }
    }
}
