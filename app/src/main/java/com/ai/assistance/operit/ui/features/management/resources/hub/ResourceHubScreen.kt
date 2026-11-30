@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.ai.assistance.operit.ui.features.management.resources.hub

import com.ai.assistance.operit.ui.theme.script.ThemePageScaffold as Scaffold
import com.ai.assistance.operit.ui.theme.script.text.ThemeOutlinedTextField as OutlinedTextField
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.resources.OfflineResources
import com.ai.assistance.operit.data.resources.models.*
import com.ai.assistance.operit.ui.features.management.settings.components.speech.workbench.*
import com.ai.assistance.operit.ui.features.management.settings.components.speech.workbench.SpeechChoice
import com.ai.assistance.operit.ui.features.management.settings.components.speech.workbench.SpeechChoicePanel
import com.ai.assistance.operit.ui.features.management.settings.components.speech.workbench.SpeechWorkbenchSheet
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import com.ai.assistance.operit.terminal.data.TerminalProfile
import com.ai.assistance.operit.terminal.data.TerminalProfileSettings
import com.ai.assistance.operit.terminal.utils.TerminalProfileStore
import com.ai.assistance.operit.terminal.data.TerminalDistribution
import com.ai.assistance.operit.terminal.utils.TerminalDistributions
import com.ai.assistance.operit.terminal.utils.TerminalRootfsInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 内置 Alpine 的实例 id，与 `AlpineRuntime.PROFILE_ID` 一致。
 *
 * terminal 模块的 `AlpineRuntime` 未把该常量暴露给 UI 层使用场景，
 * 这里显式声明一次；若将来 id 变更，两处同步修改。
 */
private const val ALPINE_PROFILE_ID = "alpine"

internal fun categoryTitle(category: String): Int = when (category) {
    "stt" -> R.string.resource_catalog_speech
    "tts" -> R.string.hub_category_tts
    "ocr" -> R.string.hub_category_ocr
    "runtime" -> R.string.resource_catalog_environment
    "export" -> R.string.resource_catalog_export
    "template" -> R.string.hub_category_templates
    "engine" -> R.string.hub_category_engines
    "imported" -> R.string.hub_imported
    else -> R.string.hub_all
}
internal fun ModelDownloadSource.displayName(): String = when (this) {
    ModelDownloadSource.HUGGING_FACE -> "Hugging Face"
    ModelDownloadSource.HF_MIRROR -> "HF-Mirror"
    ModelDownloadSource.MODELSCOPE -> "ModelScope"
}
@Composable
internal fun ResourceHubScreen(model: ResourceHubViewModel, requested: String?, maintenance: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val state by model.state.collectAsState()
    val preferences = remember { context.getSharedPreferences("offline_resource_hub", 0) }
    var sourceName by rememberSaveable { mutableStateOf(preferences.getString("source", ModelDownloadSource.HUGGING_FACE.name)!!) }
    val source = ModelDownloadSource.valueOf(sourceName)
    var sources by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(if (requested in setOf("tts", "stt", "ocr", "speech") || requested == null) 0 else 1) }
    var modelFilter by rememberSaveable { mutableStateOf(if (requested in setOf("tts", "stt", "ocr")) requested!! else "all") }
    var resourceFilter by rememberSaveable { mutableStateOf(if (requested == "templates") "template" else "all") }
    var query by rememberSaveable { mutableStateOf("") }
    var readyOnly by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(requested?.takeUnless { it in setOf("tts", "stt", "ocr", "templates", "extensions") }) }
    var exploring by rememberSaveable { mutableStateOf(false) }
    var choosingResource by remember { mutableStateOf(false) }
    var pendingTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPurpose by rememberSaveable { mutableStateOf(SpeechModelPurpose.TTS.name) }
    var pendingName by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmEnvironment by rememberSaveable { mutableStateOf(false) }
    var confirmTemplates by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<HubEntry?>(null) }
    // 终端实例注册表。放在这里而不是 ViewModel，是因为它只服务这张卡片：
    // 切换默认实例要立刻落盘（TerminalProfileStore.save 是原子写），
    // 不需要跨页面共享状态。
    val terminalStore = remember(context) { TerminalProfileStore(context) }
    var terminalSettings by remember {
        mutableStateOf(
            terminalStore.load() ?: terminalStore.defaultSettings(context.filesDir)
        )
    }
    var terminalExpanded by rememberSaveable { mutableStateOf(true) }
    // 正在下载/安装的发行版 id；同一时间只允许一个，避免并发解包。
    var terminalBusyId by remember { mutableStateOf<String?>(null) }
    var terminalBusyPhase by remember { mutableStateOf("") }
    var terminalError by remember { mutableStateOf<String?>(null) }
    val terminalScope = rememberCoroutineScope()
    val terminalClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
    val instancesRoot = remember { File(context.filesDir, "usr/var/lib/proot-distro/installed-rootfs") }
    // 下载并安装某个发行版，成功后立刻并入注册表，界面即可切换。
    fun installDistribution(distribution: TerminalDistribution) {
        if (terminalBusyId != null) return
        terminalBusyId = distribution.id
        terminalBusyPhase = "下载中"
        terminalError = null
        terminalScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cache = File(context.cacheDir, "rootfs-${distribution.id}.tar.xz")
                    val request = Request.Builder().url(distribution.url).build()
                    terminalClient.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "下载失败：HTTP ${response.code}" }
                        val body = response.body ?: error("下载失败：响应为空")
                        cache.outputStream().use { out -> body.byteStream().copyTo(out) }
                    }
                    try {
                        TerminalRootfsInstaller.installFromArchive(
                            archiveOpener = { cache.inputStream() },
                            instancesRoot = instancesRoot,
                            distributionId = distribution.id,
                            rootfsDirectoryName = distribution.rootfsDirectoryName,
                            displayName = distribution.name,
                            expectedSha256 = distribution.sha256,
                            onProgress = { progress ->
                                terminalBusyPhase = if (progress.state == "extracting") "解包中" else "下载中"
                            },
                        ).getOrThrow()
                    } finally {
                        cache.delete()
                    }
                }
            }
            result.onSuccess { installed ->
                terminalSettings.withProfile(installed.profile)?.let { updated ->
                    terminalSettings = updated
                    runCatching { terminalStore.save(updated) }
                }
            }.onFailure { error ->
                terminalError = error.message ?: "安装失败"
            }
            terminalBusyId = null
            terminalBusyPhase = ""
        }
    }
    val busy = state.active != null || state.checking || maintenance
    val input = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val target = pendingTarget
            if (target != null) model.importResource(target, uri)
            else model.preview(uri, SpeechModelPurpose.valueOf(pendingPurpose), pendingName)
        }
    }
    val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) pendingTarget?.let { model.export(it, uri) }
    }
    fun importEntry(entry: HubEntry) {
        if (!entry.importable) return
        pendingTarget = entry.id
        input.launch(arrayOf("application/zip", "application/octet-stream", "application/x-bzip2", "application/gzip", "application/x-tar", "application/x-zip-compressed"))
    }
    BackHandler(enabled = state.active != null || maintenance) { if (!maintenance) model.cancel() }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.offline_resources_title)) }, navigationIcon = {
            IconButton(enabled = !state.deleting && !maintenance, onClick = { if (state.active == null) onClose() else model.cancel() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(if (state.active == null) R.string.back else R.string.cancel))
            }
        })
    }, bottomBar = {
        if (state.active != null) Surface(tonalElevation = 4.dp) { HubActiveTask(state, model::cancel) }
    }) { padding ->
        val filter = if (tab == 0) modelFilter else resourceFilter
        val filtered = state.entries.filter { entry ->
            entry.isModel == (tab == 0) && (!readyOnly || entry.ready) &&
                (filter == "all" || entry.category == filter || (filter == "imported" && entry.model?.imported == true)) &&
                (query.isBlank() || listOf(entry.name, entry.description, entry.model?.hfRepository.orEmpty(), entry.model?.languages?.joinToString().orEmpty()).any { it.contains(query, true) })
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                OutlinedCard(shape = RoundedCornerShape(20.dp), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.CloudDownload, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(stringResource(R.string.hub_hero_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.hub_hero_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = model::refresh, enabled = !busy) {
                                if (state.checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Refresh, stringResource(R.string.resource_refresh))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Android · arm64-v8a", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FilterChip(selected = readyOnly, onClick = { readyOnly = !readyOnly }, label = { Text(stringResource(R.string.hub_ready_count, state.entries.count(HubEntry::ready))) })
                        }
                    }
                }
            }
            item {
                TerminalInstancesCard(
                    settings = terminalSettings,
                    expanded = terminalExpanded,
                    busyId = terminalBusyId,
                    busyPhase = terminalBusyPhase,
                    error = terminalError,
                    onToggle = { terminalExpanded = !terminalExpanded },
                    onSelect = { id ->
                        terminalSettings.withDefault(id)?.let { updated ->
                            terminalSettings = updated
                            runCatching { terminalStore.save(updated) }
                        }
                    },
                    onInstall = { distribution -> installDistribution(distribution) },
                )
            }
            item {
                SecondaryTabRow(selectedTabIndex = tab, modifier = Modifier.fillMaxWidth(), contentColor = TabRowDefaults.primaryContentColor) {
                    listOf(R.string.hub_models, R.string.hub_resources).forEachIndexed { index, title ->
                        Tab(selected = index == tab, onClick = { tab = index; query = "" }, text = { Text(stringResource(title)) })
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp),
                        placeholder = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(20.dp)) })
                    FilledTonalButton(onClick = { if (tab == 0) exploring = true else choosingResource = true }, enabled = !busy) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(if (tab == 0) R.string.hub_explore else R.string.offline_resources_import))
                    }
                }
            }
            if (tab == 0) item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hub_download_source), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { sources = true }, enabled = !busy) { Text(source.displayName()) }
                }
            }
            item {
                val categories = if (tab == 0) listOf("all", "stt", "tts", "ocr", "imported") else listOf("all", "runtime", "export", "template", "engine")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { category -> FilterChip(selected = filter == category, onClick = { if (tab == 0) modelFilter = category else resourceFilter = category }, label = { Text(stringResource(categoryTitle(category))) }) }
                }
            }
            if (state.message.isNotBlank()) item {
                Surface(shape = RoundedCornerShape(12.dp), color = if (state.failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer) {
                    Text(state.message, Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (maintenance || state.ubuntuPending) item { Text(stringResource(R.string.resource_ubuntu_delete_pending), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            for ((category, entries) in filtered.groupBy(HubEntry::category)) {
                item(key = "section-$category") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(categoryTitle(category)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (category == "template") TextButton(onClick = { confirmTemplates = true }, enabled = !busy && entries.any { !it.ready }) { Text(stringResource(R.string.hub_prepare_all)) }
                    }
                }
                if (category == "template") {
                    items(entries.chunked(3), key = { "templates-${it.first().id}" }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { entry ->
                                OutlinedCard(onClick = { details = entry.id }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(entry.pack!!.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                            if (entry.ready) Icon(Icons.Default.CheckCircle, stringResource(R.string.hub_ready), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        }
                                        Text(stringResource(if (entry.ready) R.string.hub_ready else R.string.hub_unprepared), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(resourceSize(entry.bytes), style = MaterialTheme.typography.labelSmall)
                                        if (state.active != null && state.transferId == entry.id) HubTransferProgress(state)
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else items(entries, key = HubEntry::id) { entry ->
                    HubResourceCard(entry, state, busy, state.ubuntuInstalled, onDetails = { details = entry.id }, onDownload = { download = entry })
                }
            }
            if (filtered.isEmpty() && !state.checking) item { Text(stringResource(R.string.hub_empty), Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Text(stringResource(R.string.hub_footer), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (sources) SpeechChoicePanel(stringResource(R.string.hub_download_source), ModelDownloadSource.values().map { SpeechChoice(it.name, it.displayName()) }, source.name,
        onSelect = { sourceName = it; preferences.edit().putString("source", it).apply(); sources = false }, onDismiss = { sources = false })
    state.entries.firstOrNull { it.id == details }?.let { entry ->
        HubDetailSheet(entry, state, busy, onDismiss = { details = null }, onDownload = { download = entry; details = null },
            onImport = { details = null; importEntry(entry) }, onExport = { details = null; pendingTarget = entry.id; output.launch("operit-${entry.id.replace('@', '-')}.zip") },
            onDelete = { environment -> details = null; confirm = entry.id; confirmEnvironment = environment })
    }
    if (exploring) HubModelImportSheet(state.entries.filter { it.model != null && it.model.imported.not() }, source,
        onDismiss = { exploring = false }, onCatalog = { exploring = false; details = it.id },
        onRepository = { input, revision, purpose, name -> exploring = false; model.downloadRepository(input, source, revision, purpose, name) },
        onLocal = { purpose, name -> exploring = false; pendingTarget = null; pendingPurpose = purpose.name; pendingName = name; input.launch(arrayOf("application/zip", "application/octet-stream", "application/gzip", "application/x-bzip2", "application/x-tar")) })
    if (choosingResource) SpeechChoicePanel(stringResource(R.string.hub_import_resource), state.entries.filter { !it.isModel && it.importable }.map { SpeechChoice(it.id, it.name) }, "",
        onSelect = { id -> choosingResource = false; importEntry(state.entries.first { it.id == id }) }, onDismiss = { choosingResource = false })
    state.preview?.let { preview ->
        SpeechWorkbenchSheet(stringResource(R.string.hub_import_preview), model::discardPreview, dismissEnabled = !busy) {
            Text(preview.model.name, style = MaterialTheme.typography.titleMedium)
            Text("${preview.model.driver.type} · ${preview.model.files.size} · ${resourceSize(preview.model.files.sumOf(ModelFile::bytes))}")
            Text(stringResource(R.string.hub_preview_hint), style = MaterialTheme.typography.bodySmall)
            Button(onClick = model::installPreview, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.hub_install)) }
        }
    }
    state.entries.firstOrNull { it.id == confirm }?.let { entry ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(stringResource(R.string.resource_delete_title)) },
            text = { Text(if (confirmEnvironment) stringResource(R.string.resource_delete_ubuntu_confirm) else if (entry.id == OfflineResources.UBUNTU) stringResource(R.string.hub_remove_archive_hint) else stringResource(R.string.resource_delete_confirm, entry.name)) },
            confirmButton = { TextButton(onClick = { confirm = null; model.delete(entry, confirmEnvironment) }) { Text(stringResource(R.string.resource_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
    }
    download?.let { entry ->
        AlertDialog(onDismissRequest = { download = null }, title = { Text(entry.name) }, text = { Text(stringResource(R.string.hub_download_confirm, resourceSize(entry.bytes)) + if (entry.model != null) "\n" + stringResource(R.string.hub_engine_dependency) else "") },
            confirmButton = { TextButton(onClick = { download = null; model.download(entry, source) }) { Text(stringResource(if (entry.updateAvailable) R.string.hub_update_resource else R.string.offline_resources_download)) } },
            dismissButton = { TextButton(onClick = { download = null }) { Text(stringResource(R.string.cancel)) } })
    }
    if (confirmTemplates) AlertDialog(onDismissRequest = { confirmTemplates = false }, title = { Text(stringResource(R.string.hub_prepare_all)) },
        text = { Text(stringResource(R.string.hub_prepare_all_hint)) }, confirmButton = { TextButton(onClick = { confirmTemplates = false; model.downloadTemplates() }) { Text(stringResource(R.string.offline_resources_download)) } },
        dismissButton = { TextButton(onClick = { confirmTemplates = false }) { Text(stringResource(R.string.cancel)) } })
}

/**
 * 「终端实例」卡片。
 *
 * 「离线资源」页的标题就是「运行环境」，终端默认环境属于同一类概念，
 * 因此放在这里而不是另开页面。数据直接来自 terminal 模块的
 * [TerminalProfileStore]：Alpine 是随 APK 内置的（`AlpineRuntime`），
 * 其余发行版由 `TerminalDistributions` 描述。
 */
@Composable
private fun TerminalInstancesCard(
    settings: TerminalProfileSettings,
    expanded: Boolean,
    busyId: String?,
    busyPhase: String,
    error: String?,
    onToggle: () -> Unit,
    onSelect: (String) -> Unit,
    onInstall: (TerminalDistribution) -> Unit,
) {
    // 只在本机架构可用时才给出下载入口（aarch64 之外直接为空）。
    val downloadable = remember { TerminalDistributions.availableOnCurrentDevice() }
    // 「在注册表里」≠「已安装」：reconcile() 会把磁盘上已知的候选 rootfs
    // 全部补进 profiles（含未解包的），所以必须看 profile.installed 字段。
    // 内置 Alpine 未解包也可立即切换，计入「可切换」。
    val readyCount = settings.profiles.count { it.installed || it.id == ALPINE_PROFILE_ID }
    val pending = downloadable.filter { distribution ->
        settings.profiles.none { it.id == distribution.rootfsDirectoryName && it.installed }
    }
    OutlinedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Terminal, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("终端实例", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "可切换 $readyCount 个 · 可再下载 ${pending.size} 个；点击切换默认",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (!expanded) return@Column
            if (error != null) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Text(error, Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            // 可切换区。包含两类：
            //   1) 已安装的（installed=true）
            //   2) 内置的 Alpine —— 它随 APK 打包，未解包时也必须能选为默认。
            //      否则全新安装的用户在列表里根本看不到它：既过不了 installed
            //      过滤，也不在 pending（那份清单来自可下载发行版，不含内置环境）。
            settings.profiles
                .filter { it.installed || it.id == ALPINE_PROFILE_ID }
                .forEach { profile ->
                TerminalInstanceRow(
                    profile = profile,
                    isDefault = profile.id == settings.defaultProfileId,
                    onClick = { onSelect(profile.id) },
                )
            }
            // 未安装：给下载入口，仍留在同一张卡片内，不再分两处。
            pending.forEach { distribution ->
                TerminalDownloadRow(
                    distribution = distribution,
                    busy = busyId == distribution.id,
                    busyPhase = busyPhase,
                    disabled = busyId != null,
                    onInstall = { onInstall(distribution) },
                )
            }
        }
    }
}

@Composable
private fun TerminalDownloadRow(
    distribution: TerminalDistribution,
    busy: Boolean,
    busyPhase: String,
    disabled: Boolean,
    onInstall: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(distribution.name, style = MaterialTheme.typography.bodyMedium)
            val size = resourceSize(distribution.downloadBytes)
            val detail = buildString {
                append(distribution.id)
                append(" · ")
                append(if (busy) busyPhase else "未安装 · $size")
            }
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (distribution.notice.isNotBlank()) {
                Text(
                    distribution.notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            FilledTonalButton(onClick = onInstall, enabled = !disabled) {
                Text("下载")
            }
        }
    }
}

@Composable
private fun TerminalInstanceRow(profile: TerminalProfile, isDefault: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (isDefault) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                profile.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Normal,
            )
            val detail = buildString {
                append(profile.distributionId ?: "custom")
                when {
                    profile.installed -> append(" · 已安装")
                    // 内置环境：rootfs 随 APK 打包，首次进终端时由 AlpineRuntime 解包。
                    profile.id == ALPINE_PROFILE_ID -> append(" · 内置 · 首次使用自动解包")
                    else -> append(" · 未安装")
                }
                if (isDefault) append(" · 默认")
            }
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isDefault) {
            Text("默认", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun HubResourceCard(entry: HubEntry, state: HubState, busy: Boolean, ubuntuInstalled: Boolean, onDetails: () -> Unit, onDownload: () -> Unit) {
    OutlinedCard(shape = RoundedCornerShape(18.dp), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (entry.ready) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(stringResource(when { entry.bundled -> R.string.hub_bundled; entry.inUse -> R.string.hub_in_use; entry.updateAvailable -> R.string.hub_update_available; entry.ready -> R.string.hub_ready; entry.stored -> R.string.hub_incomplete; else -> R.string.hub_unprepared }), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (entry.bytes > 0) Text(resourceSize(entry.bytes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                entry.model?.let { Text("${it.driver.type} · ${it.languages.joinToString(" / ")}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (entry.id == OfflineResources.UBUNTU && ubuntuInstalled) Text(stringResource(R.string.hub_environment_installed), style = MaterialTheme.typography.labelMedium)
            }
            if (state.active != null && state.transferId == entry.id) HubTransferProgress(state)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDetails) { Text(stringResource(R.string.hub_details)) }
                if ((!entry.ready || entry.updateAvailable) && entry.downloadable) FilledTonalButton(onClick = onDownload, enabled = !busy && !entry.inUse) { Text(stringResource(if (entry.updateAvailable) R.string.hub_update_resource else R.string.offline_resources_download)) }
            }
        }
    }
}
