package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.google.gson.JsonParser
import org.eclipse.tm4e.core.internal.oniguruma.OnigRegExp
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class TextMateJavascriptGrammarTest {
    private lateinit var resources: TextMateTestResources
    private val languages = listOf("javascript", "jsx", "typescript", "tsx")

    @Before fun prepare() { resources = TextMateTestResources() }
    @After fun release() { resources.close() }

    @Test fun declarationEndPatternsCompileWithTheRuntimeRegexEngine() {
        for (language in languages) {
            val repository = checkNotNull(javaClass.getResourceAsStream("/grammars/$language.json"))
                .bufferedReader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
                .getAsJsonObject("repository")
            val declarations = repository.getAsJsonObject("var-expr").getAsJsonArray("patterns")
            val endings = listOf(
                repository.getAsJsonObject("import-declaration").get("end").asString,
                declarations[1].asJsonObject.get("end").asString,
                declarations[2].asJsonObject.get("end").asString,
            )
            // 引擎会延迟编译结束规则；仅加载语法不足以发现后向断言不兼容。
            for (ending in endings) OnigRegExp.validate(ending, false)
        }
    }

    @Test fun constDeclarationsEndBeforeFollowingFunctionBodies() {
        val text = "const greeting = \"你好👋\";\nfunction read() {\n    return 42;\n}\n"
        for (language in languages) {
            val result = highlight(language, text)
            assertEquals(language, EditorTokenKind.STRING, result.kindAt(text.indexOf("你好")))
            assertEquals(language, EditorTokenKind.KEYWORD, result.kindAt(text.indexOf("function")))
            assertEquals(language, EditorTokenKind.KEYWORD, result.kindAt(text.indexOf("return")))
            assertEquals(language, EditorTokenKind.NUMBER, result.kindAt(text.indexOf("42")))
        }
    }

    @Test fun importsAndResourceDeclarationsDoNotSwallowFollowingStatements() {
        for (language in languages) {
            for (declaration in listOf(
                "import value from 'module';",
                "using resource = acquire();",
                "await using resource = acquire();",
            )) {
                val text = "$declaration\nfunction read() {\n    return 42;\n}"
                val result = highlight(language, text)
                assertEquals("$language: $declaration", EditorTokenKind.NUMBER, result.kindAt(text.indexOf("42")))
            }
        }
    }

    private fun highlight(language: String, text: String): HighlightSnapshot = checkNotNull(
        EditorTextMateHighlighter.highlight(
            EditorTextSnapshot(EditorLineIndex.fromText(text), 0, Any()), resources.rules(language),
        ),
    )
}
