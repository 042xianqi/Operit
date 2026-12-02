package com.ai.assistance.operit.util

import androidx.annotation.Keep
import java.io.File
import java.security.MessageDigest

/** 安装器通过 Java 桥调用，直接按原始字节核对 Git blob，避免正文读取截断或编码变化。 */
@Keep
object SandboxPackageInstallerFiles {
    @JvmStatic
    fun verifyGitBlob(path: String, expectedSize: Long, expectedSha: String) {
        require(expectedSize >= 0 && expectedSha.matches(Regex("[0-9a-f]{40}"))) { "Invalid Git blob metadata: $path" }
        val file = File(path)
        check(file.isFile && file.length() == expectedSize) {
            "Downloaded size mismatch: $path; expected $expectedSize, actual ${file.length()}"
        }
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob $expectedSize\u0000".toByteArray(Charsets.UTF_8))
        var total = 0L
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                total += count
            }
        }
        val actual = digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        check(total == expectedSize && actual == expectedSha) { "Downloaded content mismatch: $path" }
    }
}
