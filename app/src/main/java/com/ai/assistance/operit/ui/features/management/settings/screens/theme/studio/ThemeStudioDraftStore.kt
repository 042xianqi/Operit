package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundleStore
import com.ai.assistance.operit.data.theme.script.ThemeResourceLimit
import com.ai.assistance.operit.data.theme.script.ThemeScriptContract
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
internal data class ThemeStudioSourceBuffer(val canonical: String, val text: String, val pending: Boolean = false)

internal data class ThemeStudioDraft(
    val bundle: ThemeScriptBundle,
    val sourceFile: String = "theme.json",
    val sources: Map<String, ThemeStudioSourceBuffer> = emptyMap(),
)

/** 本机草稿保存原文和已同步工程，源码尚未完成时也能恢复；公开主题包仍只接收已同步工程。 */
internal object ThemeStudioDraftStore {
    @Serializable
    private data class Sources(val version: Int = 1, val file: String, val buffers: Map<String, ThemeStudioSourceBuffer>)

    private const val PROJECT = "project.zip"
    private const val SOURCES = "sources.json"
    private val json = ThemeScriptContract.json

    fun write(file: File, draft: ThemeStudioDraft) {
        val directory = requireNotNull(file.parentFile)
        require(directory.isDirectory || directory.mkdirs()) { "Cannot create theme draft storage" }
        val sources = Sources(file = draft.sourceFile, buffers = draft.sources)
        validateFiles(draft.bundle, sources)
        val bytes = json.encodeToString(sources).toByteArray(Charsets.UTF_8)
        ThemeResourceLimit.BundleBytes.check(bytes.size.toLong(), resource = SOURCES)
        val project = ThemeScriptBundleStore.create(directory, draft.bundle)
        try {
            val temporary = File.createTempFile("studio-draft-", ".zip", directory)
            try {
                ZipOutputStream(temporary.outputStream()).use { output ->
                    output.putNextEntry(ZipEntry(PROJECT))
                    project.inputStream().use { it.copyTo(output) }
                    output.closeEntry()
                    output.putNextEntry(ZipEntry(SOURCES))
                    output.write(bytes)
                    output.closeEntry()
                }
                // 两份内容在同一次替换中落盘，写入失败时保留之前完整的草稿。
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally { temporary.delete() }
        } finally { project.delete() }
    }

    fun read(file: File): ThemeStudioDraft = ZipFile(file).use { zip ->
        val metadata = zip.getEntry(SOURCES)
        // 旧版草稿本身是完整工程 ZIP，按明确的文件结构读取旧格式。
        if (metadata == null) return@use ThemeStudioDraft(ThemeScriptBundleStore.read(file))
        val entries = zip.entries().toList()
        require(entries.size == 2 && entries.map { it.name }.toSet() == setOf(PROJECT, SOURCES) && entries.none { it.isDirectory }) {
            "Invalid theme draft entries"
        }
        val sourceBytes = zip.getInputStream(metadata).use {
            ThemeScriptBundleStore.readLimited(it, ThemeScriptContract.MAX_BUNDLE_BYTES, ThemeResourceLimit.BundleBytes,
                knownSize = metadata.size.takeIf { size -> size >= 0L }, resource = SOURCES)
        }
        val sources = json.decodeFromString(Sources.serializer(), Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(sourceBytes)).toString())
        require(sources.version == 1) { "Unsupported theme draft version" }
        val project = File.createTempFile("studio-project-", ".zip", requireNotNull(file.parentFile))
        try {
            val entry = requireNotNull(zip.getEntry(PROJECT))
            val bytes = zip.getInputStream(entry).use {
                ThemeScriptBundleStore.readLimited(it, ThemeResourceLimit.ArchiveBytes.maximum.toInt(), ThemeResourceLimit.ArchiveBytes,
                    knownSize = entry.size.takeIf { size -> size >= 0L }, resource = PROJECT)
            }
            project.writeBytes(bytes)
            val bundle = ThemeScriptBundleStore.read(project)
            validateFiles(bundle, sources)
            ThemeStudioDraft(bundle, sources.file, sources.buffers)
        } finally { project.delete() }
    }

    private fun validateFiles(bundle: ThemeScriptBundle, sources: Sources) {
        val files = setOf("theme.json", "manifest.json", bundle.manifest.entry)
        require(sources.file in files && sources.buffers.keys.all { it in files }) { "Invalid theme draft source file" }
    }
}