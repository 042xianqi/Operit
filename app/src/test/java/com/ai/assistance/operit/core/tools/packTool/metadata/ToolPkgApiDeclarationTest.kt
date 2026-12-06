package com.ai.assistance.operit.core.tools.packTool.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ToolPkgApiCompatibilityTest {
    @Test
    fun `blank declared API version is legacy version`() {
        assertEquals(
            ToolPkgApiVersion.parse("1.0.0"),
            ToolPkgApiCompatibility.parseDeclaredApiVersion(" ")
        )
    }

    @Test
    fun `unsupported declared API version reports host support`() {
        expectIllegalArgument("Supported ToolPkg API versions: 1.0.0") {
            ToolPkgApiCompatibility.requireSupported(
                apiVersion = "1.0.1",
                operitVersion = "1.12.1+3"
            )
        }
    }

    @Test
    fun `floating window API version is supported from its introducing build`() {
        assertEquals(
            ToolPkgApiVersion.parse("1.1.0"),
            ToolPkgApiCompatibility.requireSupported(
                apiVersion = "1.1.0",
                operitVersion = "1.12.2"
            )
        )
    }

    @Test
    fun `floating window API version is rejected before its introducing build`() {
        expectIllegalArgument("Supported ToolPkg API versions: 1.0.0, 1.0.1") {
            ToolPkgApiCompatibility.requireSupported(
                apiVersion = "1.1.0",
                operitVersion = "1.12.1+4"
            )
        }
    }

    @Test
    fun `Kong build accepts floating window and legacy API versions`() {
        assertEquals("1.0.0, 1.0.1, 1.1.0", ToolPkgApiCompatibility.supportedApiVersionText("2.0.0+3"))
        assertEquals(
            "1.1.0",
            ToolPkgApiCompatibility.requireSupported("1.1.0", "2.0.0+3").toString()
        )
        expectIllegalArgument("ToolPkg API version '2.0.0' is not supported") {
            ToolPkgApiCompatibility.requireSupported("2.0.0", "2.0.0+3")
        }
    }

    private fun expectIllegalArgument(
        messageFragment: String,
        block: () -> Unit
    ) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message.orEmpty().contains(messageFragment))
        }
    }
}
