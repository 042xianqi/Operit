package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.data.theme.script.authoring.display
import com.ai.assistance.operit.ui.components.ActionSheetItem
import com.ai.assistance.operit.ui.components.menu.WorkbenchDropdownMenu
import com.ai.assistance.operit.ui.features.conversation.workspace.browser.WorkspaceBrowserPreferences
import com.ai.assistance.operit.ui.features.conversation.workspace.browser.WorkspaceBrowserSettings
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.*
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StudioSourceCheck(state: ThemeStudioState, composing: Boolean) {
    LaunchedEffect(state.currentSourceCheck, state.project, state.images, composing) {
        if (!composing) {
            delay(400)
            state.checkSource()
        }
    }
}

/** 源码与工作区共用编辑会话及工具，主题工程只提供领域能力和持久化动作。 */
@Composable
internal fun StudioSource(
    state: ThemeStudioState, viewport: ThemeScriptViewport,
    editors: MutableMap<String, EditorSession>,
    onSave: () -> Unit, onClose: () -> Unit,
    onEditor: (NativeCodeEditor?) -> Unit,
    projectOptions: @Composable (() -> Unit) -> Unit,
) {
    val file = state.sourceFile
    val session = remember(state, file) { editors.getOrPut(file) { EditorSession(state.sourceText) } }
    var editor by remember(file) { mutableStateOf<NativeCodeEditor?>(null) }
    var filesOpen by remember { mutableStateOf(false) }
    var capabilities by remember { mutableStateOf(false) }
    var problemOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val preferences = remember(context) { WorkspaceBrowserPreferences(context) }
    val browser by preferences.settings.collectAsState(initial = WorkspaceBrowserSettings())
    val settings = browser.editor.copy(wordWrap = browser.wordWrap)
    val scope = rememberCoroutineScope()
    fun changeSettings(change: (EditorSettings) -> EditorSettings) {
        scope.launch {
            try { preferences.update { current ->
                val updated = change(current.editor.copy(wordWrap = current.wordWrap))
                current.copy(editor = updated, wordWrap = updated.wordWrap)
            } } catch (cancel: CancellationException) { throw cancel } catch (failure: Exception) { com.ai.assistance.operit.util.logging.AppLogger.e("ThemeStudio", "保存编辑器设置失败", failure) }
        }
    }
    val provider = remember(file, state.bundle.manifest.assets) { ThemeStudioCompletionProvider(file, state.bundle.manifest.assets) }
    val diagnostic = state.sourceDiagnostic
    val markers = remember(file, diagnostic, state.sourceText) {
        if (diagnostic?.file == file && diagnostic.start != null) {
            val start = diagnostic.start.coerceIn(0, state.sourceText.length)
            val end = (diagnostic.end ?: start).coerceIn(start, state.sourceText.length)
            EditorDiagnosticSnapshot(state.sourceText, listOf(EditorDiagnostic(start, end, diagnostic.path.display() + "\n" + diagnostic.reason)))
        } else null
    }
    StudioSourceCheck(state, composing = session.status.composing)
    var searchVisible by remember(file) { mutableStateOf(false) }
    var query by remember(file) { mutableStateOf("") }
    var replacement by remember(file) { mutableStateOf("") }
    var replacementVisible by remember(file) { mutableStateOf(false) }
    var searchOptions by remember(file) { mutableStateOf(EditorSearchOptions()) }
    var searchResult by remember(file) { mutableStateOf(EditorSearchResult()) }
    var searching by remember(file) { mutableStateOf(false) }
    var active by remember(file) { mutableIntStateOf(0) }
    var navigation by remember(file) { mutableIntStateOf(0) }
    var searchRequest by remember(file) { mutableIntStateOf(0) }
    fun openSearch(seed: String? = null, selected: EditorSearchScope? = null) {
        session.document.searchScope = selected
        session.searchScope = selected
        seed?.let { query = it }
        searchVisible = true
        searchRequest++
    }
    fun closeSearch() { searchVisible = false; searchResult = EditorSearchResult(); editor?.dismissCompletions() }
    BackHandler(searchVisible) { closeSearch() }
    LaunchedEffect(searchVisible, query, searchOptions, state.sourceText, session.searchScope) {
        if (!searchVisible) return@LaunchedEffect
        searching = true
        try {
            val text = state.sourceText
            val result = withContext(Dispatchers.Default) { searchEditorText(text, query, searchOptions, scope = session.searchScope) }
            searchResult = result
            active = active.coerceIn(0, (result.matches.size - 1).coerceAtLeast(0))
            navigation++
        } finally { searching = false }
    }
    fun replaceMatches(all: Boolean) {
        val view = editor ?: return
        if (session.readOnly || session.status.composing) return
        val snapshot = session.document.snapshot()
        val expectedQuery = query
        val expectedReplacement = replacement
        val expectedOptions = searchOptions
        val expectedScope = session.searchScope
        val expectedActive = active
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                searchEditorText(snapshot.toString(), expectedQuery, expectedOptions, expectedReplacement, expectedScope)
            }
            if (!view.ownsSnapshot(snapshot) || session.readOnly || view.hasComposingText() ||
                !searchVisible || query != expectedQuery || replacement != expectedReplacement ||
                searchOptions != expectedOptions || session.searchScope != expectedScope || (!all && active != expectedActive)) return@launch
            searchResult = result
            if (result.error != null) return@launch
            val matches = if (all) result.matches else listOfNotNull(result.matches.getOrNull(expectedActive))
            if (matches.isNotEmpty()) {
                val start = matches.first().start
                val end = matches.last().end
                val updated = replaceEditorMatches(snapshot.toString(), matches)
                view.replaceEditorRange(start, end, updated.substring(start, end + updated.length - snapshot.length))
            }
        }
    }
    Column(Modifier.fillMaxSize().testTag("theme-source-editor")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { editor?.finishComposingText(); filesOpen = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(file.substringAfterLast('/') + if (state.sourceDirty) " *" else "", Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp))
                }
                WorkbenchDropdownMenu(filesOpen, { filesOpen = false }) {
                    listOf("theme.json", "manifest.json", state.bundle.manifest.entry).forEach { name ->
                        ActionSheetItem(label = name, icon = if (name.endsWith(".json")) Icons.Default.Description else Icons.Default.Code,
                            selected = file == name, onClick = { editor?.finishComposingText(); state.selectFile(name); filesOpen = false })
                    }
                }
            }
            if (diagnostic != null) IconButton(onClick = { problemOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ErrorOutline, stringResource(R.string.studio_source_problem), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            }
            EditorToolbar(session, editor, settings, ::changeSettings, state.hasChanges, state.busy,
                onSave = { editor?.finishComposingText(); onSave() }, onFind = { openSearch() },
                onSaveAs = {}, onReload = {}, onClose = onClose, onSettings = { settingsOpen = true },
                path = file, environment = "android", saveLabel = R.string.studio_save_draft, fileActions = false,
                editActions = listOf(
                    EditorContextAction(R.string.studio_capabilities, Icons.Default.Info) { capabilities = true },
                    EditorContextAction(R.string.studio_sync, Icons.Default.Refresh, state.sourceDirty && !state.busy && !session.status.composing) { state.synchronizeSource() },
                    EditorContextAction(R.string.studio_source_problem, Icons.Default.ErrorOutline, diagnostic != null) { problemOpen = true },
                ), projectOptions = projectOptions)
        }
        HorizontalDivider(color = StudioLine)
        key(file) {
            CodeEditor(
                code = state.sourceText, language = if (file.endsWith(".json")) "json" else "javascript",
                fileKey = "theme-studio/$file", fileName = file,
                onCodeChange = { text ->
                    if (state.workspace == StudioWorkspace.Source) state.setSource(file, text)
                },
                modifier = Modifier.fillMaxWidth().weight(1f), session = session, readOnly = session.readOnly || state.busy,
                enableCompletion = true, completionProvider = provider, diagnostics = markers,
                editorRef = { view ->
                    editor = view
                    if (state.sourceFile == file) onEditor(view)
                },
                searchMatches = searchResult.matches.map { it.range }, activeSearchMatch = active,
                searchNavigationRequest = navigation, onFind = ::openSearch,
                onKeyCommand = { command -> if (state.busy) true else when (command) {
                    EditorKeyCommand.SAVE -> { editor?.finishComposingText(); if (state.hasChanges && !session.readOnly) onSave(); true }
                    EditorKeyCommand.SAVE_AS -> false
                    EditorKeyCommand.CLOSE -> { onClose(); true }
                    EditorKeyCommand.FIND -> { openSearch(); true }
                    EditorKeyCommand.ESCAPE -> if (searchVisible) { closeSearch(); true } else false
                } },
            )
        }
        if (searchVisible) EditorFindPanel(query, { query = it }, replacement, { replacement = it },
            replacementVisible, { replacementVisible = it }, searchRequest, searchOptions, { searchOptions = it },
            searchResult.matches.size, active, searchResult.error, !session.readOnly && !session.status.composing,
            session.searchScope != null, { session.document.searchScope = null; session.searchScope = null },
            onPrevious = { if (searchResult.matches.isNotEmpty()) { active = (active - 1 + searchResult.matches.size) % searchResult.matches.size; navigation++ } },
            onNext = { if (searchResult.matches.isNotEmpty()) { active = (active + 1) % searchResult.matches.size; navigation++ } },
            onReplace = { replaceMatches(false) }, onReplaceAll = { replaceMatches(true) }, onClose = ::closeSearch, searching = searching)
    }
    if (capabilities) StudioSourceCapabilities(viewport) { capabilities = false }
    if (settingsOpen) EditorSettingsScreen(settings, ::changeSettings) { settingsOpen = false }
    if (problemOpen) AlertDialog(onDismissRequest = { problemOpen = false },
        title = { Text(diagnostic?.let { problem ->
            buildString { append(problem.file); problem.line?.let { append(':'); append(it) }; problem.column?.let { append(':'); append(it) } }
        }.orEmpty()) }, text = { Text(diagnostic?.let { it.path.display() + "\n" + it.reason }.orEmpty()) },
        confirmButton = { TextButton(onClick = {
            problemOpen = false
            if (diagnostic?.file == file && diagnostic.start != null) editor?.revealRange(diagnostic.start, diagnostic.end ?: diagnostic.start)
            else state.showSourceDiagnostic()
        }, enabled = diagnostic != null) { Text(stringResource(R.string.studio_source_locate)) } },
        dismissButton = { TextButton(onClick = { problemOpen = false }) { Text(stringResource(R.string.close)) } })
}
