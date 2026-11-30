package com.ai.assistance.operit.core.tools.packTool.runtime

import com.ai.assistance.operit.core.tools.LocalizedText
import com.ai.assistance.operit.core.tools.PackageTool
import com.ai.assistance.operit.core.tools.ToolPackage
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PackageToolPromptVisibilityTest {
    private fun tool(name: String, hidden: Boolean = false) = PackageTool(
        name = name,
        description = LocalizedText.of("测试工具"),
        parameters = emptyList(),
        script = "",
        hiddenFromPrompt = hidden,
    )

    @Test
    fun oldMetadataWithoutVisibilityFlagRemainsVisible() {
        val encoded = """{"name":"old","description":"旧工具","parameters":[],"script":""}"""
        val restored = Json.decodeFromString(PackageTool.serializer(), encoded)
        assertFalse(restored.hiddenFromPrompt)
    }

    @Test
    fun hiddenMetadataSurvivesSerializationWithoutRemovingExecutableTools() {
        val original = ToolPackage(
            name = "code_runner",
            description = LocalizedText.of("代码运行器"),
            tools = listOf(tool("run"), tool("run_python", hidden = true), tool("install_python_packages")),
        )
        val encoded = Json.encodeToString(ToolPackage.serializer(), original)
        assertTrue(encoded.contains("\"hidden_from_prompt\":true"))
        val restored = Json.decodeFromString(ToolPackage.serializer(), encoded)
        assertEquals(listOf("run", "install_python_packages"), restored.promptTools.map { it.name })
        assertEquals(listOf("run", "run_python", "install_python_packages"), restored.tools.map { it.name })
        assertEquals(original.tools, restored.tools)
    }

    @Test
    fun effectiveStateCopyKeepsCompatibilityVisibility() {
        val original = ToolPackage("installed", LocalizedText.of("包"), listOf(tool("run")))
        val selected = original.copy(tools = listOf(tool("run"), tool("legacy", hidden = true)))
        assertEquals(listOf("run"), selected.promptTools.map { it.name })
        assertEquals(listOf("run", "legacy"), selected.tools.map { it.name })
        assertEquals(listOf("run"), original.tools.map { it.name })
    }
}
