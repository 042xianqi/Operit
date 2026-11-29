package com.ai.assistance.operit.api.chat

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
    fun ignoresPlainUnsuffixedToolTagInProseAndAlreadyClosedCalls() {
        assertNull(TruncatedToolRoundRepair.detectAndRepair("示例里提到的 <tool> 标签不是工具调用"))
        assertNull(
            TruncatedToolRoundRepair.detectAndRepair(
                "<tool_aB12 name=\"read_file\"><param name=\"path\">a.txt</param></tool_aB12>"
            )
        )
    }
}
