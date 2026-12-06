package com.ai.assistance.operit.ui.features.management.settings.sections

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.config.model.ApiProviderType
import com.ai.assistance.operit.plugins.toolpkg.ToolPkgAiProviderRegistry
import com.ai.assistance.operit.ui.common.icons.rememberProviderLogoPainter
import com.ai.assistance.operit.ui.theme.script.ThemeScriptIconButton as IconButton
import com.ai.assistance.operit.ui.theme.script.ThemeScriptTextButton as TextButton
import com.ai.assistance.operit.ui.theme.script.text.ThemeOutlinedTextField as OutlinedTextField
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text

internal data class ProviderSelectionOption(val id: String, val displayName: String)

internal data class ProviderSelectionGroup(
    @StringRes val titleResId: Int,
    val providers: List<ProviderSelectionOption>,
    @StringRes val emptyMessageResId: Int? = null,
)

internal fun providerSelectionGroups(
    context: Context,
    pluginProviders: List<ProviderSelectionOption>,
): List<ProviderSelectionGroup> {
    val generic = listOf(
        ApiProviderType.OPENAI_GENERIC,
        ApiProviderType.OPENAI_RESPONSES_GENERIC,
        ApiProviderType.GEMINI_GENERIC,
        ApiProviderType.ANTHROPIC_GENERIC,
    )
    val aggregation = listOf(
        ApiProviderType.SILICONFLOW,
        ApiProviderType.OPENROUTER,
        ApiProviderType.OPENCODE,
        ApiProviderType.FOUR_ROUTER,
        ApiProviderType.NVIDIA,
        ApiProviderType.PPINFRA,
        ApiProviderType.NOVITA,
    )
    val local = listOf(
        ApiProviderType.LMSTUDIO,
        ApiProviderType.OLLAMA,
        ApiProviderType.OPENAI_LOCAL,
        ApiProviderType.MNN,
        ApiProviderType.LLAMA_CPP,
    )
    val grouped = (generic + aggregation + local).toSet()
    val dedicated = ApiProviderType.entries.filterNot(grouped::contains)

    fun options(types: List<ApiProviderType>) = types.map { type ->
        ProviderSelectionOption(type.name, getProviderDisplayName(type.name, context))
    }

    return listOf(
        ProviderSelectionGroup(R.string.provider_section_generic_compatible, options(generic)),
        ProviderSelectionGroup(R.string.provider_section_plugin, pluginProviders, R.string.provider_section_plugin_empty),
        ProviderSelectionGroup(R.string.provider_section_proprietary, options(dedicated)),
        ProviderSelectionGroup(R.string.provider_section_aggregation, options(aggregation)),
        ProviderSelectionGroup(R.string.provider_section_local, options(local)),
    )
}

@Composable
internal fun ApiProviderDialog(
    selectedProviderTypeId: String,
    onDismissRequest: () -> Unit,
    onProviderSelected: (String) -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val groups = remember(context, configuration) {
        providerSelectionGroups(
            context,
            ToolPkgAiProviderRegistry.list().map { ProviderSelectionOption(it.providerId, it.displayName) },
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth(0.92f)
                .heightIn(max = minOf(680.dp, configuration.screenHeightDp.dp * 0.9f)),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Text(
                    text = stringResource(R.string.select_api_provider_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
                )
                ApiProviderPicker(
                    groups = groups,
                    selectedProviderTypeId = selectedProviderTypeId,
                    onProviderSelected = onProviderSelected,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismissRequest, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

@Composable
internal fun ApiProviderPicker(
    groups: List<ProviderSelectionGroup>,
    selectedProviderTypeId: String,
    onProviderSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim()
    val filteredGroups = remember(groups, query) {
        if (query.isEmpty()) groups else groups.mapNotNull { group ->
            val matches = group.providers.filter {
                it.displayName.contains(query, ignoreCase = true) || it.id.contains(query, ignoreCase = true)
            }
            if (matches.isEmpty()) null else group.copy(providers = matches)
        }
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query) { gridState.scrollToItem(0) }

    Column(modifier) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.search_providers)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (searchQuery.isEmpty()) null else {
                {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.clear))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // 随字体放大减少列数，给完整的供应商名称留出换行空间。
            val effectiveWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = when {
                effectiveWidth >= 720.dp -> 4
                effectiveWidth >= 480.dp -> 3
                effectiveWidth >= 276.dp -> 2
                else -> 1
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredGroups.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.provider_search_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
                        )
                    }
                }
                filteredGroups.forEachIndexed { index, group ->
                    item(key = "section-${group.titleResId}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(group.titleResId),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 10.dp, top = if (index == 0) 4.dp else 16.dp, bottom = 4.dp)
                                .semantics { heading() },
                        )
                    }
                    val emptyMessageResId = group.emptyMessageResId
                    if (group.providers.isEmpty() && emptyMessageResId != null) {
                        item(key = "empty-${group.titleResId}", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(emptyMessageResId),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    items(group.providers, key = { "provider-${group.titleResId}-${it.id}" }) { provider ->
                        ProviderTile(
                            provider = provider,
                            selected = provider.id.equals(selectedProviderTypeId, ignoreCase = true),
                            plugin = group.titleResId == R.string.provider_section_plugin,
                            onClick = { onProviderSelected(provider.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderTile(
    provider: ProviderSelectionOption,
    selected: Boolean,
    plugin: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val logoSize = 22.dp
            val logo = rememberProviderLogoPainter(provider.id, logoSize)
            if (logo != null) {
                Image(logo, contentDescription = null, modifier = Modifier.size(logoSize))
            } else {
                Icon(
                    imageVector = if (plugin) Icons.Default.Extension else Icons.Default.Api,
                    contentDescription = null,
                    modifier = Modifier.size(logoSize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(provider.displayName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
