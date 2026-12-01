package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.ui.theme.script.text.ThemeOutlinedTextField as OutlinedTextField
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import com.ai.assistance.operit.ui.theme.script.text.ThemeBasicTextField as BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.authoring.*
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.source.rememberThemeSourceHighlighting
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.source.themeSourceColors
import com.ai.assistance.operit.ui.components.ActionSheetItem
import com.ai.assistance.operit.ui.components.menu.WorkbenchDropdownMenu
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 三个文件共享一份工程；解析失败保留原稿，诊断和补全不会提交设计属性。 */
@Composable
internal fun StudioSource(state: ThemeStudioState, viewport: ThemeScriptViewport, onImport: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var editor by remember(state.sourceFile) { mutableStateOf(TextFieldValue(state.sourceText)) }
    val undo = remember(state.sourceFile) { mutableStateListOf<TextFieldValue>() }
    val redo = remember(state.sourceFile) { mutableStateListOf<TextFieldValue>() }
    var candidates by remember(state.sourceFile) { mutableStateOf<List<ThemeSourceCompletion>?>(null) }
    var capabilities by remember { mutableStateOf(false) }
    var layout by remember(state.sourceFile) { mutableStateOf<TextLayoutResult?>(null) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val margin = with(LocalDensity.current) { 48.dp.toPx() }
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    val sourceColors = themeSourceColors(StudioBackground.luminance() < 0.5f)
    val syntaxHighlighting = rememberThemeSourceHighlighting(state.sourceFile.endsWith(".json"), sourceColors)
    val lineNumbers = remember(state.sourceText) { (1..(Regex("\\r\\n|[\\r\\n\\u2028\\u2029]").findAll(state.sourceText).count() + 1)).joinToString("\n") }
    val matches = remember(query, state.sourceText) {
        if (query.isEmpty()) emptyList() else Regex(Regex.escape(query), RegexOption.IGNORE_CASE).findAll(state.sourceText).map { it.range }.toList()
    }
    LaunchedEffect(state.sourceText) {
        if (editor.text != state.sourceText) {
            undo.clear(); redo.clear()
            editor = TextFieldValue(state.sourceText, TextRange(editor.selection.start.coerceAtMost(state.sourceText.length)))
        }
    }
    LaunchedEffect(state.sourceFile, state.sourceText, state.project, state.images, editor.composition) {
        if (editor.composition == null) { delay(400); state.checkSource() }
    }
    fun change(value: TextFieldValue) {
        if (value.text != editor.text) {
            if (editor.composition == null) {
                undo.add(editor.copy(composition = null))
                if (undo.size > 60) undo.removeAt(0)
            }
            redo.clear()
            state.setSource(value.text)
        }
        editor = value
    }
    fun locate(start: Int, end: Int) {
        editor = editor.copy(selection = TextRange(start.coerceIn(0, editor.text.length), end.coerceIn(0, editor.text.length)), composition = null)
        scope.launch {
            withFrameNanos { }
            focus.requestFocus()
            layout?.let { result ->
                val cursor = result.getCursorRect(start.coerceIn(0, result.layoutInput.text.length))
                vertical.animateScrollTo((cursor.top - margin).toInt().coerceIn(0, vertical.maxValue))
                horizontal.animateScrollTo((cursor.left - margin).toInt().coerceIn(0, horizontal.maxValue))
            }
        }
    }
    fun find(next: Boolean) {
        if (matches.isEmpty()) return
        val position = editor.selection
        val index = if (next) matches.indexOfFirst { it.first >= position.end } else matches.indexOfLast { it.last < position.start }
        val selected = if (index >= 0) matches[index] else if (next) matches.first() else matches.last()
        locate(selected.first, selected.last + 1)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { menu = true }) { Text(state.sourceFile, maxLines = 1); Icon(Icons.Default.ArrowDropDown, null) }
                WorkbenchDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    listOf("theme.json", "manifest.json", state.bundle.manifest.entry).forEach { name ->
                        ActionSheetItem(label = name, icon = if (name.endsWith(".json")) Icons.Default.Description else Icons.Default.Code, selected = state.sourceFile == name, onClick = { state.selectFile(name); menu = false })
                    }
                }
            }
            TextButton(onClick = state::formatSource, enabled = state.sourceFile.endsWith(".json") && editor.composition == null) { Text(stringResource(R.string.studio_format)) }
            TextButton(onClick = { state.synchronizeSource() }, enabled = state.sourceDirty && editor.composition == null) { Text(stringResource(R.string.studio_sync)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                redo.add(editor); editor = undo.removeAt(undo.lastIndex); state.setSource(editor.text)
            }, enabled = undo.isNotEmpty() && editor.composition == null) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo)) }
            IconButton(onClick = {
                undo.add(editor); editor = redo.removeAt(redo.lastIndex); state.setSource(editor.text)
            }, enabled = redo.isNotEmpty() && editor.composition == null) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo)) }
            TextButton(onClick = { candidates = ThemeSourceCompletions.suggest(state.sourceFile, editor.text, editor.selection.min, state.bundle.manifest.assets) }, enabled = state.sourceFile.endsWith(".json") && editor.composition == null) { Text(stringResource(R.string.studio_source_complete)) }
            TextButton(onClick = { capabilities = true }) { Text(stringResource(R.string.studio_capabilities)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.studio_find_source)) }, singleLine = true, modifier = Modifier.weight(1f))
            Text(matches.size.toString(), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelSmall)
            IconButton(onClick = { find(false) }, enabled = matches.isNotEmpty() && editor.composition == null) { Icon(Icons.Default.ExpandLess, stringResource(R.string.studio_previous_match)) }
            IconButton(onClick = { find(true) }, enabled = matches.isNotEmpty() && editor.composition == null) { Icon(Icons.Default.ExpandMore, stringResource(R.string.studio_next_match)) }
        }
        val diagnostic = state.sourceDiagnostic
        if (diagnostic != null) {
            Column(Modifier.fillMaxWidth().heightIn(max = 150.dp).background(MaterialTheme.colorScheme.errorContainer).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp).testTag("theme-source-diagnostic")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(buildString { append(diagnostic.file); diagnostic.line?.let { append(':').append(it) }; diagnostic.column?.let { append(':').append(it) } }, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    if (diagnostic.file == state.sourceFile && diagnostic.start != null) TextButton(onClick = { locate(diagnostic.start, diagnostic.end ?: diagnostic.start) }, enabled = editor.composition == null) { Text(stringResource(R.string.studio_source_locate)) }
                }
                SelectionContainer { Text(diagnostic.path.display() + "\n" + diagnostic.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer) }
            }
        } else {
            Text(stringResource(if (state.sourceChecked) R.string.studio_source_checked else R.string.studio_source_checking), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(color = StudioLine)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(sourceColors.background)) {
            val minimumWidth = maxWidth
            val textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            Row(Modifier.fillMaxSize().verticalScroll(vertical).horizontalScroll(horizontal).widthIn(min = minimumWidth).padding(vertical = 12.dp)) {
                Text(lineNumbers, Modifier.widthIn(min = 40.dp).padding(horizontal = 8.dp), style = textStyle, color = sourceColors.lineNumber)
                BasicTextField(
                    value = editor,
                    onValueChange = ::change,
                    textStyle = textStyle.copy(color = sourceColors.text),
                    cursorBrush = SolidColor(sourceColors.cursor),
                    visualTransformation = syntaxHighlighting,
                    onTextLayout = { layout = it },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.widthIn(min = (minimumWidth - 48.dp).coerceAtLeast(0.dp)).padding(end = 12.dp).focusRequester(focus).testTag("theme-source-editor"),
                )
            }
        }
        HorizontalDivider(color = StudioLine)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (state.sourceDirty) R.string.studio_source_pending else R.string.studio_source_synced), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onImport) { Text(stringResource(R.string.studio_import_script)) }
        }
    }
    candidates?.let { options ->
        AlertDialog(onDismissRequest = { candidates = null }, title = { Text(stringResource(R.string.studio_source_complete)) }, text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                if (options.isEmpty()) item { Text(stringResource(R.string.studio_source_no_candidates)) }
                items(options, key = { it.label }) { option ->
                    TextButton(onClick = {
                        option.apply(editor.text, editor.composition != null)?.let { edit -> change(TextFieldValue(edit.text, TextRange(edit.start, edit.end))); locate(edit.start, edit.end) }
                        candidates = null
                    }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) { Text(option.label); Text(option.detail, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { candidates = null }) { Text(stringResource(R.string.studio_source_close)) } })
    }
    if (capabilities) StudioSourceCapabilities(viewport) { capabilities = false }
}