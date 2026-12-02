package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import org.junit.Assert.*
import org.junit.Test

class ThemeStudioCompletionProviderTest {
    @Test fun jsonFieldCompletionReplacesTheWholeQuotedKeyAndSelectsItsValue() {
        val provider = ThemeStudioCompletionProvider("theme.json", emptyMap())
        val source = "{\"apiVersion\":1,\"surfaces\":{\"composer\":{\"fi\"}}}"
        val cursor = source.indexOf("fi") + 2
        val item = provider.getCompletionItems(source, cursor).single { it.label == "fillColor" }
        val edit = requireNotNull(item.edit)
        val result = source.replaceRange(edit.start, edit.end, item.insertText)
        assertTrue(result.contains("\"fillColor\": null"))
        assertEquals("null", result.substring(edit.selectionStart, edit.selectionEnd))
        assertTrue(edit.matches(source))
        assertFalse(edit.matches(source + " "))
    }

    @Test fun assetIdentifiersUseTheSamePopupContract() {
        val provider = ThemeStudioCompletionProvider("theme.json", mapOf("hero" to "assets/hero.png"))
        val source = "{\"apiVersion\":1,\"icons\":{\"composer.send\":{\"asset\":\"he\"}}}"
        val items = provider.getCompletionItems(source, source.indexOf("he\"") + 2)
        val asset = items.single { it.label == "hero" }
        assertEquals("\"hero\"", asset.insertText)
        assertNotNull(asset.edit)
    }

    @Test fun javascriptContextMembersComeFromTheInstalledThemeContract() {
        val provider = ThemeStudioCompletionProvider("assets/main.js", emptyMap())
        val source = "module.exports = { render(context) { return context.viewport.wi; } };"
        val items = provider.getCompletionItems(source, source.indexOf(".wi") + 3)
        assertEquals(listOf("widthDp", "widthSizeClass"), items.map { it.label })
        val item = items.first()
        val edit = requireNotNull(item.edit)
        assertTrue(source.replaceRange(edit.start, edit.end, item.insertText).contains("context.viewport.widthDp;"))
        assertTrue(item.detail.orEmpty().contains("readonly"))
    }

    @Test fun javascriptDoesNotSuggestThemeMembersInsideCommentsOrStrings() {
        val provider = ThemeStudioCompletionProvider("assets/main.js", emptyMap())
        for (source in listOf("// context.viewport.", "/* context.viewport.", "\"context.viewport.", "`context.viewport.")) {
            assertTrue(provider.getCompletionItems(source, source.length).isEmpty())
        }
        assertTrue(provider.getCompletionItems("context.viewport.", 17).any { it.label == "density" })
        assertTrue(provider.getCompletionItems("othercontext.viewport.", 22).none { it.label == "density" })
    }

    @Test fun fullJsonObjectsDoNotOfferDuplicateFields() {
        val provider = ThemeStudioCompletionProvider("theme.json", emptyMap())
        val source = "{\"apiVersion\":1,\"typography\":{\"family\":null,\"scale\":1,\"lineHeight\":1,\"letterSpacing\":0,\"color\":null,\"weight\":null,\"stroke\":null,}}"
        assertTrue(provider.getCompletionItems(source, source.indexOf(",}}") + 1).isEmpty())
    }
}