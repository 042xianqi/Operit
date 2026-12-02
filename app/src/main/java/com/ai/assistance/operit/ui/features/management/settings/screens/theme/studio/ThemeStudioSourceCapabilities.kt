package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.BuildConfig
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.*
import com.ai.assistance.operit.data.theme.script.authoring.*
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import com.ai.assistance.operit.ui.theme.script.text.ThemeOutlinedTextField as OutlinedTextField

/** 查询直接读取当前安装包的目标与模型；系统限制与字段合法性分别说明。 */
@Composable
internal fun StudioSourceCapabilities(viewport: ThemeScriptViewport, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val surfaceLabel = stringResource(R.string.studio_capability_surface)
    val iconLabel = stringResource(R.string.studio_capability_icon)
    val textLabel = stringResource(R.string.studio_capability_text)
    val paletteLabel = stringResource(R.string.studio_capability_palette)
    val controlsLabel = stringResource(R.string.studio_capability_controls)
    val rows = remember(surfaceLabel, iconLabel, textLabel, paletteLabel, controlsLabel) {
        buildList {
            ThemeScriptContract.surfaceIds.forEach { id ->
                val properties = ThemeStudioSurfaceControls.getValue(id).flatMap { control -> when (control) {
                    StudioSurfaceControl.ContentColor -> listOf("contentColor")
                    StudioSurfaceControl.Stroke -> listOf("strokeColor", "strokeWidth")
                    StudioSurfaceControl.Shape -> listOf("shape")
                    StudioSurfaceControl.Padding -> listOf("padding")
                    StudioSurfaceControl.MinHeight -> listOf("minHeight")
                    StudioSurfaceControl.Elevation -> listOf("elevation")
                    StudioSurfaceControl.Typography -> listOf("textStyle")
                    StudioSurfaceControl.AvatarSize -> listOf("size")
                    StudioSurfaceControl.MessageWidth -> listOf("messageWidth")
                    StudioSurfaceControl.PopupOffset -> listOf("popupOffset")
                    StudioSurfaceControl.SystemBarIcons -> listOf("contentColor")
                } }
                add(ThemeSourceCapability("surfaces[\"$id\"]", listOf(surfaceLabel, if (properties.isEmpty()) "" else "$controlsLabel ${properties.joinToString()}").filter(String::isNotEmpty).joinToString(" · ")))
            }
            ThemeScriptContract.iconIds.forEach { add(ThemeSourceCapability("icons[\"$it\"]", iconLabel)) }
            ThemeStyleTargets.textIds.forEach { add(ThemeSourceCapability("textStyles[\"$it\"]", textLabel)) }
            ThemeScriptContract.colorTokens.forEach { add(ThemeSourceCapability("palette.light.$it / palette.dark.$it", paletteLabel)) }
            addAll(ThemeSourceCapabilities.fields())
        }
    }
    val filtered = remember(query, rows) { rows.filter { (it.id + " " + it.detail).contains(query, ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.studio_capabilities)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.studio_capability_version, BuildConfig.VERSION_NAME, ThemeScriptContract.API_VERSION, Build.VERSION.SDK_INT), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(if (Build.VERSION.SDK_INT >= 31) R.string.studio_capability_blur_available else R.string.studio_capability_blur_unavailable), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.studio_capability_limits, ThemeScriptContract.MAX_ASSETS, ThemeScriptContract.MAX_SOURCE_BYTES / 1024, ThemeScriptContract.MAX_RESULT_BYTES / 1024, ThemeScriptContract.MAX_JSON_DEPTH), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.studio_capability_viewport, viewport.widthDp, viewport.heightDp, viewport.widthSizeClass, viewport.density, viewport.fontScale), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.studio_capability_scope), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.studio_capability_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("theme-capability-search"))
                LazyColumn(Modifier.weight(1f, fill = false).testTag("theme-capability-results")) {
                    if (filtered.isEmpty()) item { Text(stringResource(R.string.studio_source_no_candidates)) }
                    items(filtered, key = { it.id }) { row ->
                        SelectionContainer {
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Text(row.id, style = MaterialTheme.typography.bodySmall)
                                Text(row.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.studio_source_close)) } },
    )
}