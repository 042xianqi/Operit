package com.ai.assistance.operit.data.theme.script

import com.ai.assistance.operit.data.theme.script.authoring.ThemeContractException
import com.ai.assistance.operit.data.theme.script.authoring.ThemeJsonDocument
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceSchema
import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import java.util.BitSet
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
    val colorGradient: ThemeGradient? = null,
    val family: String? = null,
    val scale: Float? = null,
    val weight: Int? = null,
    val fontStyle: String? = null,
    val letterSpacing: Float? = null,
    val stroke: ThemeTextStroke? = null,
    val backgroundColor: String? = null,
    val underline: Boolean? = null,
    val strikethrough: Boolean? = null,
) {
    fun over(lower: ThemeTextDecoratorStyle) = ThemeTextDecoratorStyle(
        color = if (colorGradient == null) color ?: lower.color else null,
        colorGradient = if (color == null) colorGradient ?: lower.colorGradient else null,
        family = family ?: lower.family,
        scale = scale ?: lower.scale,
        weight = weight ?: lower.weight,
        fontStyle = fontStyle ?: lower.fontStyle,
        letterSpacing = letterSpacing ?: lower.letterSpacing,
        stroke = stroke ?: lower.stroke,
        backgroundColor = backgroundColor ?: lower.backgroundColor,
        underline = underline ?: lower.underline,
        strikethrough = strikethrough ?: lower.strikethrough,
    )
}

internal data class DecorationTextRange(val start: Int, val end: Int)

internal enum class MarkdownTextKind(val id: String) {
    Paragraph("paragraph"),
    Heading("heading"),
    Blockquote("blockquote"),
    ListItem("listItem"),
    DefinitionTerm("definitionTerm"),
    DefinitionDescription("definitionDescription"),
    Footnote("footnote"),
    Emphasis("emphasis"),
    Strong("strong"),
    Underline("underline"),
    Strikethrough("strikethrough"),
    Highlight("highlight"),
    Subscript("subscript"),
    Superscript("superscript"),
    Link("link"),
}

internal data class MessageTextBlock(
    val text: String,
    val markdown: Map<MarkdownTextKind, List<DecorationTextRange>> = emptyMap(),
    val protected: List<DecorationTextRange> = emptyList(),
    val headingLevel: Int? = null,
)

internal data class MessageTextDecoration(
    val start: Int,
    val end: Int,
    val style: ThemeTextDecoratorStyle,
    val gradientMatch: Int? = null,
)

/** 每次主题求值产生一套规则。缓存只保存短正文块和合并后的范围，随主题一起释放。 */
internal class ThemeTextDecorators private constructor(private val byType: Map<MessageTextType, List<Rule>>) {
    private data class MarkdownSelector(val kind: MarkdownTextKind, val level: Int? = null)
    private sealed interface Match {
        data class Expression(val pattern: Pattern) : Match
        data class Markdown(val selectors: List<MarkdownSelector>, val requireAll: Boolean) : Match
    }

    private data class Rule(val priority: Int, val order: Int, val match: Match, val style: ThemeTextDecoratorStyle)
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
        val markdownMasks = mutableMapOf<MarkdownTextKind, BitSet>()
        for (rule in rules) {
            checkActive()
            if (hits.size >= MAX_HITS) break
            when (val match = rule.match) {
                is Match.Markdown -> {
                    val mask = matchMarkdown(match, block, markdownMasks, checkActive)
                    var start = mask.nextSetBit(0)
                    while (start >= 0 && hits.size < MAX_HITS) {
                        val end = mask.nextClearBit(start)
                        hits.add(MessageTextDecoration(start, end, rule.style))
                        start = mask.nextSetBit(end)
                    }
                }
                is Match.Expression -> {
                    val matcher = match.pattern.matcher(block.text)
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

    /** 每个 UTF-16 位置只计入一次；其它规则可以复用同一语义的范围。 */
    private fun matchMarkdown(
        match: Match.Markdown,
        block: MessageTextBlock,
        masks: MutableMap<MarkdownTextKind, BitSet>,
        checkActive: () -> Unit,
    ): BitSet {
        val result = BitSet(block.text.length)
        if (match.requireAll) result.set(0, block.text.length)
        for (selector in match.selectors) {
            checkActive()
            if (selector.level != null && selector.level != block.headingLevel) {
                if (match.requireAll) result.clear()
            } else {
                val mask = masks.getOrPut(selector.kind) {
                    BitSet(block.text.length).apply {
                        for ((start, end) in block.markdown[selector.kind].orEmpty()) set(start, end)
                    }
                }
                if (match.requireAll) result.and(mask) else result.or(mask)
            }
            if (match.requireAll && result.isEmpty) break
        }
        return result
    }

    private fun cost(key: CacheKey, ranges: List<MessageTextDecoration>): Int =
        key.block.text.length + (key.block.markdown.values.sumOf { it.size } + key.block.protected.size) * 8 +
            key.block.markdown.size * 16 + ranges.size * 24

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
                // 记住实际贡献前景的那次命中，非前景样式的边界不能截断渐变。
                val gradientMatch = if (style.colorGradient != null) {
                    active.first { hits[it].style.color != null || hits[it].style.colorGradient != null }
                } else null
                val former = result.lastOrNull()
                if (former?.end == previous && former.style == style && former.gradientMatch == gradientMatch) {
                    result[result.lastIndex] = former.copy(end = offset)
                } else {
                    result.add(MessageTextDecoration(previous, offset, style, gradientMatch))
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
        private const val MAX_MARKDOWN_SELECTORS = 24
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
                val match = compileMatch(rule["match"], path + "match")
                val stylePath = path + "style"
                val style = rule["style"] as? JsonObject
                    ?: throw ThemeContractException(stylePath, "Expected a text style object")
                ensure(stylePath, style.values.any { it != JsonNull }, "Declare at least one style field")
                ThemeSourceSchema.check(style, ThemeTextDecoratorStyle.serializer().descriptor, assets, stylePath)
                val priority = rule["priority"]?.let { value ->
                    (value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                        ?: throw ThemeContractException(path + "priority", "Expected a 32-bit integer")
                } ?: 0
                val decodedStyle = ThemeScriptContract.json.decodeFromJsonElement(ThemeTextDecoratorStyle.serializer(), style)
                val gradientPath = stylePath + "colorGradient"
                ensure(gradientPath, decodedStyle.color == null || decodedStyle.colorGradient == null, "color and colorGradient are mutually exclusive")
                decodedStyle.colorGradient?.let { ThemeScriptContract.validateGradient(it, gradientPath) }
                type to Rule(priority, index, match, decodedStyle)
            }
            return ThemeTextDecorators(compiled.groupBy({ it.first }, { it.second }).mapValues { (_, values) ->
                values.sortedWith(compareByDescending<Rule> { it.priority }.thenByDescending { it.order })
            })
        }

        private fun compileMatch(element: JsonElement?, path: List<String>): Match {
            val match = element as? JsonObject ?: throw ThemeContractException(path, "Expected a RegExp or a Markdown selector")
            val combination = when {
                "anyOf" in match -> "anyOf"
                "allOf" in match -> "allOf"
                else -> null
            }
            if (combination != null) {
                ensureKeys(match, setOf(combination), path)
                val listPath = path + combination
                val selectors = match[combination] as? JsonArray
                    ?: throw ThemeContractException(listPath, "Expected an array of Markdown selectors")
                ensure(listPath, selectors.size in 1..MAX_MARKDOWN_SELECTORS, "Expected 1 to $MAX_MARKDOWN_SELECTORS Markdown selectors")
                val compiled = selectors.mapIndexed { index, selector -> compileSelector(selector, listPath + index.toString()) }
                return Match.Markdown(compiled.distinct(), requireAll = combination == "allOf")
            }
            if ("markdown" in match) return Match.Markdown(listOf(compileSelector(match, path)), requireAll = false)
            return Match.Expression(compileExpression(match, path))
        }

        private fun compileSelector(element: JsonElement?, path: List<String>): MarkdownSelector {
            val selector = element as? JsonObject ?: throw ThemeContractException(path, "Expected a Markdown selector object")
            val name = string(selector["markdown"], path + "markdown")
            val kind = MarkdownTextKind.entries.firstOrNull { it.id == name }
                ?: throw ThemeContractException(path + "markdown", "Unknown Markdown selector '$name'")
            ensureKeys(selector, if (kind == MarkdownTextKind.Heading) setOf("markdown", "level") else setOf("markdown"), path)
            val level = selector["level"]?.let { value ->
                (value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it in 1..6 }
                    ?: throw ThemeContractException(path + "level", "Expected an integer heading level from 1 to 6")
            }
            return MarkdownSelector(kind, level)
        }

        private fun compileExpression(match: JsonObject, path: List<String>): Pattern {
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
