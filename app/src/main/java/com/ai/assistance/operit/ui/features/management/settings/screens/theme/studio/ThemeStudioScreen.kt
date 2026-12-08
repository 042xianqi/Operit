package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.ui.theme.script.text.ThemeOutlinedTextField as OutlinedTextField
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import com.ai.assistance.operit.ui.common.oktoast.OKToast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.ui.components.ActionSheetItem
import com.ai.assistance.operit.ui.components.menu.WorkbenchDropdownMenu
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorSession
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.NativeCodeEditor
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.ThemeEditorSession
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.workbench.ThemeWorkbenchCard
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.workbench.ThemeWorkbenchRow
import com.ai.assistance.operit.ui.theme.LocalThemePreferenceSnapshot
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** 入口只打开所选角色的制作工程，正式持久化仍经过主题页保存。 */
@Composable
internal fun ThemeStudioEntry(session: ThemeEditorSession, projectKey: String, targetName: String) {
    var opened by remember(session) { mutableStateOf(false) }
    val values by session.values.collectAsState()
    ThemeWorkbenchCard(stringResource(R.string.studio_title), icon = Icons.Default.Palette) {
        ThemeWorkbenchRow(
            title = stringResource(R.string.studio_create_theme),
            subtitle = stringResource(R.string.studio_entry_description),
            onClick = { opened = true },
        )
        if (values.string(ThemePreferenceValues.SCRIPT_URI_KEY) != null) {
            TextButton(onClick = { session.setOptionalString(ThemePreferenceValues.SCRIPT_URI_KEY, null) }) {
                Text(stringResource(R.string.theme_script_remove))
            }
        }
    }
    if (opened) ThemeStudioScreen(session, projectKey, targetName) { opened = false }
}

/** 原生全屏工作室，源码与资源使用完整工作区，设计区预览只在固定高度内展开。 */
@Composable
private fun ThemeStudioScreen(session: ThemeEditorSession, projectKey: String, targetName: String, onClose: () -> Unit) {
    val context = LocalContext.current
    // 在打开工作室窗口之前确定参照尺寸，嵌入预览和全屏预览共用它。
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val canvasInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val viewport = IntSize(
        (window.width - canvasInsets.getLeft(density, direction) - canvasInsets.getRight(density, direction)).coerceAtLeast(1),
        (window.height - canvasInsets.getTop(density) - canvasInsets.getBottom(density)).coerceAtLeast(1),
    )
    val scriptViewport = remember(viewport, density.density, density.fontScale) {
        ThemeScriptViewport.fromPixels(viewport.width, viewport.height, density.density, density.fontScale)
    }
    val state = remember(session, projectKey) {
        ThemeStudioState(context, session, projectKey, targetName) { message ->
            OKToast.warning(context, message).show()
        }
    }
    val snapshot = LocalThemePreferenceSnapshot.current
    val scope = rememberCoroutineScope()
    var leaving by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var expandedPreview by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var preset by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var importedResourceCount by remember { mutableIntStateOf(0) }
    val sourceEditors = remember(state) { mutableMapOf<String, EditorSession>() }
    var sourceEditor by remember { mutableStateOf<NativeCodeEditor?>(null) }
    var editorFocusManager by remember { mutableStateOf<FocusManager?>(null) }
    // 工作室有独立窗口，必须清除该窗口的焦点，才能在持久化前提交当前数值草稿。
    fun finishEditing() { sourceEditor?.finishComposingText(); editorFocusManager?.clearFocus(force = true) }
    suspend fun saveDraftWithNotice(): Boolean {
        if (!state.hasChanges) return true
        val result = state.saveProjectDraftWithFeedback()
        when (result) {
            ThemeStudioDraftSaveResult.Saved -> OKToast.success(context, R.string.save_successful).show()
            ThemeStudioDraftSaveResult.SavedWithSourceIssue -> OKToast.warning(context, R.string.studio_source_draft_saved, OKToast.LENGTH_LONG).show()
            is ThemeStudioDraftSaveResult.WriteFailed -> OKToast.error(context, result.reason, OKToast.LENGTH_LONG).show()
        }
        return result !is ThemeStudioDraftSaveResult.WriteFailed
    }
    fun saveDraft() {
        finishEditing()
        if (state.busy || !state.hasChanges) return
        scope.launch { saveDraftWithNotice() }
    }
    fun close() { if (!state.busy) { finishEditing(); if (state.hasChanges) leaving = true else onClose() } }
    LaunchedEffect(state) { state.load() }
    // 工程菜单可在设计或资源页导入脚本，重开的草稿也可能在这些页面恢复待同步原文。
    if (state.workspace != StudioWorkspace.Source && state.sourceDirty) {
        StudioSourceCheck(state, composing = false)
    }
    // 工程加载和位置恢复完成后才开始记忆，避免初始值覆盖上次选择。
    LaunchedEffect(state, state.project != null) {
        if (state.project != null) snapshotFlow { state.location() }.collect { state.rememberLocation(it) }
    }
    DisposableEffect(state) {
        onDispose {
            // 关闭前再保存一次，覆盖同一帧内切换组件后立即退出的情况。
            if (state.project != null) state.rememberLocation()
        }
    }
    val importAsset = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            notice = null
            if (state.importResources(uris)) {
                importedResourceCount = uris.distinct().size
                notice = R.string.studio_resources_imported
            }
        }
    }
    val importSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { state.importSource(uri) }
    }
    val importProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { state.importProject(uri) }
    }
    val exportProject = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch { if (state.exportProject(uri, snapshot, scriptViewport)) notice = R.string.studio_exported }
    }
    val projectOptions: @Composable (() -> Unit) -> Unit = { dismiss ->
        ActionSheetItem(label = stringResource(R.string.studio_project_info), icon = Icons.Default.Settings, onClick = {
            dismiss()
            finishEditing()
            if (state.prepareProjectAction()) info = true
        })
        ActionSheetItem(label = stringResource(R.string.studio_save_draft), icon = Icons.Default.Save, enabled = !state.busy && state.hasChanges, onClick = { dismiss(); saveDraft() })
        ActionSheetItem(label = stringResource(R.string.studio_import_project), icon = Icons.Default.Upload, onClick = { dismiss(); finishEditing(); if (state.prepareProjectAction()) importProject.launch(arrayOf("*/*")) })
        ActionSheetItem(label = stringResource(R.string.studio_export_project), icon = Icons.Default.Download, onClick = {
            dismiss()
            finishEditing()
            if (state.prepareProjectAction()) exportProject.launch("theme.oktheme")
        })
        HorizontalDivider()
        ActionSheetItem(label = stringResource(R.string.theme_appearance_forest), icon = Icons.Default.Palette, onClick = { dismiss(); preset = "forest" })
        ActionSheetItem(label = stringResource(R.string.theme_appearance_paper), icon = Icons.Default.Palette, onClick = { dismiss(); preset = "paper" })
        HorizontalDivider()
        ActionSheetItem(label = stringResource(R.string.studio_import_script), icon = Icons.Default.Code, onClick = { dismiss(); finishEditing(); importSource.launch(arrayOf("*/*")) })
        ActionSheetItem(label = stringResource(R.string.studio_apply_to_role), icon = Icons.Default.Check, onClick = {
            dismiss(); finishEditing(); scope.launch { if (state.applyToRole(snapshot, scriptViewport)) onClose() }
        })
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val toastView = LocalView.current
        DisposableEffect(toastView) {
            val unregister = OKToast.registerWindow(toastView)
            onDispose { unregister() }
        }
        StudioTheme(edgeToEdgeDialog = true) {
            val focusManager = LocalFocusManager.current
            DisposableEffect(focusManager) {
                editorFocusManager = focusManager
                onDispose { editorFocusManager = null }
            }
            Box(Modifier.fillMaxSize().background(StudioBackground).systemBarsPadding().imePadding()) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = ::close, enabled = !state.busy) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.studio_close)) }
                        Column(Modifier.weight(1f)) {
                            Text(state.project?.manifest?.studio?.name?.ifBlank { targetName } ?: targetName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.studio_title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (state.workspace != StudioWorkspace.Source) {
                        IconButton(onClick = { finishEditing(); state.undo() }, enabled = !state.busy && state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.studio_undo)) }
                        IconButton(onClick = { finishEditing(); state.redo() }, enabled = !state.busy && state.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.studio_redo)) }
                        Box {
                            IconButton(onClick = { finishEditing(); more = true }, enabled = !state.busy && state.project != null) { Icon(Icons.Default.MoreVert, stringResource(R.string.studio_project_actions)) }
                            WorkbenchDropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                projectOptions { more = false }
                            }
                        }
                    }
                    }
                    HorizontalDivider(color = StudioLine)
                    if (state.project != null) {
                        SecondaryTabRow(selectedTabIndex = state.workspace.ordinal, containerColor = StudioBackground, contentColor = TabRowDefaults.primaryContentColor) {
                            StudioWorkspace.entries.forEach { workspace -> Tab(selected = workspace == state.workspace, onClick = { finishEditing(); state.enterWorkspace(workspace) }, text = { Text(stringResource(workspace.label)) }) }
                        }
                        state.error?.takeUnless { state.workspace == StudioWorkspace.Source && state.sourceDiagnostic != null }?.let { message ->
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                if (state.sourceDiagnostic != null || state.blockedSourceFile != null) {
                                    TextButton(onClick = { finishEditing(); state.showSourceDiagnostic() }) {
                                        Text(stringResource(R.string.studio_source_error_open))
                                    }
                                }
                                IconButton(onClick = state::clearError) { Icon(Icons.Default.Close, stringResource(R.string.studio_close), tint = MaterialTheme.colorScheme.onErrorContainer) }
                            }
                        }
                        notice?.let { label ->
                            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (label == R.string.studio_resources_imported) stringResource(label, importedResourceCount) else stringResource(label),
                                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = StudioAccent)
                                IconButton(onClick = { notice = null }) { Icon(Icons.Default.Close, stringResource(R.string.studio_close)) }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (state.workspace) {
                                StudioWorkspace.Design -> StudioDesign(state, viewport, previewCovered = expandedPreview || state.pagePreview.selectingPage != null, onPickTarget = { finishEditing(); picker = true }, onFullPreview = { finishEditing(); expandedPreview = true })
                                StudioWorkspace.Source -> StudioSource(state, scriptViewport, sourceEditors,
                                    onSave = ::saveDraft,
                                    onClose = ::close, onEditor = { sourceEditor = it }, projectOptions = projectOptions)
                                StudioWorkspace.Resources -> StudioResources(state, onImport = {
                                    if (state.checkSourceReady()) importAsset.launch(arrayOf("*/*"))
                                })
                            }
                        }
                        if (state.workspace != StudioWorkspace.Source) {
                        HorizontalDivider(color = StudioLine)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(targetName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.studio_role_draft_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = ::saveDraft, enabled = !state.busy && state.hasChanges) { Icon(Icons.Default.Save, stringResource(R.string.studio_save_draft)) }
                            Button(onClick = { finishEditing(); scope.launch { if (state.applyToRole(snapshot, scriptViewport)) onClose() } }, enabled = !state.busy) { Text(stringResource(R.string.studio_apply_to_role)) }
                        }
                        }
                    } else if (!state.busy) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                            Button(onClick = { scope.launch { state.load() } }) { Text(stringResource(R.string.studio_retry)) }
                        }
                    }
                }
                if (state.busy) Box(Modifier.matchParentSize().background(StudioBackground.copy(alpha = .7f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            if (picker) StudioTargetPicker(state) { picker = false }
            if (info) StudioProjectInfo(state) { info = false }
            if (expandedPreview && state.pagePreview.selectingPage == null) StudioFullSheet(stringResource(R.string.studio_preview), { expandedPreview = false }) { StudioPreview(state, viewport, Modifier.fillMaxWidth().weight(1f), fullScreen = true) }
            StudioPagePreviewObjectPicker(state)
            if (leaving) AlertDialog(
                onDismissRequest = { leaving = false },
                title = { Text(stringResource(R.string.studio_unsaved_title)) },
                text = { Column { Text(stringResource(R.string.studio_unsaved_message)); state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
                confirmButton = { TextButton(onClick = { finishEditing(); scope.launch { if (saveDraftWithNotice() && !state.hasChanges) onClose() } }, enabled = !state.busy) { Text(stringResource(R.string.studio_save_and_close)) } },
                dismissButton = { Row { TextButton(onClick = onClose, enabled = !state.busy) { Text(stringResource(R.string.studio_discard)) }; TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.studio_cancel)) } } },
            )
            preset?.let { id -> AlertDialog(
                onDismissRequest = { preset = null }, title = { Text(stringResource(R.string.studio_load_preset)) },
                text = { Text(stringResource(R.string.studio_load_preset_hint)) },
                confirmButton = { TextButton(onClick = { finishEditing(); preset = null; scope.launch { state.loadPreset(id) } }) { Text(stringResource(R.string.studio_continue)) } },
                dismissButton = { TextButton(onClick = { preset = null }) { Text(stringResource(R.string.studio_cancel)) } },
            ) }
        }
    }
}

@Composable
private fun StudioDesign(state: ThemeStudioState, viewport: IntSize, previewCovered: Boolean, onPickTarget: () -> Unit, onFullPreview: () -> Unit) {
    val focusManager = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val previewHeight = (maxHeight * .44f).coerceIn(260.dp, 340.dp)
            .coerceAtMost((maxHeight - 160.dp).coerceAtLeast(0.dp))
        Column(Modifier.fillMaxSize()) {
            StudioPreviewToolbar(state, onFullPreview)
            StudioPagePreviewActions(state)
            if (!state.previewCollapsed) {
                if (previewCovered) Spacer(Modifier.fillMaxWidth().height(previewHeight))
                else StudioPreview(state, viewport, Modifier.fillMaxWidth().height(previewHeight))
            }
            Row(Modifier.fillMaxWidth().clickable(onClick = onPickTarget).background(StudioPanel).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioTargetThumbnail(state, state.target.rootTarget)
                Column(Modifier.weight(1f)) { Text(state.target.rootTarget.label(), style = MaterialTheme.typography.titleSmall); Text(stringResource(R.string.studio_select_component), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(Icons.Default.ChevronRight, null)
            }
            val properties = state.target.properties
            if (properties.size > 1) SecondaryTabRow(selectedTabIndex = properties.indexOf(state.property), containerColor = StudioBackground, contentColor = TabRowDefaults.primaryContentColor) {
                properties.forEach { property -> Tab(selected = state.property == property, onClick = { focusManager.clearFocus(force = true); state.property = property; if (property != StudioProperty.States) state.previewState = "always" }, text = { Text(stringResource(property.label)) }) }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) { key(state.target.id, state.property, state.mode, state.textTarget) { StudioProperties(state) } }
        }
    }
}

@Composable
private fun StudioTargetPicker(state: ThemeStudioState, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf<StudioGroup?>(null) }
    val labels = ThemeStudioRootTargets.associateWith { it.label() }
    val matches = ThemeStudioRootTargets.filter { query.isBlank() || labels.getValue(it).contains(query, true) || it.id.contains(query, true) }
    StudioFullSheet(stringResource(R.string.studio_select_component), onClose) {
        OutlinedTextField(query, { query = it }, leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text(stringResource(R.string.studio_search_components)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(12.dp))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.width(88.dp).fillMaxHeight().background(StudioPanel).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { selectedGroup = null }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.studio_all), color = if (selectedGroup == null) StudioAccent else MaterialTheme.colorScheme.onSurfaceVariant) }
                StudioGroup.entries.forEach { group ->
                    TextButton(onClick = { selectedGroup = group }, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)) { Text(stringResource(group.label), style = MaterialTheme.typography.labelSmall, color = if (selectedGroup == group) StudioAccent else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
            StudioGroup.entries.forEach { group ->
                val targets = matches.filter { it.group == group && (selectedGroup == null || selectedGroup == group || query.isNotBlank()) }
                if (targets.isNotEmpty()) {
                    item(key = "group:$group") { Text(stringResource(group.label), Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.labelLarge, color = StudioAccent) }
                    items(targets, key = { "${it.kind}:${it.id}" }) { target ->
                        Row(Modifier.fillMaxWidth().background(if (state.target.rootTarget == target) StudioPanel else StudioBackground).clickable { state.select(target); onClose() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StudioTargetThumbnail(state, target); Text(labels.getValue(target), Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null)
                        }
                        HorizontalDivider(color = StudioLine)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StudioProjectInfo(state: ThemeStudioState, onClose: () -> Unit) {
    var info by remember { mutableStateOf(state.bundle.manifest.studio) }
    StudioFullSheet(stringResource(R.string.studio_project_info), onClose) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { OutlinedTextField(info.name, { info = info.copy(name = it) }, label = { Text(stringResource(R.string.studio_project_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { OutlinedTextField(info.id, { info = info.copy(id = it) }, label = { Text(stringResource(R.string.studio_project_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { OutlinedTextField(info.author, { info = info.copy(author = it) }, label = { Text(stringResource(R.string.studio_author)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { OutlinedTextField(info.version, { info = info.copy(version = it) }, label = { Text(stringResource(R.string.studio_version)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { OutlinedTextField(info.description, { info = info.copy(description = it) }, label = { Text(stringResource(R.string.studio_description)) }, minLines = 3, modifier = Modifier.fillMaxWidth()) }
            item { OutlinedTextField(info.license, { info = info.copy(license = it) }, label = { Text(stringResource(R.string.studio_license)) }, minLines = 4, modifier = Modifier.fillMaxWidth()) }
            item { StudioHint(stringResource(R.string.studio_info_hint)) }
        }
        state.error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
        Button(onClick = { if (state.metadata(info)) onClose() }, modifier = Modifier.fillMaxWidth().padding(14.dp)) { Text(stringResource(R.string.studio_save)) }
    }
}
