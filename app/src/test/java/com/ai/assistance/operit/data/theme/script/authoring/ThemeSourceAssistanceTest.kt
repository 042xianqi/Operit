package com.ai.assistance.operit.data.theme.script.authoring

import com.ai.assistance.operit.data.theme.script.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ThemeSourceAssistanceTest {
    private val manifest = ThemeScriptManifest(1, "assets/main.js", mapOf("badge" to "assets/badge.png", "font" to "assets/font.ttf"))
    private fun rejected(text: String): ThemeContractException {
        try { ThemeScriptContract.decodeResult(text, manifest) } catch (failure: ThemeContractException) { return failure }
        throw AssertionError("应拒绝无效字段")
    }

    @Test fun identifiesRangeAndUtf16LocationWithDottedTarget() {
        val text = "{\r\n  \"apiVersion\": 1,\r\n  \"surfaces\": {\r\n    \"composer.send\": {\"placeholder\": null, \"strokeWidth\": 30}\r\n  }\r\n}"
        val failure = rejected(text)
        assertEquals(listOf("surfaces", "composer.send", "strokeWidth"), failure.path)
        assertTrue(failure.reason.contains("0..16"))
        val diagnostic = ThemeJsonDocument.parse(text).diagnostic("theme.json", failure)
        assertEquals(text.indexOf("30"), diagnostic.start)
        assertEquals(4, diagnostic.line)
        assertEquals("30", text.substring(requireNotNull(diagnostic.start), requireNotNull(diagnostic.end)))
        assertEquals("$[\"composer.send\"]", listOf("composer.send").display())
    }

    @Test fun supplementaryCharactersAndEscapesDoNotShiftOffsets() {
        val text = """{"apiVersion":1,"surfaces":{"input":{"placeholder":"你好😀\\\"","strokeWidth":30}}}"""
        val diagnostic = ThemeJsonDocument.parse(text).diagnostic("theme.json", rejected(text))
        assertEquals(text.indexOf("30"), diagnostic.start)
        assertEquals(text.indexOf("30") + 1, diagnostic.column)
    }

    @Test fun reportsMissingAndUnknownFieldsAndActualAllowedTargets() {
        val unknown = rejected("""{"apiVersion":1,"surfaces":{"composer":{"strokw":1}}}""")
        assertEquals(listOf("surfaces", "composer", "strokw"), unknown.path)
        assertTrue(unknown.reason.contains("strokeWidth"))
        val target = rejected("""{"apiVersion":1,"surfaces":{"page.htmlPackager":{}}}""")
        assertEquals(listOf("surfaces", "page.htmlPackager"), target.path)
        assertTrue(target.reason.contains("page."))
        val missing = rejected("""{"surfaces":{}}""")
        assertEquals(listOf("apiVersion"), missing.path)
        assertEquals(0, ThemeJsonDocument.parse("{}").diagnostic("theme.json", missing).start)
    }

    @Test fun syntaxErrorsAndDuplicateFieldsUseTheActualToken() {
        for (text in listOf("""{"apiVersion":1,}""", """{"apiVersion":1,"surfaces":]}""", """{"apiVersion":01}""")) {
            val document = ThemeJsonDocument.parse(text)
            assertNotNull(document.failure)
            assertNull(document.root)
        }
        val duplicate = ThemeJsonDocument.parse("""{"apiVersion":1,"apiVersion":2}""")
        assertEquals(16, duplicate.failure?.offset)
        assertTrue(duplicate.failure?.message.orEmpty().contains("Duplicate"))
    }

    @Test fun preservesJsonNullAndRejectsExcessiveNestingWithoutRecursingIndefinitely() {
        assertEquals(JsonNull, ThemeJsonDocument.parse("null").requireRoot())
        assertNotNull(ThemeJsonDocument.parse("[".repeat(2000)).failure)
        assertNotNull(ThemeJsonDocument.parse("""{"apiVersion":1,"surfaces":{"input":{"placeholder":}}}""").failure)
    }

    @Test fun modeAndCrossFieldFailuresRetainTheirPaths() {
        val mode = rejected("""{"apiVersion":1,"modes":{"dark":{"surfaces":{"composer":{"strokeWidth":30}}}}}""")
        assertEquals(listOf("modes", "dark", "surfaces", "composer", "strokeWidth"), mode.path)
        val gradient = rejected("""{"apiVersion":1,"surfaces":{"composer":{"fillColor":"#112233","fillGradient":{"stops":[{"offset":0,"color":"#000000"},{"offset":1,"color":"#FFFFFF"}]}}}}""")
        assertEquals(listOf("surfaces", "composer", "fillGradient"), gradient.path)
        assertTrue(gradient.reason.contains("mutually exclusive"))
        val stops = rejected("""{"apiVersion":1,"surfaces":{"composer":{"fillGradient":{"stops":[{"offset":0,"color":"#000000"},{"offset":0,"color":"#FFFFFF"}]}}}}""")
        assertEquals(listOf("surfaces", "composer", "fillGradient", "stops", "1", "offset"), stops.path)
    }

    @Test fun importsAndAssetKindsAreValidatedByTheSameRulesAsCompletion() {
        val wrong = rejected("""{"apiVersion":1,"icons":{"composer.send":{"asset":"font"}}}""")
        assertEquals(listOf("icons", "composer.send", "asset"), wrong.path)
        assertTrue(wrong.reason.contains("badge"))
        ThemeScriptContract.decodeResult("""{"apiVersion":1,"icons":{"composer.send":{"asset":"badge"}},"typography":{"family":"asset:font"}}""", manifest)
        val image = """{"apiVersion":1,"icons":{"composer.send":{"asset":""}}}"""
        val options = ThemeSourceCompletions.suggest("theme.json", image, image.indexOf("\"\"}") + 1, manifest.assets)
        assertEquals(listOf("badge"), options.map { it.label })
    }

    @Test fun fieldCompletionReplacesOnlyTheCurrentTokenAndSkipsExistingFields() {
        val text = """{"apiVersion":1,"surfaces":{"composer":{"strokeWidth":1,"fi"}}}"""
        val options = ThemeSourceCompletions.suggest("theme.json", text, text.indexOf("fi") + 2, manifest.assets)
        assertEquals(setOf("fillColor", "fillGradient"), options.map { it.label }.toSet())
        val edit = requireNotNull(options.first { it.label == "fillColor" }.apply(text, false))
        assertEquals("""{"apiVersion":1,"surfaces":{"composer":{"strokeWidth":1,"fillColor": null}}}""", edit.text)
        assertEquals("null", edit.text.substring(edit.start, edit.end))
        assertNull(options.first().apply(text + " ", false))
        assertNull(options.first().apply(text, true))
    }

    @Test fun emptyObjectAndTrailingCommaCompletionKeepTheClosingBrace() {
        val empty = "{}"
        val version = ThemeSourceCompletions.suggest("theme.json", empty, 1, emptyMap()).first { it.label == "apiVersion" }
        assertEquals("{\"apiVersion\": 1}", version.apply(empty, false)?.text)
        val trailing = "{\"apiVersion\":1,}"
        val candidate = ThemeSourceCompletions.suggest("theme.json", trailing, trailing.length - 1, emptyMap()).first { it.label == "surfaces" }
        assertEquals("{\"apiVersion\":1,\"surfaces\": {}}", candidate.apply(trailing, false)?.text)
    }

    @Test fun missingValuesAndIndentedEmptyObjectsKeepSurroundingText() {
        val text = """{"apiVersion":1,"surfaces":{"composer":{"shape":{"type":}}}}"""
        val cursor = text.indexOf(":}}}}") + 1
        val candidate = ThemeSourceCompletions.suggest("theme.json", text, cursor, emptyMap()).first { it.label == "rounded" }
        assertEquals(text.replace(":}}}}", ":\"rounded\"}}}}"), candidate.apply(text, false)?.text)
        val empty = "{\n  \n}"
        val insertion = ThemeSourceCompletions.suggest("theme.json", empty, 4, emptyMap()).first { it.label == "apiVersion" }
        assertEquals("{\n  \"apiVersion\": 1\n}", insertion.apply(empty, false)?.text)
    }

    @Test fun targetAndEnumCompletionsUseInstalledContract() {
        val text = """{"apiVersion":1,"surfaces":{"composer."}}"""
        val options = ThemeSourceCompletions.suggest("theme.json", text, text.indexOf("composer.") + 9, emptyMap())
        assertEquals(ThemeScriptContract.actionButtonIds.filter { it.startsWith("composer.") }.toSet(), options.map { it.label }.toSet())
        val shape = """{"apiVersion":1,"surfaces":{"composer":{"shape":{"type":""}}}}"""
        assertEquals(setOf("rounded", "cut", "circle"), ThemeSourceCompletions.suggest("theme.json", shape, shape.indexOf("\"\"}") + 1, emptyMap()).map { it.label }.toSet())
        assertTrue(ThemeSourceCompletions.suggest("assets/main.js", "module.", 7, manifest.assets).isEmpty())
    }

    @Test fun capabilitiesDescribeFieldsRangesAndModeReplacementWithoutInventedTargets() {
        val fields = ThemeSourceCapabilities.fields()
        assertEquals(fields.size, fields.map { it.id }.toSet().size)
        assertTrue(fields.any { it.id == "manifest.appearance.surfaces.*.strokeWidth" && it.detail.contains("0..16") })
        assertTrue(fields.any { it.id == "manifest.appearance.surfaces.*.layers.[].slices.start" && it.detail.contains("2048") })
        assertTrue(fields.any { it.id == "context.mode" })
        assertTrue("page.htmlPackager" !in requireNotNull(ThemeSourceSchema.allowedKeys(listOf("surfaces"))))
    }

    @Test fun slicesKeepTheirOriginalPixelBudgetAndJsonRangesAcceptBoundaries() {
        val layer = ThemeScriptLayer("nineSlice", asset = "badge", slices = ThemeScriptInsets(start = 2048f))
        ThemeScriptContract.validate(ThemeScriptAppearance(1, mapOf("composer" to ThemeScriptSurface(layers = listOf(layer), strokeWidth = 16f))), manifest)
        assertEquals(0f, ThemeScriptContract.decodeResult("""{"apiVersion":1,"surfaces":{"composer":{"strokeWidth":0}}}""", manifest).surfaces.getValue("composer").strokeWidth, 0f)
    }
}
