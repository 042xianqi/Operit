package com.ai.assistance.operit.core.tools.packTool.runtime

import java.io.File

internal class ToolPkgMainScriptCache(
    private val maxChars: Int = 256 * 1024,
    private val maxEntries: Int = 16,
) {
    private data class Entry(
        val revision: Any,
        val file: File,
        val modifiedAt: Long,
        val size: Long,
        val script: String,
    )

    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private var chars = 0

    @Synchronized
    fun read(packageName: String, revision: Any, file: File, load: () -> String): String {
        val modifiedAt = file.lastModified()
        val size = file.length()
        val cached = entries[packageName]
        if (cached != null && cached.revision === revision && cached.file == file &&
            cached.modifiedAt == modifiedAt && cached.size == size
        ) {
            return cached.script
        }

        invalidate(packageName)
        val script = load()
        // 文件在读取期间被替换时，下一次按新版本重读。大入口只在本次调用中持有。
        if (script.length <= maxChars && file.lastModified() == modifiedAt && file.length() == size) {
            entries[packageName] = Entry(revision, file, modifiedAt, size, script)
            chars += script.length
            val iterator = entries.values.iterator()
            while (chars > maxChars || entries.size > maxEntries) {
                chars -= iterator.next().script.length
                iterator.remove()
            }
        }
        return script
    }

    @Synchronized
    fun invalidate(packageName: String) {
        entries.remove(packageName)?.let { chars -= it.script.length }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        chars = 0
    }
}
