package com.ai.assistance.operit.data.theme.script

import com.ai.assistance.operit.data.theme.script.authoring.*
import kotlinx.serialization.json.*

/** 主题脚本只输出外观描述；现有主题参数和原生内容不交给脚本持有。 */
object ThemeScriptContract {
    const val API_VERSION = 1
    const val MAX_JSON_DEPTH = 16
    const val MAX_BLUR_DP = 8f
    const val MAX_BACKGROUND_BLUR_DP = 30f
    const val MAX_POPUP_OFFSET_DP = 256f
    const val MAX_SOURCE_BYTES = 65536
    const val MAX_RESULT_BYTES = 131072
    const val MAX_BUNDLE_BYTES = 64 * 1024 * 1024
    const val MAX_ASSET_BYTES = 8 * 1024 * 1024
    const val MAX_ASSETS = 96
    const val MAX_SVG_BYTES = 512 * 1024
    const val MAX_BITMAP_PIXELS = 41_943_040L
    const val MAX_MANIFEST_BYTES = 65536
    val popupSurfaceIds = setOf("attachmentMenu", "modelMenu", "chatSettingsMenu")
    val actionButtonIds = setOf(
        "composer.settings", "composer.attachment", "composer.microphone", "composer.send",
        "composer.stop", "composer.fullscreen", "composer.queue", "composer.expand",
        "appBar.back", "appBar.menu", "appBar.workspace", "appBar.floating",
    )
    val surfaceIds = setOf(
        "background", "userMessage", "assistantMessage", "composer", "userAvatar", "assistantAvatar",
        "statusBar", "appBar", "navigation", "navigationItem", "button", "iconButton", "input",
        "settingsCard", "dialog", "sheet", "menu", "listItem", "status", "toolCard",
    ) + popupSurfaceIds + actionButtonIds + ThemeStyleTargets.pageIds
    val iconIds = setOf(
        "composer.settings", "composer.attachment", "composer.microphone", "composer.send",
        "composer.stop", "composer.fullscreen", "composer.queue", "composer.expand",
        "appBar.back", "appBar.menu", "appBar.workspace", "appBar.floating", "navigation.item",
    )
    val colorTokens = setOf(
        "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "inversePrimary",
        "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
        "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer",
        "background", "onBackground", "surface", "onSurface", "surfaceVariant", "onSurfaceVariant",
        "surfaceTint", "inverseSurface", "inverseOnSurface", "error", "onError", "errorContainer",
        "onErrorContainer", "outline", "outlineVariant", "scrim", "surfaceBright", "surfaceDim",
        "surfaceContainerLowest", "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest",
    )
    val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }
    private val assetName = Regex("[A-Za-z][A-Za-z0-9_-]{0,63}")

    private fun ensure(path: ThemeJsonPath, accepted: Boolean, reason: String) {
        if (!accepted) throw ThemeContractException(path, reason)
    }

    fun validate(manifest: ThemeScriptManifest) {
        ThemeSourceSchema.check(json.encodeToJsonElement(ThemeScriptManifest.serializer(), manifest), ThemeSourceSchema.manifest, manifest.assets)
        ensure(listOf("entry"), isAssetPath(manifest.entry) && manifest.entry.endsWith(".js"), "Theme script entry must be assets/*.js")
        ThemeResourceLimit.AssetCount.check(manifest.assets.size.toLong())
        ThemeResourceLimit.ManifestBytes.check(json.encodeToString(ThemeScriptManifest.serializer(), manifest).toByteArray(Charsets.UTF_8).size.toLong())
        manifest.assets.forEach { (id, path) ->
            ensure(listOf("assets", id), assetName.matches(id), "Asset ID must match [A-Za-z][A-Za-z0-9_-]{0,63}")
            ensure(listOf("assets", id), isAssetPath(path), "Expected a file inside assets/ without traversal or invalid path segments")
            ensure(listOf("assets", id), path != manifest.entry, "Script entry cannot be a drawing asset")
        }
        val info = manifest.studio
        ensure(listOf("studio", "id"), info.id.isEmpty() || Regex("[A-Za-z][A-Za-z0-9._-]{0,95}").matches(info.id), "Project ID must match [A-Za-z][A-Za-z0-9._-]{0,95}")
        ensure(listOf("studio", "folders"), info.folders.size <= 96, "At most 96 project folders are allowed")
        info.folders.forEachIndexed { index, folder ->
            ensure(listOf("studio", "folders", index.toString()), ThemeAssetPaths.isFolder(folder), "Invalid assets/ folder path")
            ensure(listOf("studio", "folders", index.toString()), folder !in info.folders.take(index), "Duplicate project folder")
        }
        val files = (manifest.assets.values + manifest.entry).toSet()
        files.forEach { file ->
            val path = manifest.assets.entries.firstOrNull { it.value == file }?.let { listOf("assets", it.key) } ?: listOf("entry")
            ensure(path, files.none { it.startsWith("$file/") } && info.folders.none { it == file || it.startsWith("$file/") }, "A resource file conflicts with a folder")
        }
        validateAppearance(manifest.appearance, listOf("appearance"))
    }

    fun isAssetPath(path: String): Boolean = ThemeAssetPaths.isFile(path)

    fun references(manifest: ThemeScriptManifest): Set<String> {
        validate(manifest)
        return manifest.assets.values.toSet() + manifest.entry
    }

    fun decodeResult(text: String, manifest: ThemeScriptManifest): ThemeScriptAppearance {
        ThemeResourceLimit.ResultBytes.check(text.toByteArray(Charsets.UTF_8).size.toLong())
        val root = ThemeJsonDocument.parse(text).requireRoot()
        ThemeSourceSchema.check(root, ThemeSourceSchema.appearance, manifest.assets)
        return json.decodeFromJsonElement<ThemeScriptAppearance>(root).also { validate(it, manifest) }
    }

    fun decodeManifest(text: String): ThemeScriptManifest {
        ThemeResourceLimit.ManifestBytes.check(text.toByteArray(Charsets.UTF_8).size.toLong())
        val root = ThemeJsonDocument.parse(text).requireRoot()
        val assets = (root as? JsonObject)?.get("assets") as? JsonObject
        val paths = assets?.mapNotNull { (id, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { id to it.content } }?.toMap().orEmpty()
        ThemeSourceSchema.check(root, ThemeSourceSchema.manifest, paths)
        return json.decodeFromJsonElement<ThemeScriptManifest>(root).also(::validate)
    }

    val interactiveSurfaceIds: Set<String> get() = actionButtonIds + setOf("button", "iconButton", "navigationItem")

    fun validate(result: ThemeScriptAppearance, manifest: ThemeScriptManifest) {
        ensure(emptyList(), manifest.apiVersion == API_VERSION, "Unsupported theme manifest API; expected $API_VERSION")
        ThemeSourceSchema.check(json.encodeToJsonElement(ThemeScriptAppearance.serializer(), result), ThemeSourceSchema.appearance, manifest.assets)
        validateAppearance(result, emptyList())
    }

    private fun validateAppearance(result: ThemeScriptAppearance, path: ThemeJsonPath) {
        validatePart(result.surfaces, path + "surfaces")
        result.modes.forEach { (mode, variant) ->
            val prefix = path + listOf("modes", mode)
            validatePart(variant.surfaces, prefix + "surfaces")
            ensure(prefix + "surfaces", result.forMode(mode).surfaces.values.sumOf { it.layers.size } <= 128, "Theme appearance permits at most 128 layers after mode replacement")
        }
    }

    private fun validatePart(surfaces: Map<String, ThemeScriptSurface>, path: ThemeJsonPath) {
        ensure(path, surfaces.values.sumOf { it.layers.size } <= 128, "Theme appearance permits at most 128 layers")
        surfaces.forEach { (id, surface) ->
            val p = path + id
            ensure(p + "placeholder", id == "input" || surface.placeholder == null, "Placeholder belongs to the chat input")
            ensure(p + "transition", surface.transition == null || id in interactiveSurfaceIds, "State transitions require an interactive surface: ${interactiveSurfaceIds.joinToString()}")
            ensure(p + "ripple", surface.ripple == null || id in interactiveSurfaceIds, "Ripple requires an interactive surface: ${interactiveSurfaceIds.joinToString()}")
            surface.fillGradient?.let { validateGradient(it, p + "fillGradient") }
            ensure(p + "fillGradient", surface.fillGradient == null || surface.fillColor == null, "fillColor and fillGradient are mutually exclusive")
            ensure(p + "backgroundBlur", surface.backgroundBlur == 0f || id == "background" || id in ThemeStyleTargets.pageIds, "Background blur requires a global or page background")
            ensure(p + "size", surface.size == null || id in setOf("userAvatar", "assistantAvatar"), "Size belongs to userAvatar or assistantAvatar")
            ensure(p + "messageWidth", id in setOf("userMessage", "assistantMessage") || surface.messageWidth == 1f, "Width fraction belongs to messages")
            ensure(p + "popupOffset", id in popupSurfaceIds || surface.popupOffset == ThemeScriptPopupOffset(), "Position offset belongs to chat popup menus: ${popupSurfaceIds.joinToString()}")
            ensure(p + "padding", (id != "background" && id !in ThemeStyleTargets.pageIds) || surface.padding == ThemeScriptInsets(), "Background cannot add content padding")
            surface.layers.forEachIndexed { index, layer ->
                val l = p + listOf("layers", index.toString())
                layer.gradient?.let { validateGradient(it, l + "gradient") }
                ensure(l + "gradient", layer.gradient == null || layer.color == null, "color and gradient are mutually exclusive")
                ensure(l + "id", layer.id == null || assetName.matches(layer.id), "Layer ID must match [A-Za-z][A-Za-z0-9_-]{0,63}")
                if (layer.type in setOf("image", "nineSlice")) {
                    ensure(l + "asset", layer.asset != null, "Image layers require an imported image asset ID")
                    ensure(l + "color", layer.color == null, "Image layers cannot declare paint colors")
                    ensure(l + "strokeColor", layer.strokeColor == null, "Image layers cannot declare paint colors")
                    ensure(l + "gradient", layer.gradient == null, "Image layers cannot declare a paint gradient")
                } else {
                    ensure(l + "asset", layer.asset == null, "Only image and nineSlice layers can declare an asset")
                    ensure(l, layer.color != null || layer.strokeColor != null || layer.gradient != null, "Paint layer requires color, strokeColor or gradient")
                }
            }
        }
    }

    internal fun validateGradient(gradient: ThemeGradient, path: ThemeJsonPath) {
        ensure(path + "stops", gradient.stops.size in 2..16, "Gradients require 2..16 color stops")
        gradient.stops.zipWithNext().forEachIndexed { index, (a, b) ->
            ensure(path + listOf("stops", (index + 1).toString(), "offset"), a.offset < b.offset, "Gradient stops must strictly increase")
        }
        ensure(path + listOf("stops", "0", "offset"), gradient.stops.first().offset == 0f, "First gradient stop must start at 0")
        ensure(path + listOf("stops", gradient.stops.lastIndex.toString(), "offset"), gradient.stops.last().offset == 1f, "Last gradient stop must end at 1")
        ensure(path + "end", gradient.type != "linear" || gradient.start != gradient.end, "Linear gradient needs distinct start and end points")
    }
}
