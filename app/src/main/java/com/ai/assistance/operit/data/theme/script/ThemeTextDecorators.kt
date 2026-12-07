package com.ai.assistance.operit.data.theme.script

import com.ai.assistance.operit.data.theme.script.authoring.ThemeContractException
import com.ai.assistance.operit.data.theme.script.authoring.ThemeJsonDocument
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceSchema
import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import java.util.TreeSet
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal enum class MessageTextType(val id: String) { User("userMessage"), Ai("aiMessage") }

@Serializable
internal data class ThemeTextDecoratorStyle(
    val color: String? = null,
    val family: String? = null,
    val scale: Float? = null,
    val weight: Int? = null,
    val fontStyle: String? = null,
    val letterSpacing: Float? = null,
    val stroke: ThemeTextStroke? = null,
) {
    fun over(lower: ThemeTextDecoratorStyle) = ThemeTextDecoratorStyle(
        color = color ?: lower.color,
        family = family ?: lower.family,
        scale = scale ?: lower.scale,
        weight = weight ?: lower.weight,
        fontStyle = fontStyle ?: lower.fontStyle,
        letterSpacing = letterSpacing ?: lower.letterSpacing,
        stroke = stroke ?: lower.stroke,
    )
}

internal data class DecorationTextRange(val start: Int, val end: Int)

internal data class MessageTextBlock(
    val text: String,
    val emphasis: List<DecorationTextRange> = emptyList(),
    val protected: List<DecorationTextRange> = emptyList(),
)

internal data class MessageTextDecoration(val start: Int, val end: Int, val style: ThemeTextDecoratorStyle)

/** 每次主题求值产生一套规则。缓存只保存短正文块和合并后的范围，随主题一起释放。 */
internal class ThemeTextDecorators private constructor(private val byType: Map<MessageTextType, List<Rule>>) {
    private data class Rule(val priority: Int, val order: Int, val pattern: Pattern?, val style: ThemeTextDecoratorStyle)
    private data class CacheKey(val type: MessageTextType, val block: MessageTextBlock)
    private data class Event(val offset: Int, val hit: Int, val start: Boolean)

    private val cache = LinkedHashMap<CacheKey, List<MessageTextDecoration>>(16, 0.75f, true)
    private var cacheCost = 0

    fun hasRules(type: MessageTextType): Boolean = type in byType
    fun cached(type: MessageTextType, block: MessageTextBlock): List<MessageTextDecoration>? =
        synchronized(cache) { cache[CacheKey(type, block)] }

    fun match(
        type: MessageTextType,
        block: MessageTextBlock,
        checkActive: () -> Unit = {},
    ): List<MessageTextDecoration> {
        val rules = byType[type] ?: return emptyList()
        if (block.text.isEmpty() || block.text.length > MAX_BLOCK_CHARS) return emptyList()
        val key = CacheKey(type, block)
        synchronized(cache) { cache[key] }?.let { return it }
        val hits = ArrayList<MessageTextDecoration>()
        for (rule in rules) {
            checkActive()
            if (hits.size >= MAX_HITS) break
            val pattern = rule.pattern
            if (pattern == null) {
                for (range in block.emphasis) {
                    if (hits.size >= MAX_HITS) break
                    hits.add(MessageTextDecoration(range.start, range.end, rule.style))
                }
            } else {
                val matcher = pattern.matcher(block.text)
                var searches = 0
                while (hits.size < MAX_HITS && searches++ < MAX_SEARCHES_PER_RULE) {
                    checkActive()
                    if (!matcher.find()) break
                    val start = matcher.start()
                    val end = matcher.end()
                    if (start < end && block.text.isCodePointBoundary(start) && block.text.isCodePointBoundary(end)) {
                        hits.add(MessageTextDecoration(start, end, rule.style))
                    }
                }
            }
        }
        checkActive()
        val result = merge(hits, block.protected)
        synchronized(cache) {
            cache[key]?.let { return it }
            cache[key] = result
            cacheCost += cost(key, result)
            val entries = cache.entries.iterator()
            while (cache.size > MAX_CACHE_ENTRIES || cacheCost > MAX_CACHE_COST) {
                val entry = entries.next()
                cacheCost -= cost(entry.key, entry.value)
                entries.remove()
            }
        }
        return result
    }

    private fun cost(key: CacheKey, ranges: List<MessageTextDecoration>): Int =
        key.block.text.length + (key.block.emphasis.size + key.block.protected.size) * 8 + ranges.size * 24

    private fun merge(hits: List<MessageTextDecoration>, protected: List<DecorationTextRange>): List<MessageTextDecoration> {
        if (hits.isEmpty()) return emptyList()
        val events = ArrayList<Event>(2 * (hits.size + protected.size))
        hits.forEachIndexed { index, range ->
            events.add(Event(range.start, index, true))
            events.add(Event(range.end, index, false))
        }
        protected.forEach { range ->
            events.add(Event(range.start, -1, true))
            events.add(Event(range.end, -1, false))
        }
        events.sortBy { it.offset }
        val active = TreeSet<Int>()
        val result = ArrayList<MessageTextDecoration>()
        var blocked = 0
        var previous = events.first().offset
        for ((offset, index, starts) in events) {
            if (offset > previous && blocked == 0 && active.isNotEmpty()) {
                // 命中按优先级从高到低收集。倒序合并时，高优先级只覆盖自身声明的属性。
                val descending = active.descendingIterator()
                var style = hits[descending.next()].style
                while (descending.hasNext()) style = hits[descending.next()].style.over(style)
                val former = result.lastOrNull()
                if (former?.end == previous && former.style == style) {
                    result[result.lastIndex] = former.copy(end = offset)
                } else {
                    result.add(MessageTextDecoration(previous, offset, style))
                }
            }
            previous = offset
            if (index < 0) blocked += if (starts) 1 else -1
            else if (starts) active.add(index) else active.remove(index)
        }
        return result
    }

    companion object {
        val Empty = ThemeTextDecorators(emptyMap())
        const val MAX_RULES = 24
        const val MAX_BLOCK_CHARS = 8192
        private const val MAX_PATTERN_CHARS = 384
        private const val MAX_REGEX_EXPANSION = 32_768
        private const val MAX_REGEX_PROGRAM = 512
        private const val MAX_SEARCHES_PER_RULE = 128
        private const val MAX_HITS = 256
        private const val MAX_CACHE_ENTRIES = 96
        private const val MAX_CACHE_COST = 131_072
        private val nameFormat = Regex("[A-Za-z][A-Za-z0-9_-]{0,63}")
        // Android 的 ICU 要求把这里作为字面量的右花括号显式转义。
        private val countedRepeat = Regex("""\\[\s\S]|\{([0-9]+)(?:,([0-9]*))?\}""")

        @OptIn(ExperimentalSerializationApi::class)
        fun decode(text: String, assets: Map<String, String>): ThemeTextDecorators {
            ThemeResourceLimit.ResultBytes.check(text.toByteArray(Charsets.UTF_8).size.toLong())
            val rules = ThemeJsonDocument.parse(text).requireRoot() as? JsonArray
                ?: throw ThemeContractException(emptyList(), "Expected an array of text decorators")
            ensure(emptyList(), rules.size <= MAX_RULES, "At most $MAX_RULES text decorators are allowed")
            if (rules.isEmpty()) return Empty
            val names = HashSet<String>()
            val compiled = rules.mapIndexed { index, element ->
                val at = listOf(index.toString())
                val rule = element as? JsonObject ?: throw ThemeContractException(at, "Expected a rule object")
                val name = string(rule["name"], at + "name")
                ensure(at + "name", nameFormat.matches(name), "Expected a rule name matching [A-Za-z][A-Za-z0-9_-]{0,63}")
                ensure(at + "name", names.add(name), "Duplicate text decorator '$name'")
                val path = listOf(name)
                ensureKeys(rule, setOf("name", "type", "match", "style", "priority"), path)
                val typeId = string(rule["type"], path + "type")
                val type = MessageTextType.entries.firstOrNull { it.id == typeId }
                    ?: throw ThemeContractException(path + "type", "Expected userMessage or aiMessage")
                val pattern = compileMatch(rule["match"], path + "match")
                val stylePath = path + "style"
                val style = rule["style"] as? JsonObject
                    ?: throw ThemeContractException(stylePath, "Expected a text style object")
                ensure(stylePath, style.values.any { it != JsonNull }, "Declare at least one style field")
                ThemeSourceSchema.check(style, ThemeTextDecoratorStyle.serializer().descriptor, assets, stylePath)
                val priority = rule["priority"]?.let { value ->
                    (value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                        ?: throw ThemeContractException(path + "priority", "Expected a 32-bit integer")
                } ?: 0
                type to Rule(priority, index, pattern, ThemeScriptContract.json.decodeFromJsonElement(ThemeTextDecoratorStyle.serializer(), style))
            }
            return ThemeTextDecorators(compiled.groupBy({ it.first }, { it.second }).mapValues { (_, values) ->
                values.sortedWith(compareByDescending<Rule> { it.priority }.thenByDescending { it.order })
            })
        }

        private fun compileMatch(element: JsonElement?, path: List<String>): Pattern? {
            val match = element as? JsonObject ?: throw ThemeContractException(path, "Expected a RegExp or a Markdown selector")
            if ("markdown" in match) {
                ensureKeys(match, setOf("markdown"), path)
                ensure(path + "markdown", string(match["markdown"], path + "markdown") == "emphasis", "Expected emphasis")
                return null
            }
            ensureKeys(match, setOf("source", "flags"), path)
            val source = string(match["source"], path + "source")
            val flags = string(match["flags"], path + "flags")
            ensure(path, source.length <= MAX_PATTERN_CHARS, "RegExp source permits at most $MAX_PATTERN_CHARS characters")
            ensure(path, flags.all { it in "gimsu" } && flags.toSet().size == flags.length, "Supported RegExp flags: g, i, m, s, u")
            // RE2/J 在报告指令数之前会展开计数重复，先限制源码中的展开规模。
            var expansion = source.length.coerceAtLeast(1).toLong()
            for (repeat in countedRepeat.findAll(source)) {
                val first = repeat.groups[1] ?: continue
                val count = repeat.groupValues[2].ifEmpty { first.value }.toIntOrNull()
                ensure(path, count != null, "RegExp exceeds the counted repetition budget")
                expansion *= requireNotNull(count).coerceAtLeast(1).toLong()
                ensure(path, expansion <= MAX_REGEX_EXPANSION, "RegExp exceeds the counted repetition budget")
            }
            var options = 0
            if ('i' in flags) options = options or Pattern.CASE_INSENSITIVE
            if ('m' in flags) options = options or Pattern.MULTILINE
            if ('s' in flags) options = options or Pattern.DOTALL
            val pattern = try {
                Pattern.compile(source, options)
            } catch (error: PatternSyntaxException) {
                throw ThemeContractException(path, "Unsupported RE2 expression: ${error.description}")
            }
            ensure(path, pattern.programSize() <= MAX_REGEX_PROGRAM, "RegExp exceeds the $MAX_REGEX_PROGRAM instruction budget")
            return pattern
        }

        private fun ensureKeys(value: JsonObject, keys: Set<String>, path: List<String>) {
            val unknown = value.keys.firstOrNull { it !in keys } ?: return
            throw ThemeContractException(path + unknown, "Unknown field '$unknown'")
        }

        private fun string(value: JsonElement?, path: List<String>): String =
            (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw ThemeContractException(path, "Expected a string")

        private fun ensure(path: List<String>, condition: Boolean, message: String) {
            if (!condition) throw ThemeContractException(path, message)
        }
    }
}

private fun String.isCodePointBoundary(index: Int): Boolean =
    index == 0 || index == length || !(this[index - 1].isHighSurrogate() && this[index].isLowSurrogate())
