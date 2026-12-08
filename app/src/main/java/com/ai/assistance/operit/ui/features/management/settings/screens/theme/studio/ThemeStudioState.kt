package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.data.theme.script.followChatBackgrounds
import com.ai.assistance.operit.data.theme.script.actionButtonSurface
import com.ai.assistance.operit.data.theme.script.clearActionButtonSurface

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.ThemeAssetFormats
import com.ai.assistance.operit.data.theme.script.ThemeResourceLimit
import com.ai.assistance.operit.data.theme.script.ThemeResourceLimitException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ai.assistance.operit.data.preferences.ThemePreferenceSnapshot
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundleStore
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.ThemeEditorSession
import com.ai.assistance.operit.ui.theme.resolveThemeColorScheme
import com.ai.assistance.operit.ui.theme.script.*
import com.ai.assistance.operit.data.themesharing.ThemeTransferRepository
import com.ai.assistance.operit.data.themesharing.ThemeTransferSource
import com.ai.assistance.operit.data.preferences.DisplayPreferencesManager
import com.ai.assistance.operit.util.logging.AppLogger
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceIcon
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceMode
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceState
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceText
import com.ai.assistance.operit.data.theme.script.ThemeAssetPaths
import com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance
import com.ai.assistance.operit.data.theme.script.authoring.*
import com.ai.assistance.operit.data.theme.script.ThemeScriptContract
import com.ai.assistance.operit.data.theme.script.ThemeScriptDefaults
import com.ai.assistance.operit.data.theme.script.ThemeScriptLayer
import com.ai.assistance.operit.data.theme.script.ThemeScriptManifest
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.data.theme.script.ThemeScriptSurface
import com.ai.assistance.operit.data.theme.script.ThemeStudioMetadata
import com.ai.assistance.operit.data.theme.script.forMode
import com.ai.assistance.operit.data.theme.script.forState

internal sealed interface ThemeStudioDraftSaveResult {
    object Saved : ThemeStudioDraftSaveResult
    object SavedWithSourceIssue : ThemeStudioDraftSaveResult
    data class WriteFailed(val reason: String) : ThemeStudioDraftSaveResult
}

/** 工作室只编辑不可变资源束；应用时才把新引用交给当前角色草稿。 */
internal class ThemeStudioState(
    private val context: Context,
    val session: ThemeEditorSession,
    projectKey: String,
    val targetName: String,
    private val onSourceBlocked: (String) -> Unit = {},
) {
    var project by mutableStateOf<ThemeScriptBundle?>(null)
        private set
    var images by mutableStateOf<Map<String, ThemeScriptImage>>(emptyMap())
        private set
    var busy by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var blockedSourceFile by mutableStateOf<String?>(null)
        private set
    var workspace by mutableStateOf(StudioWorkspace.Design)
    var scene by mutableStateOf(StudioScene.Chat)
    var previewInputStyle by mutableStateOf(session.currentValues.requiredString("input_style"))
    var mode by mutableStateOf("light")
    var target by mutableStateOf(ThemeStudioTargets.first { it.id == "assistantMessage" })
    var property by mutableStateOf(StudioProperty.Appearance)
    var textTarget by mutableStateOf("global")
    var previewState by mutableStateOf("always")
    val pagePreview = StudioPagePreviewState()
    var previewCollapsed by mutableStateOf(false)
    var currentFolder by mutableStateOf("assets")
    var resourceFilter by mutableStateOf("all")
    var resourceQuery by mutableStateOf("")
    var resourceList by mutableStateOf(false)
    var sourceFile by mutableStateOf("theme.json")
        private set
    var sourceText by mutableStateOf("")
        private set
    var sourceDirty by mutableStateOf(false)
        private set
    var sourceDiagnostic by mutableStateOf<ThemeSourceDiagnostic?>(null)
        private set
    var sourceChecked by mutableStateOf(false)
        private set
    private var reportedSourceDiagnostic = false
    private var sourceCheck by mutableStateOf(CompletableDeferred<ThemeSourceDiagnostic?>())
    val currentSourceCheck: Deferred<ThemeSourceDiagnostic?> get() = sourceCheck
    private var baseline: ThemeScriptBundle? = null
    private val sourceBuffers = mutableStateMapOf<String, ThemeStudioSourceBuffer>()
    private var savedSources by mutableStateOf<Map<String, ThemeStudioSourceBuffer>>(emptyMap())
    private var gesture = false
    private var gestureSaved = false
    private data class Revision(val bundle: ThemeScriptBundle, val images: Map<String, ThemeScriptImage>)
    private val undoStack = mutableStateListOf<Revision>()
    private val redoStack = mutableStateListOf<Revision>()
    private val json = Json(ThemeScriptContract.json) { prettyPrint = true }
    private val fontDirectory = File(context.cacheDir, "theme-fonts")
    private val draftWrites = Mutex()
    private val draftDirectory = File(context.filesDir, "theme-studio")
    private val draftId = MessageDigest.getInstance("SHA-256").digest(projectKey.toByteArray()).joinToString("") { "%02x".format(it) }
    private val draftFile get() = File(draftDirectory, "draft_$draftId.zip")
    private val locationStore = ThemeStudioLocationStore(context, draftId)
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()
    val hasChanges get() = project != baseline || snapshotSources() != savedSources
    val bundle get() = requireNotNull(project) { "Theme studio has not loaded" }
    private val sourceFiles get() = setOf("theme.json", "manifest.json", bundle.manifest.entry)
    private val otherPendingSource get() = sourceFiles.firstOrNull { it != sourceFile && sourceBuffers[it]?.pending == true }
    val appearance get() = bundle.manifest.appearance.forMode(mode)
    val imageAssets get() = bundle.manifest.assets.filterValues { !ThemeAssetFormats.isFont(it) }
    val fontAssets get() = bundle.manifest.assets.filterValues { ThemeAssetFormats.isFont(it) }
    val folders: List<String> get() {
        val result = mutableSetOf("assets")
        fun addParents(path: String) {
            var folder = path
            while (folder != "assets" && folder.startsWith("assets/")) { result.add(folder); folder = folder.substringBeforeLast('/') }
        }
        bundle.manifest.studio.folders.forEach(::addParents)
        (bundle.manifest.assets.values + bundle.manifest.entry).forEach { addParents(it.substringBeforeLast('/')) }
        return result.sorted()
    }

    suspend fun load() {
        task {
            val initialLocation = location()
            val savedLocation = withContext(Dispatchers.IO) { locationStore.read(initialLocation) }
            val loaded = withContext(Dispatchers.IO) {
                when {
                    draftFile.isFile -> ThemeStudioDraftStore.read(draftFile)
                    session.currentValues.string(ThemePreferenceValues.SCRIPT_URI_KEY) != null -> {
                        val ref = requireNotNull(session.currentValues.string(ThemePreferenceValues.SCRIPT_URI_KEY))
                        ThemeStudioDraft(ThemeScriptBundleStore.read(ThemeScriptBundleStore.fileForReference(context.filesDir, ref)))
                    }
                    else -> ThemeStudioDraft(ThemeScriptBundle(
                        ThemeScriptManifest(1, "assets/main.js", studio = ThemeStudioMetadata(name = targetName, id = "theme_" + UUID.randomUUID().toString().replace("-", ""), folders = listOf("assets/images", "assets/icons", "assets/fonts"))),
                        ThemeScriptDefaults.SOURCE, emptyMap(),
                    ))
                }
            }
            val prepared = withContext(Dispatchers.IO) { ThemeScriptAssets.prepare(loaded.bundle, fontDirectory).also { ThemeScriptAssets.validateAppearance(loaded.bundle.manifest.appearance, it) } }
            restoreLocation(savedLocation)
            project = loaded.bundle
            images = prepared
            baseline = loaded.bundle
            sourceBuffers.clear()
            sourceBuffers.putAll(loaded.sources)
            sourceFile = loaded.sourceFile
            refreshSource()
            savedSources = snapshotSources()
        }
    }

    fun location() = StudioLocation(mode, target.id, workspace, scene, property, previewState, previewInputStyle, previewCollapsed, textTarget)

    fun rememberLocation(location: StudioLocation = location()) = locationStore.write(location)

    private fun restoreLocation(location: StudioLocation) {
        val selected = ThemeStudioTargets.first { it.id == location.targetId }
        require(location.mode in setOf("light", "dark")) { "Invalid studio preview mode" }
        require(location.property in selected.properties) { "Invalid studio property" }
        require(location.previewState == "always" || location.previewState in selected.states) { "Invalid studio preview state" }
        require(location.inputStyle in setOf("classic", "agent")) { "Invalid studio input style" }
        require(location.textTarget == "global" || location.textTarget in com.ai.assistance.operit.data.theme.script.ThemeStyleTargets.textIds) { "Invalid text style target" }
        textTarget = location.textTarget
        mode = location.mode
        target = selected
        workspace = location.workspace
        scene = selected.scene
        property = location.property
        previewState = location.previewState
        previewInputStyle = location.inputStyle
        previewCollapsed = location.previewCollapsed
    }

    fun select(next: StudioTarget) {
        if (target == next) return
        target = next
        scene = next.scene
        previewState = "always"
        if (property !in next.properties) property = StudioProperty.Appearance
    }
    fun selectScene(next: StudioScene) {
        scene = next
        if (target.scene != next) select(ThemeStudioTargets.first { it.id == when (next) { StudioScene.Chat -> "assistantMessage"; StudioScene.Components -> "settingsCard"; StudioScene.Navigation -> "navigation"; StudioScene.Pages -> "page.packages" } })
    }
    fun report(failure: Exception) {
        AppLogger.e("ThemeStudio", "主题工作室操作失败", failure)
        blockedSourceFile = null
        error = themeResourceErrorMessage(failure).take(4096)
        if (failure is ThemeScriptFailure) { finishSourceCheck(failure.diagnostic); reportedSourceDiagnostic = true }
        else if (workspace == StudioWorkspace.Source && (failure is ThemeContractException || failure is ThemeJsonSyntaxException)) {
            finishSourceCheck(ThemeJsonDocument.parse(sourceText).diagnostic(sourceFile, failure))
        }
    }
    fun clearError() {
        error = null
        blockedSourceFile = null
    }

    private fun warnSourceBlocked(file: String) {
        val message = context.getString(R.string.studio_source_fix_to_continue, file)
        error = message
        blockedSourceFile = file
        onSourceBlocked(message)
    }

    fun checkSourceReady(): Boolean {
        val pending = if (sourceDirty) sourceFile else otherPendingSource
        if (pending == null) return true
        warnSourceBlocked(pending)
        return false
    }

    fun prepareProjectAction(): Boolean {
        if (sourceDirty && !synchronizeSource()) return false
        return checkSourceReady()
    }

    fun showSourceDiagnostic() {
        blockedSourceFile?.let { file ->
            if (selectFile(file)) {
                workspace = StudioWorkspace.Source
                clearError()
            }
            return
        }
        val diagnostic = sourceDiagnostic ?: return
        val file = when (diagnostic.file) {
            "${bundle.manifest.entry} → render(context)",
            "${bundle.manifest.entry} → message.textDecorators(context)" -> bundle.manifest.entry
            "theme.json", "manifest.json", bundle.manifest.entry -> diagnostic.file
            else -> return
        }
        if (file != sourceFile && !selectFile(file)) return
        workspace = StudioWorkspace.Source
        finishSourceCheck(diagnostic)
        reportedSourceDiagnostic = true
    }
    private suspend fun task(action: suspend () -> Unit): Boolean {
        busy = true
        clearError()
        return try {
            action()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            report(failure)
            if (failure is ThemeScriptFailure) {
                onSourceBlocked(context.getString(R.string.studio_source_fix_to_continue, failure.diagnostic.file.substringBefore(" → ")))
            }
            false
        } finally {
            busy = false
        }
    }
    private fun rememberEdit() {
        undoStack.add(Revision(bundle, images))
        if (undoStack.size > 24) undoStack.removeAt(0)
        redoStack.clear()
    }
    fun edit(history: Boolean = true, allowSource: Boolean = false, decoded: Map<String, ThemeScriptImage> = images, change: (ThemeScriptBundle) -> ThemeScriptBundle): Boolean {
        if (!allowSource && !checkSourceReady()) return false
        return try {
            val current = bundle
            val next = change(current)
            ThemeScriptContract.validate(next.manifest)
            require(next.assets.keys == next.manifest.assets.values.toSet()) { "Resource paths do not match the manifest" }
            require(next.source.isNotBlank()) { "Theme script is empty" }
            ThemeResourceLimit.SourceBytes.check(next.source.toByteArray(Charsets.UTF_8).size.toLong(), resource = next.manifest.entry)
            val nextImages = decoded.filterKeys { it in next.manifest.assets.keys }
            ThemeScriptAssets.validateAppearance(next.manifest.appearance, nextImages)
            if (next != project) {
                if (history || (gesture && !gestureSaved)) {
                    rememberEdit()
                    if (gesture) gestureSaved = true
                }
                project = next
                images = nextImages
                if (current.manifest.entry != next.manifest.entry) {
                    // 入口路径变化时把同一个脚本的草稿移到新路径。
                    sourceBuffers.remove(current.manifest.entry)?.let { sourceBuffers[next.manifest.entry] = it }
                    if (sourceFile == current.manifest.entry) sourceFile = next.manifest.entry
                }
            }
            clearError()
            true
        } catch (failure: Exception) { report(failure); false }
    }
    private fun restore(revision: Revision) {
        project = revision.bundle
        images = revision.images
        if (sourceFile !in setOf("theme.json", "manifest.json")) sourceFile = revision.bundle.manifest.entry
        while (currentFolder != "assets" && currentFolder !in folders) currentFolder = currentFolder.substringBeforeLast('/')
        refreshSource()
        clearError()
    }
    fun undo() {
        if (!canUndo || !checkSourceReady()) return
        endGesture()
        redoStack.add(Revision(bundle, images))
        restore(undoStack.removeAt(undoStack.lastIndex))
    }
    fun redo() {
        if (!canRedo || !checkSourceReady()) return
        endGesture()
        undoStack.add(Revision(bundle, images))
        restore(redoStack.removeAt(redoStack.lastIndex))
    }
    fun beginGesture() { if (!gesture) { gesture = true; gestureSaved = false } }
    fun endGesture() { gesture = false; gestureSaved = false }
    fun updateAppearance(change: (ThemeScriptAppearance) -> ThemeScriptAppearance) = edit(history = !gesture) { it.copy(manifest = it.manifest.copy(appearance = change(it.manifest.appearance))) }
    fun surface(id: String = target.id, forMode: String = mode): ThemeScriptSurface {
        val appearance = bundle.manifest.appearance.forMode(forMode)
        return (if (id in ThemeScriptContract.actionButtonIds) appearance.actionButtonSurface(id) else appearance.surfaces[id]) ?: ThemeScriptSurface()
    }
    fun resetPageBackground() = updateAppearance { base ->
        val variant = base.modes[mode] ?: ThemeAppearanceMode()
        base.copy(modes = base.modes + (mode to variant.copy(surfaces = variant.surfaces + (target.id to ThemeScriptSurface()))))
    }
    fun followChatBackgrounds() = updateAppearance { it.followChatBackgrounds() }
    fun resetButtonStyle() = updateAppearance { it.clearActionButtonSurface(target.id, mode) }
    fun updateSurface(id: String = target.id, forMode: String = mode, change: (ThemeScriptSurface) -> ThemeScriptSurface) = updateAppearance { base ->
        val variant = base.modes[forMode] ?: ThemeAppearanceMode()
        val appearance = base.forMode(forMode)
        val before = if (id in ThemeScriptContract.actionButtonIds) appearance.actionButtonSurface(id) else appearance.surfaces[id]
        val updated = change(before ?: ThemeScriptSurface())
        base.copy(modes = base.modes + (forMode to variant.copy(surfaces = variant.surfaces + (id to updated))))
    }
    fun text(forMode: String = mode): ThemeAppearanceText {
        val appearance = bundle.manifest.appearance.forMode(forMode)
        return if (target.kind != StudioKind.Typography) surface(forMode = forMode).textStyle
            else if (textTarget == "global") appearance.typography
            else appearance.textStyles[textTarget] ?: ThemeAppearanceText()
    }
    fun updateText(forMode: String = mode, change: (ThemeAppearanceText) -> ThemeAppearanceText) {
        if (target.kind == StudioKind.Typography) updateAppearance { base ->
            val variant = base.modes[forMode] ?: ThemeAppearanceMode()
            val updated = if (textTarget == "global") variant.copy(typography = change(text(forMode)))
                else variant.copy(textStyles = variant.textStyles + (textTarget to change(text(forMode))))
            base.copy(modes = base.modes + (forMode to updated))
        } else updateSurface(forMode = forMode) { it.copy(textStyle = change(it.textStyle)) }
    }
    fun icon(id: String = target.id, forMode: String = mode) = bundle.manifest.appearance.forMode(forMode).icons[id]
    fun setIcon(value: ThemeAppearanceIcon?, id: String = target.id, forMode: String = mode) = updateAppearance { base ->
        val variants = base.modes.toMutableMap()
        for (name in listOf("light", "dark")) {
            val variant = variants[name] ?: ThemeAppearanceMode()
            val icons = base.forMode(name).icons.toMutableMap()
            if (name == forMode) { if (value == null) icons.remove(id) else icons[id] = value }
            variants[name] = variant.copy(icons = icons)
        }
        base.copy(icons = base.icons - id, modes = variants)
    }
    fun setPalette(token: String, color: String?, forMode: String) = updateAppearance { base ->
        val colors = if (forMode == "light") base.palette.light else base.palette.dark
        val next = if (color == null) colors - token else colors + (token to color)
        base.copy(palette = if (forMode == "light") base.palette.copy(light = next) else base.palette.copy(dark = next))
    }
    fun color(field: String, forMode: String): String? {
        if (field == "tintColor") return icon(forMode = forMode)?.tintColor
        if (target.kind == StudioKind.Palette) return (if (forMode == "light") bundle.manifest.appearance.palette.light else bundle.manifest.appearance.palette.dark)[field]
        if (target.kind == StudioKind.Icon) return icon(forMode = forMode)?.tintColor
        if (target.kind == StudioKind.Typography) return text(forMode).color
        if (field == "textColor") return surface(forMode = forMode).textStyle.color
        val value = surface(forMode = forMode).forState(if (property == StudioProperty.States) previewState else "always")
        return when (field) { "fillColor" -> value.fillColor; "contentColor" -> value.contentColor ?: value.textStyle.color; "strokeColor" -> value.strokeColor; else -> error("Unknown color field") }
    }
    fun setColor(field: String, value: String?, forMode: String) {
        if (field == "tintColor") {
            icon(forMode = forMode)?.let { setIcon(it.copy(tintColor = value, useContentTint = if (value == null) it.useContentTint else false), forMode = forMode) }
            mode = forMode
            return
        }
        when (target.kind) {
            StudioKind.Palette -> setPalette(field, value, forMode)
            StudioKind.Icon -> icon(forMode = forMode)?.let { setIcon(it.copy(tintColor = value, useContentTint = if (value == null) it.useContentTint else false), forMode = forMode) }
            StudioKind.Surface -> updateSurface(forMode = forMode) { surface ->
                surface.copy(fillGradient = if (field == "fillColor" && value != null) null else surface.fillGradient).withStudioColor(
                    field = field,
                    value = value,
                    state = if (property == StudioProperty.States) previewState else "always",
                )
            }
            StudioKind.Typography -> updateText(forMode) { it.copy(color = value) }
        }
        mode = forMode
    }
    fun updateLayer(index: Int, change: (ThemeScriptLayer) -> ThemeScriptLayer) = updateSurface { surface -> surface.copy(layers = surface.layers.mapIndexed { i, value -> if (i == index) change(value) else value }) }
    fun addLayer(asset: String) = updateSurface { it.copy(layers = it.layers + ThemeScriptLayer("image", id = "layer_" + UUID.randomUUID().toString().replace("-", ""), asset = asset, fit = "crop")) }
    fun deleteLayer(index: Int) = updateSurface { it.copy(layers = it.layers.filterIndexed { i, _ -> i != index }) }
    fun moveLayer(index: Int, delta: Int) = updateSurface { value -> val layers = value.layers.toMutableList(); val other = index + delta; require(other in layers.indices); val item = layers.removeAt(index); layers.add(other, item); value.copy(layers = layers) }
    fun metadata(value: ThemeStudioMetadata): Boolean {
        if (!prepareProjectAction()) return false
        val accepted = edit { it.copy(manifest = it.manifest.copy(studio = value)) }
        if (accepted) refreshSource()
        return accepted
    }
    fun createFolder(name: String) {
        edit { current ->
            val path = currentFolder + "/" + name.trim()
            require(!name.contains('/') && ThemeAssetPaths.isFolder(path) && path !in folders && path !in current.assets) { "Folder name is invalid or already exists" }
            current.copy(manifest = current.manifest.copy(studio = current.manifest.studio.copy(folders = (current.manifest.studio.folders + path).distinct().sorted())))
        }
    }
    fun renameFolder(path: String, name: String) {
        val destination = path.substringBeforeLast('/') + "/" + name.trim()
        edit { current ->
            require(path != "assets" && !name.contains('/') && ThemeAssetPaths.isFolder(destination) && destination !in folders) { "Folder name is invalid or already exists" }
            fun remap(value: String): String = if (value == path || value.startsWith("$path/")) destination + value.removePrefix(path) else value
            val manifest = current.manifest.copy(entry = remap(current.manifest.entry), assets = current.manifest.assets.mapValues { (_, value) -> remap(value) }, studio = current.manifest.studio.copy(folders = current.manifest.studio.folders.map(::remap).distinct().sorted()))
            current.copy(manifest = manifest, assets = current.assets.mapKeys { (key, _) -> remap(key) })
        }.also { if (it && (currentFolder == path || currentFolder.startsWith("$path/"))) currentFolder = destination + currentFolder.removePrefix(path) }
    }
    fun deleteFolder(path: String) = edit { current ->
        require(path != "assets") { "The resource root cannot be deleted" }
        require(current.manifest.assets.values.none { it.startsWith("$path/") } && !current.manifest.entry.startsWith("$path/")) { "Only empty folders can be deleted" }
        current.copy(manifest = current.manifest.copy(studio = current.manifest.studio.copy(folders = current.manifest.studio.folders.filterNot { it == path || it.startsWith("$path/") })))
    }
    fun moveAsset(id: String, folder: String, filename: String) = edit { current ->
        require(folder == "assets" || ThemeAssetPaths.isFolder(folder)) { "Invalid destination folder" }
        val old = current.manifest.assets.getValue(id)
        val path = folder + "/" + filename.trim()
        require(!filename.contains('/') && path.substringAfterLast('.').lowercase() == old.substringAfterLast('.').lowercase() && path !in folders && ThemeAssetPaths.isFile(path) && path != current.manifest.entry && (path == old || path !in current.assets)) { "Resource name is invalid or already exists" }
        val paths = current.manifest.assets + (id to path)
        val bytes = (current.assets + (path to current.assets.getValue(old))).filterKeys { it in paths.values }
        current.copy(manifest = current.manifest.copy(assets = paths), assets = bytes)
    }
    fun assetUsed(id: String): Boolean {
        val base = bundle.manifest.appearance
        val appearances = listOf(base.copy(modes = emptyMap())) + base.modes.keys.map(base::forMode)
        return appearances.any { appearance -> appearance.icons.values.any { it.asset == id } || appearance.typography.family == "asset:$id" || appearance.textStyles.values.any { it.family == "asset:$id" } || appearance.surfaces.values.any { it.textStyle.family == "asset:$id" || it.layers.any { layer -> layer.asset == id } } }
    }
    fun deleteAsset(id: String) = edit { current ->
        require(!assetUsed(id)) { "Remove the resource bindings before deleting this file" }
        val paths = current.manifest.assets - id
        current.copy(manifest = current.manifest.copy(assets = paths), assets = current.assets.filterKeys { it in paths.values })
    }
    suspend fun importResources(uris: List<Uri>): Boolean {
        if (uris.isEmpty() || busy || !checkSourceReady()) return false
        return task {
            val original = bundle
            val folder = currentFolder
            val added = withContext(Dispatchers.IO) {
                val selected = uris.distinct()
                val currentBytes = original.source.toByteArray(Charsets.UTF_8).size.toLong() + original.assets.values.sumOf { it.size.toLong() }
                ThemeResourceLimit.AssetCount.check(selected.size.toLong(), used = original.manifest.assets.size.toLong())
                var next = original
                var pendingBytes = 0L
                for (uri in selected) {
                    currentCoroutineContext().ensureActive()
                    val (name, knownSize) = requireNotNull(context.contentResolver.query(uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)) {
                        "Cannot read resource information"
                    }.use { cursor ->
                        require(cursor.moveToFirst()) { "Resource information is missing" }
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        require(nameIndex >= 0 && !cursor.isNull(nameIndex)) { "Resource name is missing" }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        requireNotNull(cursor.getString(nameIndex)) { "Resource name is missing" } to if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex).takeIf { it >= 0L } else null
                    }
                    try {
                        val path = "$folder/$name"
                        require(ThemeAssetFormats.extension(name) in ThemeAssetFormats.resources) {
                            context.getString(R.string.studio_resource_unsupported_format, name)
                        }
                        require(ThemeAssetPaths.isFile(path)) { context.getString(R.string.studio_resource_invalid_path, path) }
                        require(path !in next.assets && path != next.manifest.entry) { "A resource with this name already exists" }
                        val budget = if (ThemeAssetFormats.extension(name) == "svg") ThemeResourceLimit.SvgBytes else ThemeResourceLimit.AssetBytes
                        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use {
                            ThemeScriptBundleStore.readLimited(it, budget.maximum.toInt(), budget, knownSize = knownSize, resource = name)
                        }
                        pendingBytes += bytes.size
                        ThemeResourceLimit.BundleBytes.check(pendingBytes, used = currentBytes, resource = name)
                        val id = "asset_" + UUID.randomUUID().toString().replace("-", "")
                        next = next.copy(manifest = next.manifest.copy(assets = next.manifest.assets + (id to path)),
                            assets = next.assets + (path to bytes)).also(ThemeScriptBundleStore::validate)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        if (failure is ThemeResourceLimitException) throw failure
                        throw IllegalArgumentException(name + ": " + failure.message, failure)
                    }
                }
                next
            }
            val prepared = withContext(Dispatchers.IO) { ThemeScriptAssets.prepare(added, fontDirectory, original, images) }
            check(edit(decoded = prepared) { added }) { error.orEmpty() }
        }
    }
    private fun resetSourceCheck() {
        // 旧稿被替换后，等待该稿的保存提示只确认落盘，不能借用下一稿的诊断。
        sourceCheck.complete(null)
        sourceCheck = CompletableDeferred()
        sourceDiagnostic = null
        sourceChecked = false
        reportedSourceDiagnostic = false
    }

    private fun finishSourceCheck(diagnostic: ThemeSourceDiagnostic?) {
        sourceDiagnostic = diagnostic
        sourceChecked = true
        sourceCheck.complete(diagnostic)
    }

    fun setSource(file: String, value: String) {
        // 原生视图可能在切换文件后回调，文件身份以创建编辑器时为准。
        if (file != sourceFile || value == sourceText) return
        sourceText = value
        val canonical = canonicalSource(file)
        fun matchesSynchronized(buffer: ThemeStudioSourceBuffer?) =
            buffer != null && !buffer.pending && buffer.canonical == canonical && buffer.text == value
        // 撤销回已同步的格式时清除待同步标记。
        sourceDirty = value != canonical && !matchesSynchronized(sourceBuffers[file]) && !matchesSynchronized(savedSources[file])
        if (!sourceDirty) sourceBuffers[file] = ThemeStudioSourceBuffer(canonical, value)
        resetSourceCheck()
    }

    suspend fun checkSource() {
        if (reportedSourceDiagnostic) return
        val check = sourceCheck
        val file = sourceFile
        val text = sourceText
        val original = bundle
        val prepared = images
        val diagnostic = withContext(Dispatchers.Default) {
            try {
                when (file) {
                    "theme.json" -> ThemeScriptAssets.validateAppearance(ThemeScriptContract.decodeResult(text, original.manifest), prepared)
                    "manifest.json" -> {
                        val next = ThemeScriptContract.decodeManifest(text)
                        next.assets.keys.forEach { id -> if (id !in original.manifest.assets) throw ThemeContractException(listOf("assets", id), "Import the resource before declaring its asset ID") }
                        ThemeScriptAssets.validateAppearance(next.appearance, prepared, listOf("appearance"))
                    }
                    else -> ThemeScriptResolver.checkSyntax(text, file)
                }
                null
            } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) {
                if (failure is ThemeScriptFailure) failure.diagnostic
                else if (file.endsWith(".json")) ThemeJsonDocument.parse(text).diagnostic(file, failure)
                else ThemeSourceDiagnostic(file, themeResourceErrorMessage(failure))
            }
        }
        if (check === sourceCheck && !reportedSourceDiagnostic && file == sourceFile && text == sourceText && original == project && prepared == images) {
            finishSourceCheck(diagnostic)
        }
    }
    private fun canonicalSource(file: String = sourceFile): String = when (file) {
            "theme.json" -> json.encodeToString(bundle.manifest.appearance)
            "manifest.json" -> json.encodeToString(bundle.manifest)
            else -> bundle.source
        }
    fun refreshSource() {
        val canonical = canonicalSource()
        val saved = sourceBuffers[sourceFile]?.takeIf { it.pending || it.canonical == canonical }
        sourceText = saved?.text ?: canonical
        sourceDirty = saved?.pending == true && sourceText != canonical
        sourceBuffers[sourceFile] = ThemeStudioSourceBuffer(canonical, sourceText, sourceDirty)
        resetSourceCheck()
    }

    private fun leaveSourceFile() {
        if (sourceDirty && !synchronizeSource(warnOnFailure = false)) {
            // 失败的同步保留原文，切回后可继续编辑，也可随工程草稿一起保存。
            sourceBuffers[sourceFile] = ThemeStudioSourceBuffer(canonicalSource(), sourceText, pending = true)
        }
    }

    fun selectFile(value: String): Boolean {
        if (value !in sourceFiles) return false
        if (value == sourceFile) return true
        val selectingEntry = value == bundle.manifest.entry
        leaveSourceFile()
        sourceFile = if (selectingEntry) bundle.manifest.entry else value
        clearError()
        refreshSource()
        return true
    }

    fun synchronizeSource(warnOnFailure: Boolean = true): Boolean {
        val accepted = edit(allowSource = true) { current ->
            val updated = when (sourceFile) {
                "theme.json" -> {
                    val appearance = ThemeScriptContract.decodeResult(sourceText, current.manifest)
                    ThemeScriptAssets.validateAppearance(appearance, images)
                    current.copy(manifest = current.manifest.copy(appearance = appearance))
                }
                "manifest.json" -> {
                    val next = ThemeScriptContract.decodeManifest(sourceText)
                    ThemeScriptAssets.validateAppearance(next.appearance, images, listOf("appearance"))
                    val bytes = next.assets.map { (id, path) ->
                        if (id !in current.manifest.assets) throw ThemeContractException(listOf("assets", id), "Import resource files before declaring new identifiers")
                        path to current.assets.getValue(current.manifest.assets.getValue(id))
                    }.toMap()
                    current.copy(manifest = next, assets = bytes)
                }
                else -> { ThemeScriptResolver.checkSyntax(sourceText, sourceFile); current.copy(source = sourceText) }
            }
            ThemeScriptBundleStore.validate(updated)
            updated
        }
        if (accepted) {
            // 同步不格式化原文，保存后继续保留共享编辑器的撤销栈与光标。
            sourceBuffers[sourceFile] = ThemeStudioSourceBuffer(canonicalSource(), sourceText)
            sourceDirty = false
            reportedSourceDiagnostic = false
            finishSourceCheck(null)
        } else if (warnOnFailure) {
            warnSourceBlocked(sourceFile)
        }
        return accepted
    }

    fun enterWorkspace(next: StudioWorkspace) {
        if (next == workspace) return
        if (workspace == StudioWorkspace.Source) leaveSourceFile()
        workspace = next
        if (next == StudioWorkspace.Source) {
            // 从设计或资源页返回时保留活动文件的待同步原文。
            if (!sourceDirty) refreshSource()
        }
    }

    suspend fun loadPreset(id: String): Boolean {
        if (!prepareProjectAction()) return false
        return task {
            val next = withContext(Dispatchers.IO) { ThemeScriptBundleStore.readPreset(context.assets, id) }
            val prepared = withContext(Dispatchers.IO) { ThemeScriptAssets.prepare(next, fontDirectory, bundle, images) }
            // 模板能从源码菜单载入，必须同步替换编辑内容，避免下一次保存写回旧稿。
            check(edit(decoded = prepared) { next }) { error.orEmpty() }
            refreshSource()
        }
    }
    private fun snapshotSources(): Map<String, ThemeStudioSourceBuffer> {
        if (project == null) return emptyMap()
        val files = sourceFiles
        val buffers = sourceBuffers.filter { (file, buffer) ->
            file in files && (buffer.pending || buffer.canonical == canonicalSource(file))
        }.toMutableMap()
        val canonical = canonicalSource()
        if (sourceDirty || sourceBuffers[sourceFile]?.canonical == canonical) {
            buffers[sourceFile] = ThemeStudioSourceBuffer(canonical, sourceText, sourceDirty)
        }
        // 默认文本不作为修改记录，单纯切换文件不会产生未保存状态。
        return buffers.filterValues { it.pending || it.text != it.canonical }
    }
    private suspend fun writeProjectDraft(): ThemeStudioDraftSaveResult {
        // 点击时固定内容，再按请求顺序写盘并更新同一份基线。
        val draft = ThemeStudioDraft(bundle, sourceFile, snapshotSources())
        return draftWrites.withLock {
            val saved = task {
                withContext(Dispatchers.IO) { ThemeStudioDraftStore.write(draftFile, draft) }
                baseline = draft.bundle
                savedSources = draft.sources
            }
            if (saved) ThemeStudioDraftSaveResult.Saved
            else ThemeStudioDraftSaveResult.WriteFailed(requireNotNull(error))
        }
    }

    suspend fun saveProjectDraft(): Boolean = writeProjectDraft() == ThemeStudioDraftSaveResult.Saved

    suspend fun saveProjectDraftWithFeedback(): ThemeStudioDraftSaveResult {
        val file = sourceFile
        val hasInactiveIssue = otherPendingSource != null
        val knownIssue = sourceDiagnostic.takeIf { sourceDirty }
        val check = currentSourceCheck.takeIf { sourceDirty && !sourceChecked }
        val write = writeProjectDraft()
        if (write is ThemeStudioDraftSaveResult.WriteFailed) return write
        if (hasInactiveIssue) return ThemeStudioDraftSaveResult.SavedWithSourceIssue

        // 先完成原文写入。只等待点击保存时那一稿的编辑器检查，保存本身不发起解析。
        val diagnostic = knownIssue ?: check?.await()
        return if (diagnostic?.file == file) ThemeStudioDraftSaveResult.SavedWithSourceIssue
        else ThemeStudioDraftSaveResult.Saved
    }

    private suspend fun validateProject(snapshot: ThemePreferenceSnapshot, viewport: ThemeScriptViewport) {
        val current = bundle
        val prepared = withContext(Dispatchers.IO) {
            ThemeScriptBundleStore.validate(current)
            ThemeScriptAssets.prepare(current, fontDirectory)
        }
        for (previewMode in listOf("light", "dark")) {
            val values = session.currentValues.withBoolean("use_system_theme", false).withString("theme_mode", previewMode)
            val colors = resolveThemeColorScheme(context, snapshot.copy(values = values))
            val result = ThemeScriptResolver.resolve(current, themeScriptContext(values, colors, previewMode == "dark", viewport, current.manifest.appearance))
            try { ThemeScriptAssets.validateAppearance(result.appearance, prepared) } catch (failure: ThemeContractException) {
                throw ThemeScriptFailure(ThemeSourceDiagnostic("${current.manifest.entry} → render(context)", failure.reason, failure.path))
            }
        }
    }
    suspend fun importSource(uri: Uri) = task {
        val text = withContext(Dispatchers.IO) {
            val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { ThemeScriptBundleStore.readLimited(it, ThemeScriptContract.MAX_SOURCE_BYTES, ThemeResourceLimit.SourceBytes) }
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        }
        val entry = bundle.manifest.entry
        if (selectFile(entry)) setSource(sourceFile, text)
    }
    suspend fun importProject(uri: Uri): Boolean {
        if (!prepareProjectAction()) return false
        return task {
            val next = withContext(Dispatchers.IO) {
                val cache = File(context.cacheDir, "theme-transfer").also { require(it.isDirectory || it.mkdirs()) }
                val prepared = ThemeTransferRepository(context).readArchive(uri, cache)
                try { ThemeScriptBundleStore.fromFiles(requireNotNull(prepared.document.script) { "This theme has no studio project" }, prepared.assets) } finally { prepared.close() }
            }
            val prepared = withContext(Dispatchers.IO) { ThemeScriptAssets.prepare(next, fontDirectory, bundle, images) }
            if (edit(decoded = prepared) { next }) { currentFolder = "assets"; refreshSource() }
        }
    }

    suspend fun exportProject(uri: Uri, snapshot: ThemePreferenceSnapshot, viewport: ThemeScriptViewport): Boolean {
        if (!prepareProjectAction()) return false
        return task {
            validateProject(snapshot, viewport)
            val avatar = DisplayPreferencesManager.getInstance(context).globalUserAvatarUri.first()
            withContext(Dispatchers.IO) {
                val info = bundle.manifest.studio
                val repository = ThemeTransferRepository(context)
                val source = ThemeTransferSource(targetName, session.currentValues, session.currentLayout, avatar)
                val cache = File(context.cacheDir, "theme-transfer").also { require(it.isDirectory || it.mkdirs()) }
                val archive = repository.createArchive(source, info.name.ifBlank { targetName }, info.author, cache, scriptBundle = bundle)
                try { repository.saveArchive(archive, uri) } finally { archive.delete() }
            }
        }
    }
    suspend fun applyToRole(snapshot: ThemePreferenceSnapshot, viewport: ThemeScriptViewport): Boolean {
        if (!prepareProjectAction()) return false
        var staged: File? = null
        return task {
            try {
                validateProject(snapshot, viewport)
                val file = withContext(Dispatchers.IO) { ThemeScriptBundleStore.create(context.filesDir, bundle).also { staged = it } }
                val reference = Uri.fromFile(file).toString()
                session.registerStagedAsset(reference)
                session.setString(ThemePreferenceValues.SCRIPT_URI_KEY, reference)
                staged = null
                withContext(Dispatchers.IO) { draftFile.delete() }
                baseline = bundle
                savedSources = snapshotSources()
            } finally { staged?.delete() }
        }
    }
}
