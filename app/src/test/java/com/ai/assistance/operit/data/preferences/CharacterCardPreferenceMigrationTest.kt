package com.ai.assistance.operit.data.preferences

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ai.assistance.operit.data.character.CharacterCardChatModelBindingMode
import com.ai.assistance.operit.data.config.model.getValidModelIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterCardPreferenceMigrationTest {
    @Test
    fun fixedModelMigrationUsesTheOldProfileAndRetainsTheIdentityAcrossReordering() {
        val index = intPreferencesKey("character_card_fixed_chat_model_index")
        val modelId = stringPreferencesKey("character_card_fixed_chat_model_id")
        val preferences = mutablePreferencesOf(
            stringSetPreferencesKey("character_card_list") to setOf("fixed", "global"),
            stringPreferencesKey("character_card_fixed_chat_model_binding_mode") to CharacterCardChatModelBindingMode.FIXED_CONFIG,
            stringPreferencesKey("character_card_fixed_chat_model_config_id") to "codex",
            stringPreferencesKey("character_card_global_chat_model_config_id") to "codex",
            index to 2,
        )
        CharacterCardManager.migratePreferencesFromVersionTwo(preferences, mapOf("codex" to "demo, other, gpt, gpt-fast"))

        assertEquals("gpt", preferences[modelId])
        assertEquals(2, preferences[index])
        assertNull(preferences[stringPreferencesKey("character_card_global_chat_model_id")])
        val newList = "gpt, other, gpt-fast"
        assertEquals(0, getValidModelIndex(newList, requireNotNull(preferences[index]), preferences[modelId]))

        CharacterCardManager.migratePreferencesFromVersionTwo(preferences, mapOf("codex" to newList))
        assertEquals("gpt", preferences[modelId])
    }

    @Test
    fun longModelIndexBecomesReadableThroughTheExistingIntKey() {
        val name = "character_card_default_character_chat_model_index"
        val key = intPreferencesKey(name)
        val preferences = mutablePreferencesOf(longPreferencesKey(name) to 3L)

        assertThrows(ClassCastException::class.java) {
            (preferences[key] ?: 0).coerceAtLeast(0)
        }

        CharacterCardManager.migratePreferencesFromVersionOne(preferences)

        assertEquals(3, (preferences[key] ?: 0).coerceAtLeast(0))
        assertTrue(preferences.asMap().getValue(key) is Int)
    }

    @Test
    fun mixedCardsKeepBindingsTextTimestampsAndAlreadyCorrectIndices() {
        val list = stringSetPreferencesKey("character_card_list")
        val active = stringPreferencesKey("active_character_card_id")
        val first = intPreferencesKey("character_card_first_chat_model_index")
        val second = intPreferencesKey("character_card_second_chat_model_index")
        val third = intPreferencesKey("character_card_third_chat_model_index")
        val model = stringPreferencesKey("character_card_first_chat_model_config_id")
        val prompt = stringPreferencesKey("character_card_first_character_setting")
        val updated = longPreferencesKey("character_card_first_updated_at")
        val preferences = mutablePreferencesOf(
            list to setOf("first", "second", "third"),
            active to "first",
            longPreferencesKey(first.name) to 0L,
            second to 7,
            longPreferencesKey(third.name) to 2L,
            model to "custom-model",
            prompt to "角色设定正文",
            updated to 1_796_000_000_000L,
        )
        val before = preferences.asMap().toMap()

        CharacterCardManager.migratePreferencesFromVersionOne(preferences)

        assertEquals(0, preferences[first])
        assertEquals(7, preferences[second])
        assertEquals(2, preferences[third])
        assertEquals(
            before.filterKeys { it != first && it != third },
            preferences.asMap().filterKeys { it != first && it != third },
        )
    }

    @Test
    fun intRangeBoundariesConvertWithoutOverflowAndKeepNegativeIndexPolicy() {
        for (value in listOf(Int.MIN_VALUE.toLong(), -1L, 0L, Int.MAX_VALUE.toLong())) {
            val key = intPreferencesKey("character_card_boundary_chat_model_index")
            val preferences = mutablePreferencesOf(longPreferencesKey(key.name) to value)

            CharacterCardManager.migratePreferencesFromVersionOne(preferences)

            assertEquals(value.toInt(), preferences[key])
            assertEquals(value.coerceAtLeast(0L).toInt(), (preferences[key] ?: 0).coerceAtLeast(0))
        }
    }

    @Test
    fun outOfRangeIndicesAreRejectedBeforeAnyPreferenceIsChanged() {
        val valid = longPreferencesKey("character_card_valid_chat_model_index")
        val invalid = longPreferencesKey("character_card_invalid_chat_model_index")
        for (value in listOf(Int.MIN_VALUE.toLong() - 1L, Int.MAX_VALUE.toLong() + 1L)) {
            val preferences = mutablePreferencesOf(valid to 4L, invalid to value)
            val before = preferences.asMap().toMap()

            val error = assertThrows(IllegalArgumentException::class.java) {
                CharacterCardManager.migratePreferencesFromVersionOne(preferences)
            }

            assertTrue(error.message.orEmpty().contains(invalid.name))
            assertEquals(before, preferences.asMap())
        }
    }

    @Test
    fun missingIndicesAndUnrelatedValuesAreNotCreatedOrConverted() {
        val preferences = mutablePreferencesOf(
            stringSetPreferencesKey("character_card_list") to setOf("missing"),
            longPreferencesKey("character_card_missing_created_at") to 42L,
            longPreferencesKey("other_chat_model_index") to 2L,
            longPreferencesKey("character_card_missing_chat_model_index_extra") to 3L,
            stringPreferencesKey("character_card_text_chat_model_index") to "4",
        )
        val before = preferences.asMap().toMap()

        CharacterCardManager.migratePreferencesFromVersionOne(preferences)

        assertNull(preferences[intPreferencesKey("character_card_missing_chat_model_index")])
        assertEquals(before, preferences.asMap())
    }

    @Test
    fun repeatedMigrationDoesNotChangeTheNormalizedSnapshot() {
        val key = intPreferencesKey("character_card_repeated_chat_model_index")
        val preferences = mutablePreferencesOf(longPreferencesKey(key.name) to 5L)
        CharacterCardManager.migratePreferencesFromVersionOne(preferences)
        val once = preferences.asMap().toMap()

        CharacterCardManager.migratePreferencesFromVersionOne(preferences)

        assertEquals(5, preferences[key])
        assertEquals(once, preferences.asMap())
    }
}
