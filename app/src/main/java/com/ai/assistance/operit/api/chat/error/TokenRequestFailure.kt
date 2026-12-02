package com.ai.assistance.operit.api.chat.error

/** 持久化错误只保留分类证据与有界说明，HTTP 状态和本地编号分列。 */
internal data class TokenRequestFailure(
    val domain: String,
    val code: String?,
    val type: String,
    val message: String,
    val httpStatus: Int?,
) {
    companion object {
        fun from(error: Throwable): TokenRequestFailure {
            val chain = RequestFailure.causeChain(error)
            val http = chain.filterIsInstance<HttpStatusCodeException>().firstOrNull()
            if (http != null) {
                val source = chain.first { it is HttpStatusCodeException }
                return TokenRequestFailure("HTTP", null, "http_status_error", clean(source.message.orEmpty()), http.statusCode)
            }
            val description = requireNotNull(RequestFailure.describe(error))
            val provider = description.providerError
            val reason = description.reason
            val message = listOfNotNull(reason?.explanation, description.detail)
                .distinct().joinToString("\n")
            return TokenRequestFailure(
                domain = description.domain.name,
                code = reason?.code?.toString() ?: provider?.providerCode,
                type = reason?.type ?: provider?.providerType ?: description.cause.javaClass.simpleName,
                message = clean(message),
                httpStatus = description.requestContext?.httpStatus,
            )
        }

        private val bearer = Regex("""(?i)\bbearer\s+[^\s"',;}]+""")
        private val credentials = Regex("""(?i)(["']?(?:api[_-]?key|access[_-]?token|authorization|password|secret)["']?\s*[:=]\s*)["']?[^\s"',;}]+["']?""")
        private val apiKey = Regex("""\bsk-[A-Za-z0-9_-]+""")
        private val url = Regex("""https?://[^\s"'<>]+""")

        private fun clean(value: String): String = value
            .replace(bearer, "Bearer [omitted]")
            .replace(credentials) { it.groupValues[1] + "[omitted]" }
            .replace(apiKey, "[omitted]")
            .replace(url, "[URL omitted]")
            .take(2000)
    }
}
