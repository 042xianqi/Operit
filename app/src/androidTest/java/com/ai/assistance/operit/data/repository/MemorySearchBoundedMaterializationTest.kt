package com.ai.assistance.operit.data.repository

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.db.ObjectBoxManager
import com.ai.assistance.operit.data.model.Memory
import com.ai.assistance.operit.data.preferences.MemorySearchSettingsPreferences
import io.objectbox.Box
import io.objectbox.BoxStore
import io.objectbox.kotlin.boxFor
import java.io.File
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemorySearchBoundedMaterializationTest {
    @Test
    fun blankAndWildcardPreserveOrderAndScopeWhileSeparatorsAloneDoNotReturnRows() = withRepository {
        val root = put("Root record", "Work", createdAtMs = 100)
        val uncategorizedNull = put("Unfiled record", createdAtMs = 100)
        val uncategorizedEmpty = put("Empty path record", "", createdAtMs = 150)
        val child = put("Child record", " Work \\ Child / ", createdAtMs = 200)
        val uncategorizedLegacy = put("Separator path record", " // \\ / ", createdAtMs = 200)
        val sibling = put("Sibling record", "Working", createdAtMs = 130)
        val placeholderTitle = context.getString(R.string.memory_repository_folder_description_title)
        put("  $placeholderTitle  ", "Work", createdAtMs = 100)
        put(" .folder_placeholder ", "Work", createdAtMs = 150)
        put("Too early", "Work", createdAtMs = 99)
        put("Too late", "Work/Child", createdAtMs = 201)

        val workIds = listOf(root.id, child.id)
        for (query in listOf("   ", "  *  ")) {
            assertEquals(workIds, repository.searchMemories(
                query = query, folderPath = " / Work / ", createdAtStartMs = 100, createdAtEndMs = 200,
            ).map { it.id })
            val debug = repository.searchMemoriesDebug(
                query = query, folderPath = " / Work / ", createdAtStartMs = 100, createdAtEndMs = 200,
                allowCloudEmbedding = false,
            )
            assertEquals(2, debug.memoriesInScopeCount)
            assertEquals(0, debug.scoredCount)
            assertEquals(0, debug.passedThresholdCount)
            assertTrue(debug.candidates.isEmpty())
            assertEquals(workIds, debug.finalResultIds)
        }
        val expectedUncategorized = listOf(uncategorizedNull.id, uncategorizedEmpty.id, uncategorizedLegacy.id)
        val uncategorized = context.getString(R.string.memory_uncategorized)
        for (path in listOf(uncategorized, "  $uncategorized  ")) {
            assertEquals(expectedUncategorized, repository.searchMemories("*", path).map { it.id })
        }
        assertEquals(
            listOf(root.id, uncategorizedNull.id, uncategorizedEmpty.id, child.id, uncategorizedLegacy.id, sibling.id),
            repository.searchMemories("*", "//", createdAtStartMs = 100, createdAtEndMs = 200).map { it.id },
        )

        val separatorsOnly = repository.searchMemoriesDebug(
            query = " | | ", folderPath = "Work", createdAtStartMs = 100, createdAtEndMs = 200,
            allowCloudEmbedding = false,
        )
        assertEquals(2, separatorsOnly.memoriesInScopeCount)
        assertTrue(separatorsOnly.keywords.isEmpty())
        assertTrue(separatorsOnly.lexicalTokens.isEmpty())
        assertTrue(separatorsOnly.finalResultIds.isEmpty())
    }

    @Test
    fun ranksTitleTagAndReverseMatchesAcrossLargeScopeWithoutTruncatingCounts() = withRepository {
        val titleFirst = put("Historic Beacon archive")
        val reverseFirst = put("acon")
        val firstTag = put("First tagged record")
        repository.addTagToMemory(firstTag, "BEACON and sigNAL")
        repository.addTagToMemory(firstTag, "second beacon wording")
        putIrrelevantRows(310)
        val wildcardTitle = put("SIG\nNAL archived record")
        val tagTwin = put("Another tagged record")
        repository.addTagToMemory(tagTwin, "beacon and sig-nal")
        putIrrelevantRows(310)
        val bothTitle = put("Beacon and signal collection")
        val titleLast = put("Historic Beacon archive")
        val reverseLast = put("b*con")

        val query = "BEACON|sig*nal"
        val debug = repository.searchMemoriesDebug(
            query = query, tagWeight = 2f, semanticWeight = 0f, edgeWeight = 0f,
            relevanceThreshold = 0.08, allowCloudEmbedding = false,
        )
        assertEquals(listOf("BEACON", "sig*nal"), debug.keywords)
        assertEquals(listOf("sig*nal", "beacon"), debug.lexicalTokens)
        assertEquals(628, debug.memoriesInScopeCount)
        assertEquals(4, debug.keywordMatchesCount)
        assertEquals(2, debug.tagMatchesCount)
        assertEquals(2, debug.reverseContainmentMatchesCount)
        assertEquals(0, debug.semanticMatchesCount)
        assertEquals(0, debug.graphEdgesTraversed)
        assertEquals(8, debug.scoredCount)
        assertEquals(6, debug.passedThresholdCount)

        val byId = debug.candidates.associateBy { it.memoryId }
        // 同分候选保留词片段首次命中的先后，而不是强制改按 ID 排序。
        assertEquals(16.0 / 61, byId.getValue(bothTitle.id).keywordScore, 1e-12)
        assertEquals(13.0 / 62, byId.getValue(wildcardTitle.id).keywordScore, 1e-12)
        assertEquals(13.0 / 63, byId.getValue(titleFirst.id).keywordScore, 1e-12)
        assertEquals(13.0 / 64, byId.getValue(titleLast.id).keywordScore, 1e-12)
        assertEquals(2, byId.getValue(firstTag.id).matchedKeywordTokenCount)
        assertEquals(3.2 / 61, byId.getValue(firstTag.id).tagScore, 1e-12)
        assertEquals(3.2 / 62, byId.getValue(tagTwin.id).tagScore, 1e-12)
        assertFalse(byId.getValue(firstTag.id).passedThreshold)
        assertEquals(10.0 / 61, byId.getValue(reverseFirst.id).reverseContainmentScore, 1e-12)
        assertEquals(10.0 / 62, byId.getValue(reverseLast.id).reverseContainmentScore, 1e-12)
        assertEquals(0.0, byId.getValue(reverseLast.id).keywordScore, 0.0)

        val expected = listOf(bothTitle.id, wildcardTitle.id, titleFirst.id, titleLast.id, reverseFirst.id, reverseLast.id)
        assertEquals(expected, debug.finalResultIds)
        assertEquals(expected, repository.searchMemories(
            query = query, tagWeight = 2f, semanticWeight = 0f, edgeWeight = 0f, relevanceThreshold = 0.08,
        ).map { it.id })

        val zeroWeights = repository.searchMemoriesDebug(
            query = query, keywordWeight = 0f, tagWeight = 0f, semanticWeight = 0f, edgeWeight = 0f,
            allowCloudEmbedding = false,
        )
        assertEquals(4, zeroWeights.keywordMatchesCount)
        assertEquals(2, zeroWeights.tagMatchesCount)
        assertEquals(2, zeroWeights.reverseContainmentMatchesCount)
        assertEquals(0, zeroWeights.scoredCount)
        assertTrue(zeroWeights.finalResultIds.isEmpty())
    }

    @Test
    fun equalFinalScoresKeepChannelInsertionOrderAndReverseMatchingNeedsNoLexicalTokens() = withRepository {
        val reverse = put("acon", importance = 0f)
        val tag = put("Tagged record", importance = 0f)
        repository.addTagToMemory(tag, "Beacon trait")
        val title = put("Archived beacon record", importance = 0f)
        val singleLetterTitle = put("x")

        val tied = repository.searchMemoriesDebug(
            query = "BEACON", tagWeight = 1f, semanticWeight = 0f, edgeWeight = 0f,
            relevanceThreshold = 0.0, allowCloudEmbedding = false,
        )
        val expected = listOf(title.id, tag.id, reverse.id)
        assertEquals(expected, tied.candidates.map { it.memoryId })
        assertEquals(listOf(0.0, 0.0, 0.0), tied.candidates.map { it.totalScore })
        assertEquals(expected, tied.finalResultIds)

        val reverseOnly = repository.searchMemoriesDebug(
            query = "X", semanticWeight = 0f, edgeWeight = 0f, allowCloudEmbedding = false,
        )
        assertEquals(listOf("X"), reverseOnly.keywords)
        assertTrue(reverseOnly.lexicalTokens.isEmpty())
        assertEquals(0, reverseOnly.keywordMatchesCount)
        assertEquals(1, reverseOnly.reverseContainmentMatchesCount)
        assertEquals(listOf(singleLetterTitle.id), reverseOnly.finalResultIds)
    }

    @Test
    fun relationshipExpansionKeepsBothDirectionsInScopeAndSeesDeletesOnNextSearch() = withRepository {
        val seed = put("Oxbow anchor", "Notes", createdAtMs = 150)
        val outgoing = put("Downstream record", "Notes", createdAtMs = 100)
        val incoming = put("Upstream record", "Notes/Child", createdAtMs = 200)
        val otherFolder = put("Oxbow outside path record", "NotesArchive", createdAtMs = 150)
        val outsideTime = put("Oxbow outside time record", "Notes", createdAtMs = 201)
        repository.linkMemories(seed, outgoing, "test", 0.75f)
        repository.linkMemories(incoming, seed, "test", 0.25f)
        repository.linkMemories(seed, otherFolder, "test", 1.0f)
        repository.linkMemories(outsideTime, seed, "test", 1.0f)

        suspend fun search() = repository.searchMemoriesDebug(
            query = "oxbow", folderPath = "Notes", createdAtStartMs = 100, createdAtEndMs = 200,
            semanticWeight = 0f, edgeWeight = 1f, relevanceThreshold = 0.0, allowCloudEmbedding = false,
        )

        val beforeDelete = search()
        assertEquals(3, beforeDelete.memoriesInScopeCount)
        assertEquals(1, beforeDelete.keywordMatchesCount)
        assertEquals(2, beforeDelete.graphEdgesTraversed)
        assertEquals(listOf(seed.id, outgoing.id, incoming.id), beforeDelete.finalResultIds)
        val byId = beforeDelete.candidates.associateBy { it.memoryId }
        val seedScore = byId.getValue(seed.id).totalScore
        assertEquals(seedScore * 0.75 + 0.03, byId.getValue(outgoing.id).edgeScore, 1e-12)
        assertEquals(seedScore * 0.25 + 0.03, byId.getValue(incoming.id).edgeScore, 1e-12)

        assertTrue(box.remove(outgoing.id))
        val afterDelete = search()
        assertEquals(2, afterDelete.memoriesInScopeCount)
        assertEquals(1, afterDelete.graphEdgesTraversed)
        assertEquals(listOf(seed.id, incoming.id), afterDelete.finalResultIds)
    }

    @Test
    fun autosaveLimitAppliesAfterRankingAndLeavesUnlimitedSearchIntact() = withRepository {
        repeat(24) { put("Beacon archive record", importance = 0.5f) }
        val lateHighRank = put("Late beacon archive record")
        for (query in listOf("beacon", "*", " ")) {
            val unlimited = repository.searchMemories(query).map { it.id }
            assertEquals(25, unlimited.size)
            if (query == "beacon") assertEquals(lateHighRank.id, unlimited.first())
            assertEquals(
                unlimited.take(15),
                repository.searchMemoriesLimited(query, maxReturnedMemories = 15).map { it.id },
            )
        }
    }

    private fun withRepository(block: suspend Fixture.() -> Unit) = runBlocking {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val profile = "memory-search-test-${UUID.randomUUID()}"
        val directory = File(appContext.cacheDir, profile)
        check(directory.mkdirs())
        val context = object : ContextWrapper(appContext) {
            override fun getFilesDir(): File = directory
        }
        try {
            MemorySearchSettingsPreferences(context, profile).saveCloudEmbeddingEnabled(false)
            val store = ObjectBoxManager.get(context, profile)
            Fixture(context, MemoryRepository(context, profile), store).block()
        } finally {
            ObjectBoxManager.delete(context, profile)
            directory.deleteRecursively()
            appContext.deleteSharedPreferences("memory_search_settings_$profile")
            appContext.deleteSharedPreferences("cloud_embedding_settings_$profile")
        }
    }

    private class Fixture(
        val context: Context,
        val repository: MemoryRepository,
        private val store: BoxStore,
    ) {
        val box: Box<Memory> = store.boxFor()

        fun put(
            title: String,
            folderPath: String? = null,
            createdAtMs: Long = 150,
            importance: Float = 1.0f,
            content: String = "Fixture content",
        ): Memory = Memory(
            title = title, folderPath = folderPath, importance = importance, content = content,
            createdAt = Date(createdAtMs), updatedAt = Date(200),
        ).also { box.put(it) }

        fun putIrrelevantRows(count: Int) {
            val body = "unrelated body\n".repeat(1024)
            store.runInTx {
                repeat(count) { put("Unrelated archive record", content = body) }
            }
        }
    }
}
