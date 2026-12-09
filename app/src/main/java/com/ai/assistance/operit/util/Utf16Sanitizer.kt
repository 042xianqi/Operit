package com.ai.assistance.operit.util

/**
 * UTF-16 安全清洗，对齐 Operit2 `Utf16Text.sanitizeUtf16`。
 *
 * 为什么需要：流式输出会把字符串在任意位置切断，可能把一个代理对（surrogate pair）
 * 劈成两半。孤立代理在 Compose 文本测量里会被当作未知字符，表现为"豆腐块"或测量宽度异常。
 *
 * 策略：孤立的高代理或低代理替换为 U+FFFD（REPLACEMENT CHARACTER），不删除，
 * 以免长度语义变化过大。
 */
object Utf16Sanitizer {

    private const val REPLACEMENT: Char = '\uFFFD'

    /** 返回清洗后的字符串；无孤立代理时原样返回同一实例，避免多余分配。 */
    fun sanitize(input: String?): String {
        if (input.isNullOrEmpty()) return input ?: ""
        var needsFix = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < input.length && Character.isLowSurrogate(input[i + 1])) {
                    i += 2
                    continue
                }
                needsFix = true
                break
            }
            if (Character.isLowSurrogate(c)) {
                needsFix = true
                break
            }
            i++
        }
        if (!needsFix) return input

        val sb = StringBuilder(input.length)
        i = 0
        while (i < input.length) {
            val c = input[i]
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < input.length && Character.isLowSurrogate(input[i + 1])) {
                    sb.append(c).append(input[i + 1])
                    i += 2
                } else {
                    sb.append(REPLACEMENT)
                    i++
                }
                continue
            }
            if (Character.isLowSurrogate(c)) {
                sb.append(REPLACEMENT)
                i++
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }
}

/** 便捷扩展：`text.sanitizeUtf16()`。 */
fun String.sanitizeUtf16(): String = Utf16Sanitizer.sanitize(this)