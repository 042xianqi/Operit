package com.ai.assistance.operit.ui.features.conversation.chat.modules.attachments

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.tools.packTool.runtime.PackageManager as ToolPackageManager
import com.ai.assistance.operit.core.tools.runtime.AIToolHandler
import com.ai.assistance.operit.data.skill.SkillRepository
import com.ai.assistance.operit.ui.theme.script.ThemeScriptAlertDialog as AlertDialog
import com.ai.assistance.operit.ui.theme.script.ThemeScriptIconButton as IconButton
import com.ai.assistance.operit.ui.theme.script.ThemeScriptTextButton as TextButton
import com.ai.assistance.operit.ui.theme.script.text.ThemeBasicTextField
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text

internal enum class AttachmentPackageKind { PACKAGE, SKILL, MCP }

internal data class AttachmentPackageOption(
    val packageName: String,
    val title: String,
    val description: String,
    val kind: AttachmentPackageKind,
)

/** 悬浮窗继续通过对话框选择包，和聊天浮层共用搜索及列表。 */
@Composable
fun PackageSelectorDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onPackageSelected: (String) -> Unit,
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.attachment_package_select_title)) },
        text = { AttachmentPackageList(onPackageSelected = onPackageSelected) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun AttachmentPackageList(onPackageSelected: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val options by produceState<List<AttachmentPackageOption>?>(null, context) {
        val toolHandler = AIToolHandler.getInstance(context)
        value = buildAttachmentPackageOptions(
            context = context,
            packageManager = ToolPackageManager.getInstance(context, toolHandler),
            skillRepository = SkillRepository.getInstance(context),
        )
    }
    AttachmentPackageList(options, onPackageSelected)
}

@Composable
internal fun AttachmentPackageList(
    options: List<AttachmentPackageOption>?,
    onPackageSelected: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val matches = remember(options, query) {
        if (query.isEmpty()) options.orEmpty() else options.orEmpty().filter { option ->
            option.title.contains(query, ignoreCase = true) ||
                option.packageName.contains(query, ignoreCase = true) ||
                option.description.contains(query, ignoreCase = true)
        }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 320.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AttachmentPackageSearch(search, onValueChange = { search = it })
        val message = when {
            options == null -> R.string.loading
            options.isEmpty() -> R.string.attachment_package_empty
            matches.isEmpty() -> R.string.attachment_package_search_empty
            else -> null
        }
        if (message != null) {
            Text(
                stringResource(message),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 18.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            // 搜索框留在顶部，只为可见的包条目创建布局。
            key(query) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(matches, key = { it.packageName }) { option ->
                        AttachmentPackageRow(option, onClick = { onPackageSelected(option.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPackageSearch(search: String, onValueChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.attachment_package_search_placeholder)
    val keyboard = LocalSoftwareKeyboardController.current
    ThemeBasicTextField(
        value = search,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.onSurface.copy(alpha = 0.05f))
                    .padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (search.isEmpty()) {
                        Text(hint, modifier = Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                if (search.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.clear_search),
                            tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun AttachmentPackageRow(option: AttachmentPackageOption, onClick: () -> Unit) {
    val (icon, label) = when (option.kind) {
        AttachmentPackageKind.PACKAGE -> Icons.Default.AutoAwesome to stringResource(R.string.attachment_package)
        AttachmentPackageKind.SKILL -> Icons.Default.Extension to stringResource(R.string.package_tab_skills)
        AttachmentPackageKind.MCP -> Icons.Default.Hub to "MCP"
    }
    val colors = MaterialTheme.colorScheme
    val subtitle = when {
        option.description.isNotBlank() -> option.description
        option.packageName != option.title -> option.packageName
        else -> null
    }
    AttachmentMenuRow(
        icon = icon,
        title = option.title,
        subtitle = subtitle,
        accented = true,
        titleMaxLines = 1,
        onClick = onClick,
        trailing = {
            Text(
                label,
                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                    .background(colors.primary.copy(alpha = 0.12f)).padding(horizontal = 5.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

private fun buildAttachmentPackageOptions(
        context: Context,
        packageManager: ToolPackageManager,
        skillRepository: SkillRepository
): List<AttachmentPackageOption> {
    val options = linkedMapOf<String, AttachmentPackageOption>()

    packageManager.getAvailablePackages().toSortedMap().forEach { (packageName, toolPackage) ->
        if (packageManager.isToolPkgContainer(packageName)) {
            return@forEach
        }
        options.putIfAbsent(
                packageName,
                AttachmentPackageOption(
                        packageName = packageName,
                        title = toolPackage.displayName.resolve(context).ifBlank { packageName },
                        description = toolPackage.description.resolve(context),
                        kind = AttachmentPackageKind.PACKAGE
                )
        )
    }

    skillRepository.getAiVisibleSkillPackages().toSortedMap().forEach { (skillName, skillPackage) ->
        options.putIfAbsent(
                skillName,
                AttachmentPackageOption(
                        packageName = skillName,
                        title = skillName,
                        description = skillPackage.description,
                        kind = AttachmentPackageKind.SKILL
                )
        )
    }

    packageManager.getAvailableServerPackages().toSortedMap().forEach { (serverName, serverConfig) ->
        options.putIfAbsent(
                serverName,
                AttachmentPackageOption(
                        packageName = serverName,
                        title = serverConfig.name.ifBlank { serverName },
                        description = serverConfig.description,
                        kind = AttachmentPackageKind.MCP
                )
        )
    }

    return options.values.toList()
}
