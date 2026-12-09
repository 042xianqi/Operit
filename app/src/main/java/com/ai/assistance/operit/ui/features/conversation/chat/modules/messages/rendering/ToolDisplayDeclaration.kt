package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.ui.graphics.vector.ImageVector
import com.ai.assistance.operit.ui.common.icons.MaterialIconNameResolver
import java.util.Locale
import org.json.JSONObject

/**
 * 工具自定义显示声明的解析结果，对齐 Operit2 `ToolDisplayDeclaration`
 * （`ToolDisplayComponents.dart:137-170`）。
 *
 * 数据来源：`<tool display="{...}">` / `<tool_result result_data="{...}">` 属性。
 * 属性值是 JSON 字符串，可能经过 XML 转义，因此需要二次解码。
 */
internal data class ToolDisplayDeclaration(
    /** 语言标签 -> 标签文案，例如 {"default": "读取文件", "en": "Read file"}。 */
    val labels: Map<String, String>,
    /** 语义图标名，交给 [MaterialIconNameResolver] 解析，默认 "tool"。 */
    val icon: String = "tool",
    /** 哪个参数用来展示"目标"（如 path/url）。 */
    val targetParameter: String? = null,
    /** 结果渲染器类型：text / directory / fileDiff。 */
    val resultRenderer: ToolResultRenderer = ToolResultRenderer.text,
) {
    /** 按当前 Locale 取标签，回退顺序对齐 Operit2 `labelFor`。 */
    fun labelFor(locale: Locale, fallback: String): String {
        val tag = locale.toLanguageTag()
        return labels[tag]
            ?: labels[locale.language]
            ?: labels["default"]
            ?: labels["en"]
            ?: labels.values.firstOrNull()
            ?: fallback
    }

    /** 已解析的图标；解析不到时返回 null，由调用方给兜底图标。 */
    fun iconOrNull(): ImageVector? = MaterialIconNameResolver.resolveOrNull(icon)

    companion object {
        /**
         * 解析 `display` 属性；不合法返回 null（对齐 Operit2 `toolDisplayFromAttributes`）。
         *
         * Operit2 要求 `label` 必须是对象，且所有 key/value 都是字符串，否则视为无效。
         */
        fun fromAttributes(attributes: Map<String, String>?): ToolDisplayDeclaration? =
            fromRaw(attributes?.get("display"))

        fun fromRaw(value: String?): ToolDisplayDeclaration? {
            val json = decodeMetadata(value) ?: return null
            val labelObj = json.opt("label")
            if (labelObj !is JSONObject) return null

            val labels = LinkedHashMap<String, String>()
            val keys = labelObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = labelObj.opt(key)
                if (raw !is String) return null
                labels[key] = raw
            }

            val icon = json.opt("icon")
            if (icon != null && icon !is String) return null
            val targetParameter = json.opt("targetParameter")
            if (targetParameter != null && targetParameter !is String) return null
            val rendererRaw = json.opt("resultRenderer")
            if (rendererRaw != null && rendererRaw !is String) return null

            return ToolDisplayDeclaration(
                labels = labels,
                icon = (icon as? String)?.takeIf { it.isNotBlank() } ?: "tool",
                targetParameter = (targetParameter as? String)?.takeIf { it.isNotBlank() },
                resultRenderer =
                    when (rendererRaw as? String) {
                        "directory" -> ToolResultRenderer.DIRECTORY
                        "fileDiff" -> ToolResultRenderer.FILE_DIFF
                        else -> ToolResultRenderer.TEXT
                    },
            )
        }

        /**
         * 仅接受"显式元数据"：先按原文解析，失败再按 XML 反转义后解析
         * （对齐 Operit2 `decodeToolMetadata`，ToolDisplayComponents.dart:173-184）。
         */
        private fun decodeMetadata(value: String?): JSONObject? {
            if (value.isNullOrEmpty()) return null
            for (candidate in listOf(value, unescapeXmlForDisplay(value))) {
                runCatching { JSONObject(candidate) }.getOrNull()?.let { return it }
            }
            return null
        }

        /** XML 实体反转义，供属性值二次解码使用。 */
        private fun unescapeXmlForDisplay(input: String): String {
            if (input.indexOf('&') < 0) return input
            return input
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
        }
    }
}

/** 结果渲染器类型，对齐 Operit2 `ToolResultRenderer`。 */
internal enum class ToolResultRenderer {
    TEXT,
    DIRECTORY,
    FILE_DIFF,
}

/**
 * `<tool_result result_data="{...}">` 的解析。
 *
 * `result_data` 是工具结果的结构化元数据，Operit2 用它来决定目录树 / diff 等专用渲染
 * （`CustomXmlRenderer.dart:146-155`）。Kong 此前完全没有实现。
 */
internal object ToolResultData {
    fun fromAttributes(attributes: Map<String, String>?): JSONObject? =
        fromRaw(attributes?.get("result_data"))

    fun fromRaw(value: String?): JSONObject? {
        if (value.isNullOrEmpty()) return null
        for (candidate in listOf(value, unescape(value))) {
            runCatching { JSONObject(candidate) }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun unescape(input: String): String {
        if (input.indexOf('&') < 0) return input
        return input
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
    }
}
