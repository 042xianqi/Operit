@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.ai.assistance.operit.data.theme.script.authoring

import com.ai.assistance.operit.data.theme.script.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.json.*

/** 字段来自序列化模型；范围、候选与真实校验共同使用，避免编辑器另造一份协议。 */
object ThemeSourceSchema {
    data class Rule(
        val minimum: Double? = null,
        val maximum: Double? = null,
        val exclusiveMinimum: Boolean = false,
        val unit: String = "",
        val choices: List<String> = emptyList(),
        val color: Boolean = false,
        val maxLength: Int? = null,
    ) {
        fun description(): String = when {
            choices.isNotEmpty() -> choices.joinToString(" | ")
            color -> "#RRGGBB | #AARRGGBB"
            minimum != null && maximum == null -> "${if (exclusiveMinimum) ">" else "≥"} ${minimum.format()} $unit".trim()
            minimum != null -> "${if (exclusiveMinimum) "> " else ""}${minimum.format()}..${maximum?.format()} $unit".trim()
            maxLength != null -> "≤ $maxLength characters"
            else -> ""
        }
        private fun Double.format() = if (this == toLong().toDouble()) toLong().toString() else toString()
    }

    val appearance: SerialDescriptor get() = ThemeScriptAppearance.serializer().descriptor
    val manifest: SerialDescriptor get() = ThemeScriptManifest.serializer().descriptor
    fun root(file: String): SerialDescriptor = if (file == "manifest.json") manifest else appearance
    private fun SerialDescriptor.model(): String = serialName.removeSuffix("?").substringAfterLast('.')
    private fun range(min: Number, max: Number, unit: String = "", exclusive: Boolean = false) = Rule(min.toDouble(), max.toDouble(), exclusive, unit)
    private fun choices(vararg values: String) = Rule(choices = values.toList())
    val states = listOf("pressed", "focused", "selected", "disabled", "error")
    val fontFamilies = listOf("default", "sans-serif", "serif", "monospace", "cursive")

    fun rule(owner: SerialDescriptor, name: String, path: ThemeJsonPath = emptyList()): Rule {
        if (owner.model() == "ThemeScriptInsets" && path.dropLast(1).lastOrNull() == "slices") return range(0, 2048, "source pixels")
        val model = owner.model()
        if (name == "apiVersion") return range(ThemeScriptContract.API_VERSION, ThemeScriptContract.API_VERSION)
        if (name in setOf("color", "fillColor", "contentColor", "strokeColor", "tintColor", "backgroundColor")) return Rule(color = true)
        if (name == "opacity") return range(0, 1)
        if (name == "strokeWidth") return range(0, 16, "dp")
        return when (model) {
            "ThemeScriptViewport" -> when (name) {
                "widthSizeClass" -> Rule(choices = ThemeScriptViewport.widthSizeClasses)
                "widthDp", "heightDp" -> Rule(minimum = 0.0, unit = "dp")
                "density", "fontScale" -> Rule(minimum = 0.0, exclusiveMinimum = true)
                else -> Rule()
            }
            "ThemeScriptSurface" -> when (name) {
                "backgroundBlur" -> range(0, ThemeScriptContract.MAX_BACKGROUND_BLUR_DP, "dp; Android 12+")
                "elevation" -> range(0, 24, "dp")
                "minHeight" -> range(0, 256, "dp")
                "size" -> range(16, 96, "dp; avatars")
                "messageWidth" -> range(0.3, 1, "fraction; messages")
                else -> Rule()
            }
            "ThemeScriptLayer" -> when (name) {
                "type" -> choices("rect", "ellipse", "line", "image", "nineSlice")
                "placement" -> choices("background", "foreground")
                "state" -> Rule(choices = listOf("always") + states)
                "fit" -> choices("fill", "fit", "crop", "tile")
                "sampling" -> choices("smooth", "nearest")
                "alignment" -> choices("center", "top", "bottom", "start", "end")
                "blur" -> range(0, ThemeScriptContract.MAX_BLUR_DP, "dp; Android 12+")
                "radius" -> range(0, 128, "dp")
                else -> Rule()
            }
            "ThemeScriptInsets" -> range(0, 48, "dp")
            "ThemeScriptPopupOffset" -> range(0, ThemeScriptContract.MAX_POPUP_OFFSET_DP, "dp; chat popups")
            "ThemeScriptBounds" -> if (name in setOf("x", "y")) range(-1, 1) else range(0, 1, exclusive = true)
            "ThemeAppearanceShape" -> if (name == "type") choices("rounded", "cut", "circle") else range(0, 128, "dp")
            "ThemeAppearanceIcon" -> if (name == "size") range(8, 64, "dp") else Rule()
            "ThemeAppearanceText", "ThemeTextDecoratorStyle" -> when (name) {
                "scale" -> range(0.5, 2)
                "lineHeight" -> range(0.8, 2)
                "letterSpacing" -> range(-2, 8, "sp")
                "weight" -> range(1, 1000)
                "family" -> Rule(choices = fontFamilies)
                "fontStyle" -> choices("normal", "italic")
                else -> Rule()
            }
            "ThemeTextStroke" -> if (name == "width") range(0, 8, "dp") else Rule()
            "ThemeStateTransition" -> range(0, 1000, "ms; interactive surfaces")
            "ThemeGradient" -> when (name) {
                "type" -> choices("linear", "radial")
                "radius" -> range(0.01, 2)
                else -> Rule()
            }
            "ThemeGradientStop", "ThemeGradientPoint" -> range(0, 1)
            "ThemeStudioMetadata" -> when (name) {
                "name", "author" -> Rule(maxLength = 128)
                "version" -> Rule(maxLength = 32)
                "description" -> Rule(maxLength = 2048)
                "license" -> Rule(maxLength = 8192)
                else -> Rule()
            }
            else -> Rule()
        }
    }

    fun descriptorAt(root: SerialDescriptor, path: ThemeJsonPath): SerialDescriptor? {
        var current = root
        for (part in path) current = when (current.kind) {
            StructureKind.MAP -> current.getElementDescriptor(1)
            StructureKind.LIST -> current.getElementDescriptor(0)
            StructureKind.CLASS -> {
                val index = current.getElementIndex(part)
                if (index < 0) return null
                current.getElementDescriptor(index)
            }
            else -> return null
        }
        return current
    }

    fun allowedKeys(path: ThemeJsonPath): List<String>? = when (path.lastOrNull()) {
        "surfaces" -> ThemeScriptContract.surfaceIds.toList()
        "icons" -> ThemeScriptContract.iconIds.toList()
        "textStyles" -> ThemeStyleTargets.textIds.toList()
        "modes" -> listOf("light", "dark")
        "states" -> states
        "light", "dark" -> if (path.dropLast(1).lastOrNull() == "palette") ThemeScriptContract.colorTokens.toList() else null
        else -> null
    }

    fun options(root: SerialDescriptor, path: ThemeJsonPath, assets: Map<String, String>): List<String> {
        val parent = descriptorAt(root, path.dropLast(1)) ?: return emptyList()
        val name = path.lastOrNull() ?: return emptyList()
        return when {
            name == "asset" -> assets.filterValues(ThemeAssetFormats::isImage).keys.toList()
            name == "family" -> fontFamilies + assets.filterValues(ThemeAssetFormats::isFont).keys.map { "asset:$it" }
            else -> rule(parent, name).choices
        }
    }

    fun seed(descriptor: SerialDescriptor, path: ThemeJsonPath, rule: Rule = Rule()): String = when {
        path.lastOrNull() == "apiVersion" -> ThemeScriptContract.API_VERSION.toString()
        descriptor.isNullable -> "null"
        descriptor.kind == StructureKind.CLASS || descriptor.kind == StructureKind.MAP -> "{}"
        descriptor.kind == StructureKind.LIST -> "[]"
        descriptor.kind == PrimitiveKind.BOOLEAN -> "true"
        descriptor.kind == PrimitiveKind.STRING -> JsonPrimitive(when (path.lastOrNull()) {
            "type" -> "rect"
            "entry" -> "assets/main.js"
            else -> ""
        }).toString()
        rule.minimum != null -> (if (rule.exclusiveMinimum) requireNotNull(rule.maximum) else rule.minimum).let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
        else -> "0"
    }

    fun check(value: JsonElement, descriptor: SerialDescriptor, assets: Map<String, String>, path: ThemeJsonPath = emptyList()) {
        fun ensure(ok: Boolean, reason: String, location: ThemeJsonPath = path) { if (!ok) throw ThemeContractException(location, reason) }
        if (value == JsonNull) { ensure(descriptor.isNullable, "Expected ${descriptor.kind}; null is not allowed"); return }
        when (descriptor.kind) {
            StructureKind.CLASS -> {
                ensure(value is JsonObject, "Expected an object")
                val obj = value.jsonObject
                obj.forEach { (name, child) ->
                    val index = descriptor.getElementIndex(name)
                    ensure(index >= 0, "Unknown field '$name'. Allowed: ${(0 until descriptor.elementsCount).joinToString { descriptor.getElementName(it) }}", path + name)
                    check(child, descriptor.getElementDescriptor(index), assets, path + name)
                    if (child != JsonNull) checkRule(child, rule(descriptor, name, path + name), descriptor, name, assets, path + name)
                }
                for (index in 0 until descriptor.elementsCount) {
                    val name = descriptor.getElementName(index)
                    ensure(descriptor.isElementOptional(index) || name in obj, "Missing required field '$name'", path + name)
                }
            }
            StructureKind.MAP -> {
                ensure(value is JsonObject, "Expected an object")
                val allowed = allowedKeys(path)
                value.jsonObject.forEach { (key, child) ->
                    ensure(allowed == null || key in allowed, "Unknown target '$key'. Allowed: ${allowed?.joinToString()}", path + key)
                    check(child, descriptor.getElementDescriptor(1), assets, path + key)
                    if (path.dropLast(1).lastOrNull() == "palette") ensure(child.jsonPrimitive.content.matches(Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")), "Expected #RRGGBB or #AARRGGBB", path + key)
                }
            }
            StructureKind.LIST -> {
                ensure(value is JsonArray, "Expected an array")
                value.jsonArray.forEachIndexed { index, child -> check(child, descriptor.getElementDescriptor(0), assets, path + index.toString()) }
            }
            PrimitiveKind.STRING -> ensure(value is JsonPrimitive && value.isString, "Expected a string")
            PrimitiveKind.BOOLEAN -> ensure(value is JsonPrimitive && !value.isString && value.booleanOrNull != null, "Expected true or false")
            PrimitiveKind.INT -> ensure(value is JsonPrimitive && !value.isString && value.intOrNull != null, "Expected a 32-bit integer")
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> ensure(value is JsonPrimitive && !value.isString && value.doubleOrNull?.isFinite() == true && value.floatOrNull?.isFinite() == true, "Expected a finite number")
            else -> error("Unsupported theme descriptor: ${descriptor.serialName}")
        }
    }

    private fun checkRule(value: JsonElement, rule: Rule, owner: SerialDescriptor, name: String, assets: Map<String, String>, path: ThemeJsonPath) {
        fun ensure(ok: Boolean, reason: String) { if (!ok) throw ThemeContractException(path, reason) }
        val primitive = value as? JsonPrimitive
        if (rule.minimum != null) {
            val number = primitive?.doubleOrNull
            ensure(number != null && number.isFinite() && (if (rule.exclusiveMinimum) number > rule.minimum else number >= rule.minimum) && (rule.maximum == null || number <= rule.maximum), "Allowed range: ${rule.description()}")
        }
        if (rule.color) ensure(primitive?.content?.matches(Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")) == true, "Expected ${rule.description()}")
        if (rule.maxLength != null) ensure(primitive != null && primitive.content.length <= rule.maxLength, rule.description())
        if (rule.choices.isNotEmpty()) {
            val accepted = if (name == "family") options(appearance, listOf("typography", "family"), assets) else rule.choices
            ensure(primitive?.content in accepted, "Allowed values: ${accepted.joinToString()}")
        }
        if (name == "asset" && owner.model() in setOf("ThemeScriptLayer", "ThemeAppearanceIcon")) {
            ensure(primitive?.content in assets.filterValues(ThemeAssetFormats::isImage).keys, "Expected an imported image asset ID. Available: ${assets.filterValues(ThemeAssetFormats::isImage).keys.joinToString()}")
        }
    }
}
