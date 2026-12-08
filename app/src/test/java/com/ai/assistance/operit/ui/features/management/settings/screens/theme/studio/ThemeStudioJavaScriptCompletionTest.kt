package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItem
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItemKind
import org.junit.Assert.*
import org.junit.Test

class ThemeStudioJavaScriptCompletionTest {
    private val provider = ThemeStudioCompletionProvider("assets/main.js", emptyMap())

    private fun items(marked: String): List<CompletionItem> {
        val position = marked.indexOf('|')
        require(position >= 0)
        return provider.getCompletionItems(marked.removeRange(position, position + 1), position)
    }

    @Test fun completeKeywordNeverOffersItselfOrSingleCharacterMatchesAtAnyCursorPosition() {
        for (position in 0..5) {
            val candidates = provider.getCompletionItems("const", position)
            assertTrue("cursor=$position", candidates.none { it.label in setOf("const", "case", "catch", "class") })
        }
        assertEquals(listOf("const"), items("cons|").map { it.label })
        assertTrue(items("ons|").none { it.label == "const" })
    }

    @Test fun completeIdentifierFiltersByBothSidesOfTheCursor() {
        assertEquals(listOf("widthDp", "widthSizeClass"), items("context.viewport.w|idth").map { it.label })
        assertTrue(items("context.viewport.w|rong").isEmpty())
        assertTrue(items("context.viewport.width|Dp").none { it.label == "widthDp" })
    }

    @Test fun everyJavascriptCandidateReplacesTheWholeTokenWithAnOriginalSourceGuard() {
        val source = "context.viewport.width"
        for (position in source.indexOf("width")..source.length) {
            val item = provider.getCompletionItems(source, position).first { it.label == "widthDp" }
            val edit = requireNotNull(item.edit)
            assertEquals(source, edit.source)
            assertEquals(source.indexOf("width"), edit.start)
            assertEquals(source.length, edit.end)
            assertEquals("context.viewport.widthDp", source.replaceRange(edit.start, edit.end, item.insertText))
            assertEquals(edit.start + item.insertText.length, edit.selectionStart)
            assertEquals(edit.selectionStart, edit.selectionEnd)
            assertTrue(edit.matches(source))
            assertFalse(edit.matches(source + " "))
        }
        for (item in items("co|")) assertNotNull(item.edit)
    }

    @Test fun commentsStringsTemplatesAndRegexpBodiesDoNotProduceCodeCompletions() {
        for (marked in listOf(
            "// context.viewport.wi|\nconst real = 1;",
            "/* context.viewport.wi| */",
            "'context.viewport.wi|'", "\"context.viewport.wi|\"",
            "`context.viewport.wi|`", "`\${context.viewport.wi|}`",
            "const expression = /context.viewport.wi|/g;",
            "const expression = /[a-z]context.viewport.wi|/;",
            "if (true) /context.viewport.wi|/.test('x');",
            "const expression = 1 + /context.viewport.wi|/;",
            "`outer \${`context.viewport.wi|`} end`",
            "'escaped\\' context.viewport.wi|", "/* context.viewport.wi|",
        )) assertTrue(marked, items(marked).isEmpty())
        assertEquals(listOf("const"), items("/* closed */ cons|").map { it.label })
        assertEquals(listOf("const"), items("// closed\ncons|").map { it.label })
    }

    @Test fun wordsInCommentsAndStringsNeverBecomeDeclarations() {
        val candidates = items("// const imaginary = 1;\nconst text = 'let imagined = 2'; ima|")
        assertTrue(candidates.none { it.label in setOf("imaginary", "imagined") })
    }

    @Test fun localVariablesFunctionsAndDefaultRestParametersAreAvailableWithinTheFunction() {
        assertTrue(items("function render(context, accent = '#fff', ...extras) { ac| }").any { it.label == "accent" })
        assertTrue(items("function render(context, accent = '#fff', ...extras) { ex| }").any { it.label == "extras" })
        assertTrue(items("function render(context) { let accent = 1, another = 2; an| }").any { it.label == "another" })
        val helper = items("hel|; function helper(value) { return value; }").single { it.label == "helper" }
        assertEquals(CompletionItemKind.FUNCTION, helper.kind)
    }

    @Test fun blockBindingsAndSiblingFunctionParametersDoNotEscapeTheirScopes() {
        assertTrue(items("function one(secret) { const hidden = 1; } function two() { se| }").none { it.label == "secret" })
        assertTrue(items("function one(secret) { const hidden = 1; } hi|").none { it.label == "hidden" })
        assertTrue(items("{ let blocked = 1; } blo|").none { it.label == "blocked" })
        assertTrue(items("before|; const beforeValue = 1;").none { it.label == "beforeValue" })
        assertTrue(items("const retained = 1; { ret| }").any { it.label == "retained" })
    }

    @Test fun varUsesFunctionScopeWhileLetUsesBlockScope() {
        assertTrue(items("function work() { { var retained = 1; } ret| }").any { it.label == "retained" })
        assertTrue(items("function work() { var hidden = 1; } hi|").none { it.label == "hidden" })
    }

    @Test fun arrowAndCatchParametersAreScopedToTheirOwnBodies() {
        assertTrue(items("const run = (accent, other = 1) => { ac| };").any { it.label == "accent" })
        assertTrue(items("const run = accent => ac|;").any { it.label == "accent" })
        assertTrue(items("const run = accent => accent; ac|").none { it.label == "accent" })
        assertTrue(items("const run = accent => accent\nac|").none { it.label == "accent" })
        assertTrue(items("try {} catch (failure) { fai| }").any { it.label == "failure" })
        assertTrue(items("try {} catch (failure) {} fai|").none { it.label == "failure" })
    }

    @Test fun arrowParametersRemainAvailableImmediatelyBeforeExpressionTerminators() {
        for (marked in listOf(
            "const run = accent => ac|;",
            "const first = accent => ac|, second = 1;",
            "accept(accent => ac|)",
            "const runs = [accent => ac|]",
            "const options = {run: accent => ac|}",
            "const run = accent => ac|",
        )) {
            val candidate = items(marked).single { it.label == "accent" }
            val edit = requireNotNull(candidate.edit)
            assertEquals(marked, "ac", edit.source.substring(edit.start, edit.end))
            assertEquals(marked, "accent", candidate.insertText)
        }
    }

    @Test fun arrowParametersDoNotEscapePastTerminatorsOrIntoANewStatement() {
        for (marked in listOf(
            "const run = accent => accent; ac|",
            "const runs = [accent => accent, ac|]",
            "accept(accent => accent); ac|",
            "const runs = [accent => accent]; ac|",
            "const options = {run: accent => accent}; ac|",
            "const run = accent => accent\nac|",
            "const run = accent => accent\r\nac|",
        )) assertTrue(marked, items(marked).none { it.label == "accent" })
        assertTrue(items("const outer = accent => inner => ac|;").any { it.label == "accent" })
    }

    @Test fun loopBindingsAreAvailableOnlyInTheirLoop() {
        assertTrue(items("for (let index = 0; index < 2; index++) { ind| }").any { it.label == "index" })
        assertTrue(items("for (let index = 0; index < 2; index++) {} ind|").none { it.label == "index" })
    }

    @Test fun knownStandardObjectsAndSimpleLiteralMembersHaveRealPrefixFiltering() {
        assertEquals(listOf("max"), items("Math.ma|").map { it.label })
        assertEquals(listOf("stringify"), items("JSON.str|").map { it.label })
        assertEquals(listOf("exports"), items("module.ex|").map { it.label })
        assertEquals(listOf("map"), items("const values = [1, 2]; values.ma|").map { it.label })
        assertEquals(listOf("trim"), items("const label = 'hello'; label.tr|").map { it.label })
        assertTrue(items("unknown.ma|").isEmpty())
        assertTrue(items("array.ma|").isEmpty())
        assertTrue(items("document.que|").isEmpty())
    }

    @Test fun literalObjectMembersDoNotIncludeNestedFieldsAndBuiltinsRespectShadowing() {
        assertEquals(listOf("primary", "nested"), items("const palette = {primary: '#fff', nested: {secret: 1}}; palette.|").map { it.label })
        assertEquals(listOf("custom"), items("const Math = {custom: 1}; Math.|").map { it.label })
        assertTrue(items("function work(Math) { Math.ma| }").isEmpty())
        assertTrue(items("{ Math.ma|; const Math = {}; }").isEmpty())
    }

    @Test fun themeContextMembersSupportRenderParameterNamesAliasesAndOptionalAccess() {
        assertEquals(listOf("widthDp", "widthSizeClass"), items("module.exports = {render(ctx) { return ctx.viewport.wi|; }};").map { it.label })
        assertEquals(listOf("widthDp", "widthSizeClass"), items("const viewport = context.viewport; viewport.wi|").map { it.label })
        assertEquals(listOf("widthDp", "widthSizeClass"), items("context?.viewport?.wi|").map { it.label })
        assertTrue(items("const context = {}; context.viewport.wi|").isEmpty())
        assertTrue(items("function helper(context) { context.viewport.wi| }").isEmpty())
        assertTrue(items("othercontext.viewport.wi|").isEmpty())
    }

    @Test fun offersDecoratorEntrySnippetsOnlyAtCommonJsExportPropertyPositions() {
        val entry = items("module.exports = { apiVersion: 1, mess| };").single { it.label == "message" }
        assertEquals("message: { textDecorators(context) { return []; } }", entry.insertText)
        val method = items("module.exports = { message: { textDec| } };").single { it.label == "textDecorators" }
        assertEquals("textDecorators(context) { return []; }", method.insertText)
        assertTrue(items("module.exports = { render() { const local = { mess| }; } };").none { it.label == "message" })
        assertTrue(items("module.exports = { message: {}, mess| };").none { it.label == "message" })
        assertTrue(items("module.exports = { message: { textDecorators() {}, textDec| } };").none { it.label == "textDecorators" })
        assertTrue(items("module.exports = { message: { textDec|: helper } };").none { it.label == "textDecorators" })
    }

    @Test fun decoratorFunctionAndArrowParametersExposeTheThemeContext() {
        for (source in listOf(
            "function textDecorators(ctx) { return ctx.mo|; }",
            "const textDecorators = ctx => ctx.mo|;",
            "module.exports = { message: { textDecorators(ctx) { return ctx.mo|; } } };",
        )) assertEquals(listOf("mode"), items(source).map { it.label })
    }

    @Test fun aliasesAndIncompleteSourceAreBoundedAndDoNotInventCallResultTypes() {
        assertTrue(items("const a = b; const b = a; a.|").isEmpty())
        assertTrue(items("const result = JSON.parse('{}'); result.|").isEmpty())
        assertTrue(items("function render(context) { context.viewport.wi|").any { it.label == "widthDp" })
        assertTrue(provider.getCompletionItems("const", -1).isEmpty())
        assertTrue(provider.getCompletionItems("const", 6).isEmpty())
    }

    @Test fun aliasesKeepTheirDeclarationScopeAndReassignmentMakesTheirTypeUnknown() {
        assertEquals(listOf("widthDp", "widthSizeClass"), items("const viewport = context.viewport; function work(context) { viewport.wi| }").map { it.label })
        assertEquals(listOf("widthDp", "widthSizeClass"), items("const viewport = context.viewport\nviewport.wi|").map { it.label })
        assertTrue(items("let values = []; values = 1; values.ma|").isEmpty())
        assertEquals(listOf("accent"), items("const palette = {accent: 1}; function f(palette) { palette = {}; } palette.a|").map { it.label })
        assertTrue(items("function render(context) { context = {}; context.viewport.wi| }").isEmpty())
        assertTrue(items("const values = 'hello'.split(''); values.tr|").isEmpty())
        assertTrue(items("const values = [] + ''; values.ma|").isEmpty())
        assertEquals(listOf("primary", "make"), items("const primary = '#fff'; const palette = {primary, make() { return 1; }}; palette.|").map { it.label })
    }

    @Test fun explicitMemberWritesInvalidateTheOriginalShapeAtThatPath() {
        assertTrue(items("const palette = {accent: []}; palette.accent = 42; palette.accent.ma|").isEmpty())
        assertTrue(items("const palette = {nested: {accent: []}}; palette.nested = {}; palette.nested.accent.ma|").isEmpty())
        assertTrue(items("const palette = {accent: []}; palette['accent'] = 42; palette.accent.ma|").isEmpty())
        assertTrue(items("const palette = {accent: []}; palette.accent += ''; palette.accent.ma|").isEmpty())
        assertTrue(items("const palette = {accent: []}; palette[key] = 42; palette.accent.ma|").isEmpty())
    }

    @Test fun memberWriteInvalidationRespectsBindingsSiblingPathsAndCursorPosition() {
        assertEquals(listOf("map"), items("const palette = {accent: [], other: []}; palette.other = 42; palette.accent.ma|").map { it.label })
        assertEquals(listOf("map"), items("const palette = {accent: []}; function work(palette) { palette.accent = 42; } palette.accent.ma|").map { it.label })
        assertEquals(listOf("map"), items("const palette = {accent: []}; palette.accent.ma|; palette.accent = 42;").map { it.label })
        assertEquals(listOf("map"), items("const palette = {accent: []}; palette.accent === 42; palette.accent.ma|").map { it.label })
        assertEquals(listOf("map"), items("const palette = {accent: []}; const accent = palette.accent; palette.accent = 42; accent.ma|").map { it.label })
    }

    @Test fun hoistedVarNamesDoNotExposeFutureOrIncompleteInitializerMembers() {
        assertTrue(items("values.ma|; var values = [];").isEmpty())
        assertTrue(items("function work() { values.ma|; var values = []; }").isEmpty())
        assertTrue(items("var values = [values.ma|];").isEmpty())
        assertTrue(items("var palette = {accent: [], current: palette.accent.ma|};").isEmpty())
        assertTrue(items("val|; var values = [];").any { it.label == "values" })
        assertEquals(listOf("map"), items("var values = []; values.ma|").map { it.label })
    }

    @Test fun jsonKeepsRealResourceCandidatesButRemovesAnIdenticalValue() {
        val json = ThemeStudioCompletionProvider("theme.json", mapOf("hero" to "assets/hero.png", "other" to "assets/other.png"))
        val source = "{\"apiVersion\":1,\"icons\":{\"composer.send\":{\"asset\":\"hero\"}}}"
        val cursor = source.indexOf("hero") + 4
        assertTrue(json.getCompletionItems(source, cursor).none { it.label == "hero" })
        val partial = source.replace("hero", "he")
        assertTrue(json.getCompletionItems(partial, partial.indexOf("he\"") + 2).any { it.label == "hero" })
    }
}
