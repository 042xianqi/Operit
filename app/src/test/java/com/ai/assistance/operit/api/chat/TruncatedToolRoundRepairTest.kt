package com.ai.assistance.operit.api.chat

import com.ai.assistance.operit.core.chat.protocol.ToolCallMarkup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TruncatedToolRoundRepairTest {
    @Test
    fun repairsSuffixedToolTagCutBeforeNameAttributeValueCompletes() {
        val raw = "准备执行\n<tool_SMmG name=\"pack"
        val recovery = TruncatedToolRoundRepair.detectAndRepair(raw)

        assertNotNull(recovery)
        assertEquals("准备执行\n<tool_SMmG name=\"pack\"></tool_SMmG>", recovery!!.repairedContent)
    }

    @Test
    fun repairsSuffixedToolTagCutMidNamePrefix() {
        val raw = "<tool_SMmG n"
        val recovery = TruncatedToolRoundRepair.detectAndRepair(raw)

        assertNotNull(recovery)
        assertEquals("<tool_SMmG name=\"\"></tool_SMmG>", recovery!!.repairedContent)
    }

    @Test
    fun repairsSuffixedToolTagCutRightAfterTagName() {
        val raw = "<tool_SMmG"
        val recovery = TruncatedToolRoundRepair.detectAndRepair(raw)

        assertNotNull(recovery)
        assertEquals("<tool_SMmG name=\"truncated_tool_call\"></tool_SMmG>", recovery!!.repairedContent)
    }

    @Test
    fun repairsTruncatedParamBodyAndTracksInvalidatedToolName() {
        val raw =
            "<tool_eu9l name=\"package_proxy\">\n" +
                "  <param name=\"tool_name\">super_admin:shell</param>\n" +
                "  <param name=\"params\">{\"command\":\"ls"
        val recovery = TruncatedToolRoundRepair.detectAndRepair(raw)

        assertNotNull(recovery)
        assertTrue(recovery!!.repairedContent.endsWith("</param></tool_eu9l>"))
        assertEquals(listOf("package_proxy"), recovery.invalidatedToolNames)
    }

    @Test
    fun repairsPartialClosingTagWithNumericSuffix() {
        val raw = "<tool_A1 name=\"inspect_metadata\"></tool_A1"
        val recovery = TruncatedToolRoundRepair.detectAndRepair(raw)

        assertNotNull(recovery)
        assertEquals(">", recovery!!.appendedSuffix)
        assertEquals("$raw>", recovery.repairedContent)
        assertEquals(listOf("inspect_metadata"), recovery.invalidatedToolNames)
    }

    @Test
    fun ignoresSuffixedTagExamplesInMarkdownCode() {
        val tag = "<tool_Demo>"
        val unfinishedBody = "<tool_Demo name=\"inspect_metadata\">"
        for (example in listOf(tag, unfinishedBody)) {
            assertNull(TruncatedToolRoundRepair.detectAndRepair("行内说明 `$example`"))
            assertNull(TruncatedToolRoundRepair.detectAndRepair("```xml\n$example\n```"))
            assertNull(TruncatedToolRoundRepair.detectAndRepair("~~~xml\n$example"))
        }
    }

    @Test
    fun keepsCompleteCallWhenExamplesShareItsRound() {
        val call = "<tool_A1 name=\"inspect_metadata\"></tool_A1>"
        val example = "```xml\n<tool_Demo name=\"inspect_metadata\">\n```"
        val content = "$example\n$call\n说明 `<tool_Demo>`"

        assertNull(TruncatedToolRoundRepair.detectAndRepair(content))
        assertEquals(call, ToolCallMarkup.findCalls(content).single().value)
    }

    @Test
    fun ignoresCompletedOpeningTagWithoutToolNameInProse() {
        assertNull(TruncatedToolRoundRepair.detectAndRepair("示例标签 <tool_Demo> 用于说明格式"))
    }

    @Test
    fun ignoresPlainUnsuffixedToolTagInProseAndAlreadyClosedCalls() {
        assertNull(TruncatedToolRoundRepair.detectAndRepair("示例里提到的 <tool> 标签不是工具调用"))
        assertNull(
            TruncatedToolRoundRepair.detectAndRepair(
                "<tool_aB12 name=\"read_file\"><param name=\"path\">a.txt</param></tool_aB12>"
            )
        )
    }
}
