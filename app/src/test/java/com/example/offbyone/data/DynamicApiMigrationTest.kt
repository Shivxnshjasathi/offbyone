package com.example.offbyone.data

import com.example.offbyone.core.database.AttemptLogEntity
import com.example.offbyone.core.database.CatalogDao
import com.example.offbyone.core.database.CodeDraftEntity
import com.example.offbyone.core.database.DailyChallengeEntity
import com.example.offbyone.core.database.ManifestMetadataEntity
import com.example.offbyone.core.database.MockSessionEntity
import com.example.offbyone.core.database.ParsonsEntity
import com.example.offbyone.core.database.PatternSprintEntity
import com.example.offbyone.core.database.ProblemDetailEntity
import com.example.offbyone.core.database.ProblemSummaryEntity
import com.example.offbyone.core.database.RoadmapEntity
import com.example.offbyone.core.database.RoadmapModuleEntity
import com.example.offbyone.core.database.RoadmapTopicSessionEntity
import com.example.offbyone.core.database.UserDataDao
import com.example.offbyone.core.database.UserProgressEntity
import com.example.offbyone.core.network.ApiException
import com.example.offbyone.core.network.DsaApiService
import com.example.offbyone.core.network.IndexStreamParser
import com.example.offbyone.core.network.NetworkModule
import com.example.offbyone.core.network.toUserFriendlyMessage
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.util.SolvedBitmaskCodec
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.feature.drills.ParsonsViewModel
import com.example.offbyone.feature.drills.PatternSprintViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class DynamicApiMigrationTest {

    private lateinit var server: MockWebServer
    private lateinit var api: DsaApiService
    private lateinit var catalogDao: DynamicFakeCatalogDao
    private lateinit var userDataDao: DynamicFakeUserDataDao
    private lateinit var catalogRepository: CatalogRepository
    private lateinit var userDataRepository: UserDataRepository
    private val json = NetworkModule.provideJson()
    private val testDispatcher = UnconfinedTestDispatcher()
    private val trackedViewModels = mutableListOf<ViewModel>()

    private fun <T : ViewModel> track(vm: T): T = vm.also { trackedViewModels.add(it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        server = MockWebServer()
        server.start()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DsaApiService::class.java)
        catalogDao = DynamicFakeCatalogDao()
        userDataDao = DynamicFakeUserDataDao()
        catalogRepository = CatalogRepository(
            api = api,
            catalogDao = catalogDao,
            indexStreamParser = IndexStreamParser(json),
            json = json
        )
        userDataRepository = UserDataRepository(userDataDao, json)
    }

    @After
    fun tearDown() {
        runBlocking {
            trackedViewModels.forEach { vm ->
                vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
            }
            trackedViewModels.clear()
        }
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun `envelope ok false and non-2xx errors throw explicit ApiException without dummy fallback`() = runTest(testDispatcher) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/problems") && path.contains("fields=bad") -> MockResponse()
                        .setResponseCode(400)
                        .setBody("""{"ok":false,"error":{"code":"INVALID_FIELDS","message":"Unsupported field: bad"}}""")
                    path.startsWith("/api/roadmaps/arrays-hashing/hard-set") -> MockResponse()
                        .setResponseCode(403)
                        .setBody("""{"ok":false,"error":{"code":"HARD_SET_LOCKED","message":"Complete core stage first"}}""")
                    path == "/api/health" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":false,"error":{"code":"DATASET_NOT_READY","message":"Catalog warming up"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val badFieldsRes = catalogRepository.fetchApiProblems(fields = "bad")
        assertTrue(badFieldsRes.isFailure)
        val badFieldsErr = badFieldsRes.exceptionOrNull() as ApiException
        assertEquals("INVALID_FIELDS", badFieldsErr.code)
        assertEquals(400, badFieldsErr.httpStatus)
        assertTrue(badFieldsErr.message.contains("Unsupported field"))

        val lockedRes = catalogRepository.fetchTopicHardSet(
            topic = "arrays-hashing",
            solvedApiIds = listOf(1),
            mode = "hard"
        )
        assertTrue(lockedRes.isFailure)
        val lockedErr = lockedRes.exceptionOrNull() as ApiException
        assertEquals("HARD_SET_LOCKED", lockedErr.code)
        assertEquals(403, lockedErr.httpStatus)

        val healthRes = catalogRepository.fetchApiHealth()
        assertTrue(healthRes.isFailure)
        val healthErr = healthRes.exceptionOrNull() as ApiException
        assertEquals("DATASET_NOT_READY", healthErr.code)
    }

    @Test
    fun `cursor pagination advances pages and sends solved_bits without solved param`() = runTest(testDispatcher) {
        val recordedPaths = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                recordedPaths.add(path)
                return when {
                    path.startsWith("/api/problems") && path.contains("cursor=cursor_p2") -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "total": 3,
                            "limit": 2,
                            "next_cursor": null,
                            "problems": [
                              {
                                "id": 3,
                                "slug": "group-anagrams",
                                "title": "Group Anagrams",
                                "difficulty": "Medium",
                                "primary_pattern": "arrays-hashing",
                                "topics": ["Array"],
                                "has_python_judge": true
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    path.startsWith("/api/problems") -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "total": 3,
                            "limit": 2,
                            "next_cursor": "cursor_p2",
                            "problems": [
                              {
                                "id": 1,
                                "slug": "two-sum",
                                "title": "Two Sum",
                                "difficulty": "Easy",
                                "primary_pattern": "arrays-hashing",
                                "topics": ["Array"],
                                "has_python_judge": true
                              },
                              {
                                "id": 2,
                                "slug": "contains-duplicate",
                                "title": "Contains Duplicate",
                                "difficulty": "Easy",
                                "primary_pattern": "arrays-hashing",
                                "topics": ["Array"],
                                "has_python_judge": true
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val page1 = catalogRepository.fetchApiProblems(
            topic = "array",
            pattern = "arrays-hashing",
            difficulty = "Easy",
            excludeSolved = true,
            solvedApiIds = listOf(1),
            limit = 2
        ).getOrThrow()

        assertEquals(3, page1.total)
        assertEquals("cursor_p2", page1.nextCursor)
        assertEquals(2, page1.problems.size)
        assertEquals(1, page1.problems[0].apiId)

        val page2 = catalogRepository.fetchApiProblems(
            topic = "array",
            pattern = "arrays-hashing",
            difficulty = "Easy",
            excludeSolved = true,
            solvedApiIds = listOf(1),
            limit = 2,
            cursor = page1.nextCursor
        ).getOrThrow()

        assertNull(page2.nextCursor)
        assertEquals(1, page2.problems.size)
        assertEquals("group-anagrams", page2.problems.single().slug)

        assertTrue(recordedPaths[0].contains("solved_bits=AQ"))
        assertTrue(recordedPaths[0].contains("exclude_solved=true"))
        assertFalse(recordedPaths[0].contains("&solved="))
        assertFalse(recordedPaths[0].contains("?solved="))
        assertTrue(recordedPaths[1].contains("cursor=cursor_p2"))
    }

    @Test
    fun `local solved persistence updates solved_bits and round trips in backup`() = runTest(testDispatcher) {
        userDataRepository.setProblemSolved(
            slug = "two-sum",
            solved = true,
            apiId = 1,
            nowMillis = 10_000L
        )
        userDataRepository.setProblemSolved(
            slug = "valid-anagram",
            solved = true,
            apiId = 24,
            nowMillis = 20_000L
        )

        val directIds = userDataRepository.observeSolvedApiIdsDirect().first()
        assertEquals(setOf(1, 24), directIds)
        val encoded = userDataRepository.observeSolvedBitsDirect().first()
        assertEquals(setOf(1, 24), SolvedBitmaskCodec.decode(encoded))

        val backupJson = userDataRepository.exportBackupJson(nowMillis = 30_000L)
        val targetDao = DynamicFakeUserDataDao()
        val targetRepo = UserDataRepository(targetDao, json)
        val imported = targetRepo.importBackupJson(backupJson)
        assertTrue(imported.isSuccess)
        assertEquals(setOf(1, 24), targetRepo.observeSolvedApiIdsDirect().first())
    }

    @Test
    fun `roadmap unlocks reflect core_complete and hard-set loads unlocked problems`() = runTest(testDispatcher) {
        val requestedUrls = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requestedUrls.add(path)
                val isSolvedOne = path.contains("solved_bits=AQ")
                return when {
                    path.startsWith("/api/roadmaps/arrays-hashing/hard-set") -> {
                        if (!isSolvedOne) {
                            MockResponse()
                                .setResponseCode(403)
                                .setBody("""{"ok":false,"error":{"code":"HARD_SET_LOCKED","message":"Locked until learn_core is complete"}}""")
                        } else {
                            MockResponse().setBody(
                                """
                                {
                                  "ok": true,
                                  "data": {
                                    "mode": "hard",
                                    "topic": "arrays-hashing",
                                    "patterns": [{"id":"arrays-hashing","label":"Arrays & Hashing"}],
                                    "total_available": 1,
                                    "returned": 1,
                                    "next_offset": null,
                                    "problems": [
                                      {
                                        "id": 42,
                                        "slug": "trapping-rain-water",
                                        "title": "Trapping Rain Water",
                                        "difficulty": "Hard",
                                        "primary_pattern": "arrays-hashing",
                                        "difficulty_score": 85,
                                        "estimated_minutes": 40,
                                        "time_target_minutes": 35,
                                        "interview_frequency": 95,
                                        "tier": "hard_gauntlet",
                                        "pattern_twist": ["two-pointers", "monotonic-stack"],
                                        "why_recommended": "Classic hard extension"
                                      }
                                    ]
                                  }
                                }
                                """.trimIndent()
                            )
                        }
                    }
                    path.startsWith("/api/roadmaps/arrays-hashing") -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "topic": {"id":"arrays-hashing","label":"Arrays & Hashing"},
                            "stages": [
                              {"id":"learn_core","title":"Learn (Core)","problem_ids":[1],"completed":${if (isSolvedOne) 1 else 0},"total":1,"complete":$isSolvedOne,"guidance_md":"Core guide","key_templates_md":"def f(): pass"},
                              {"id":"practice_medium","title":"Practice (Medium)","problem_ids":[2],"completed":0,"total":1,"returned":1,"next_offset":null},
                              {"id":"hard_gauntlet","title":"Hard Gauntlet","unlocked":$isSolvedOne,"problem_ids":${if (isSolvedOne) "[42]" else "[]"},"completed":0,"total":1,"remaining_count":1},
                              {"id":"boss_mix","title":"Boss Mix","unlocked":$isSolvedOne,"patterns":["two-pointers"],"problem_ids":[],"completed":0,"total":0,"remaining_count":0}
                            ],
                            "progress": {
                              "mastery_percent": ${if (isSolvedOne) 50 else 0},
                              "core_complete": $isSolvedOne,
                              "hard_remaining": 1
                            }
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val lockedRoadmap = catalogRepository.fetchTopicRoadmap("arrays-hashing", emptyList()).getOrThrow()
        assertFalse(lockedRoadmap.coreComplete)
        assertFalse(lockedRoadmap.hardGauntlet.unlocked)

        val lockedHardSet = catalogRepository.fetchTopicHardSet("arrays-hashing", emptyList(), mode = "hard")
        assertTrue(lockedHardSet.isFailure)
        assertEquals("HARD_SET_LOCKED", (lockedHardSet.exceptionOrNull() as ApiException).code)

        val unlockedRoadmap = catalogRepository.fetchTopicRoadmap("arrays-hashing", listOf(1)).getOrThrow()
        assertTrue(unlockedRoadmap.coreComplete)
        assertTrue(unlockedRoadmap.hardGauntlet.unlocked)
        assertEquals(listOf(42), unlockedRoadmap.hardGauntlet.problemIds)

        val unlockedHardSet = catalogRepository.fetchTopicHardSet("arrays-hashing", listOf(1), mode = "hard").getOrThrow()
        assertEquals(1, unlockedHardSet.problems.size)
        assertEquals(listOf("two-pointers", "monotonic-stack"), unlockedHardSet.problems.single().patternTwist)
        assertTrue(requestedUrls.any { it.contains("solved_bits=AQ") && !it.contains("&solved=") })
    }

    @Test
    fun `pattern sprint hides correct_pattern before submit and reveals after submit`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/manifest" -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "api_version": "1",
                            "dataset_version": 1,
                            "generated_at": "2026-12-17",
                            "total_problems": 3907,
                            "difficulty_counts": {"Easy": 1000},
                            "topic_taxonomy": [],
                            "pattern_taxonomy": [
                              {"id":"arrays-hashing","label":"Arrays & Hashing","interview_frequency":90,"interview_frequency_basis":"heuristic","problem_count":100,"difficulty_counts":{}}
                            ],
                            "related_pattern_pairs": [],
                            "roadmap_summaries": []
                          }
                        }
                        """.trimIndent()
                    )
                    path.startsWith("/api/drills/pattern-sprint") -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "seed": "sprint-1",
                            "total_available": 1,
                            "items": [
                              {
                                "id": 1,
                                "title": "Two Sum",
                                "difficulty": "Easy",
                                "options": [
                                  {"id":"arrays-hashing","label":"Arrays & Hashing"},
                                  {"id":"two-pointers","label":"Two Pointers"}
                                ],
                                "correct_pattern": "arrays-hashing"
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    path.startsWith("/api/problems/1") -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "id": 1,
                            "slug": "two-sum",
                            "title": "Two Sum",
                            "difficulty": "Easy",
                            "pattern": "arrays-hashing",
                            "topics": ["Array"],
                            "hasPythonJudge": true,
                            "statementMd": "Find two indices.",
                            "constraintsMd": "2 <= nums.length",
                            "hints": [],
                            "starterCodes": {},
                            "exampleTestCases": [],
                            "hiddenTestCases": [],
                            "solutions": [],
                            "similarSlugs": []
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val vm = track(
            PatternSprintViewModel(
                initialDrillId = null,
                initialTopic = null,
                catalogRepository = catalogRepository
            )
        )
        // Wait for Dispatchers.IO batch + statement fetch without advancing the 60s virtual timer
        val beforeSubmit = withTimeout(5_000) {
            vm.uiState.first { !it.isLoading && it.currentItem != null && !it.isFetchingStatement }
        }
        assertFalse(beforeSubmit.isLoading)
        assertNotNull(beforeSubmit.currentItem)
        assertFalse(beforeSubmit.isSubmitted)
        assertNull(beforeSubmit.revealedCorrectPatternId)
        assertNull(beforeSubmit.revealedCorrectPatternLabel)

        vm.selectPattern("arrays-hashing")
        vm.submit()

        val afterSubmit = vm.uiState.value
        assertTrue(afterSubmit.isSubmitted)
        assertEquals("arrays-hashing", afterSubmit.revealedCorrectPatternId)
        assertEquals("Arrays & Hashing", afterSubmit.revealedCorrectPatternLabel)
        assertTrue(afterSubmit.isCorrect)
    }

    @Test
    fun `parsons defaults to reveal=false and only sends reveal=true on explicit reveal request`() = runBlocking {
        val recordedParsonsUrls = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/manifest" -> MockResponse().setBody(
                        """
                        {
                          "ok": true,
                          "data": {
                            "api_version": "1",
                            "dataset_version": 1,
                            "generated_at": "2026-12-17",
                            "total_problems": 3907,
                            "difficulty_counts": {},
                            "topic_taxonomy": [],
                            "pattern_taxonomy": [],
                            "related_pattern_pairs": [],
                            "roadmap_summaries": []
                          }
                        }
                        """.trimIndent()
                    )
                    path.startsWith("/api/drills/parsons") -> {
                        recordedParsonsUrls.add(path)
                        val revealRequested = path.contains("reveal=true")
                        val correctOrderJson = if (revealRequested) {
                            ""","correct_order":["b1","b2"]"""
                        } else {
                            ""
                        }
                        MockResponse().setBody(
                            """
                            {
                              "ok": true,
                              "data": {
                                "total_available": 1,
                                "items": [
                                  {
                                    "id": "parsons-1",
                                    "problem_id": 1,
                                    "title": "Two Sum",
                                    "difficulty": "Easy",
                                    "pattern": "arrays-hashing",
                                    "language": "python",
                                    "prompt_summary_md": "Order blocks",
                                    "blocks": [
                                      {"id":"b1","code":"seen = {}","indent_level":0},
                                      {"id":"b2","code":"return []","indent_level":0}
                                    ]
                                    $correctOrderJson
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val vm = track(
            ParsonsViewModel(
                initialDrillId = null,
                initialTopic = null,
                catalogRepository = catalogRepository
            )
        )
        val initial = withTimeout(5_000) {
            vm.uiState.first { !it.isLoading && it.currentDrill != null }
        }

        assertTrue(recordedParsonsUrls.any { it.contains("reveal=false") })
        assertFalse(recordedParsonsUrls.any { it.contains("reveal=true") })
        assertNull(initial.revealedCorrectOrder)
        assertNull(initial.currentDrill?.correctOrder)

        // Checking indentation locally must NOT request reveal=true
        vm.checkIndentation()
        assertFalse(recordedParsonsUrls.any { it.contains("reveal=true") })
        assertEquals(false, vm.uiState.value.checkResult?.orderChecked)
        assertNull(vm.uiState.value.revealedCorrectOrder)

        // Explicit reveal button triggers reveal=true and verifies order
        vm.revealAndVerifySolution()
        val afterReveal = withTimeout(5_000) {
            vm.uiState.first { it.revealedCorrectOrder != null && it.checkResult?.orderChecked == true }
        }
        assertTrue(recordedParsonsUrls.any { it.contains("reveal=true") })
        assertEquals(listOf("b1", "b2"), afterReveal.revealedCorrectOrder)
        assertTrue(afterReveal.showSolution)
        assertEquals(true, afterReveal.checkResult?.orderChecked)
    }

    @Test
    fun `parsons caps API count at 5, falls back offline cleanly, and supports tap-to-swap and indent`() = runBlocking {
        val recordedParsonsUrls = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/manifest" -> MockResponse().setResponseCode(500)
                    path.startsWith("/api/drills/parsons") -> {
                        recordedParsonsUrls.add(path)
                        MockResponse()
                            .setResponseCode(400)
                            .setBody("""{"ok":false,"error":{"code":"INVALID_QUERY","message":"Backend offline or empty"}}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val vm = track(
            ParsonsViewModel(
                initialDrillId = null,
                initialTopic = null,
                catalogRepository = catalogRepository
            )
        )
        val offlineState = withTimeout(5_000) {
            vm.uiState.first { !it.isLoading && it.currentDrill != null }
        }

        // Request count is capped <= 5
        assertTrue(recordedParsonsUrls.isNotEmpty())
        assertTrue(recordedParsonsUrls.all { it.contains("count=5") })
        // Offline fallback provides drills and keeps correctOrder hidden until reveal
        assertTrue(offlineState.isOfflineFallback)
        assertNull(offlineState.revealedCorrectOrder)
        assertNull(offlineState.currentDrill?.correctOrder)

        val beforeIds = offlineState.blocks.map { it.id }
        assertTrue(beforeIds.size >= 2)
        val firstId = beforeIds[0]
        val secondId = beforeIds[1]

        // Tap-to-select then tap-to-swap
        vm.onTapBlock(firstId)
        assertEquals(firstId, vm.uiState.value.selectedBlockId)
        vm.onTapBlock(secondId)
        assertNull(vm.uiState.value.selectedBlockId)
        assertEquals(secondId, vm.uiState.value.blocks[0].id)
        assertEquals(firstId, vm.uiState.value.blocks[1].id)

        // Indent adjustment works within bounds
        val beforeIndent = vm.uiState.value.blocks.first { it.id == firstId }.userIndentLevel
        vm.adjustIndent(firstId, +1)
        assertEquals(
            (beforeIndent + 1).coerceAtMost(4),
            vm.uiState.value.blocks.first { it.id == firstId }.userIndentLevel
        )

        // Explicit reveal verifies against hidden offline solution order
        vm.revealAndVerifySolution()
        val revealed = vm.uiState.value
        assertTrue(revealed.showSolution)
        assertNotNull(revealed.revealedCorrectOrder)
        assertEquals(true, revealed.checkResult?.orderChecked)
    }

    @Test
    fun `user-friendly error formatter hides hostnames, Vercel, and raw API text`() {
        val dnsErr = UnknownHostException("Unable to resolve host \"dsa-api-ten.vercel.app\": No address associated with hostname")
        val dnsMsg = dnsErr.toUserFriendlyMessage()
        assertFalse(dnsMsg.contains("vercel", ignoreCase = true))
        assertFalse(dnsMsg.contains("dsa-api", ignoreCase = true))
        assertTrue(dnsMsg.contains("offline", ignoreCase = true))

        val ioLeak = java.io.IOException("Failed to connect to dsa-api-ten.vercel.app/1.2.3.4:443")
        val ioMsg = ioLeak.toUserFriendlyMessage("Couldn't connect right now.")
        assertFalse(ioMsg.contains("vercel", ignoreCase = true))
        assertFalse(ioMsg.contains("dsa-api", ignoreCase = true))

        val timeoutMsg = SocketTimeoutException("timeout").toUserFriendlyMessage()
        assertTrue(timeoutMsg.contains("timed out", ignoreCase = true))

        val server502 = ApiException(code = "HTTP_502", message = "Bad Gateway from Vercel", httpStatus = 502)
        val serverMsg = server502.toUserFriendlyMessage()
        assertFalse(serverMsg.contains("vercel", ignoreCase = true))
        assertTrue(serverMsg.contains("unavailable", ignoreCase = true))

        val domainMsg = ApiException(code = "HARD_SET_LOCKED", message = "Complete core stage first", httpStatus = 403)
            .toUserFriendlyMessage()
        assertEquals("Complete core stage first", domainMsg)
    }
}

private class DynamicFakeCatalogDao : CatalogDao {
    private val manifest = MutableStateFlow<ManifestMetadataEntity?>(null)
    private val summaries = MutableStateFlow<List<ProblemSummaryEntity>>(emptyList())
    private val details = MutableStateFlow<Map<String, ProblemDetailEntity>>(emptyMap())
    private val roadmaps = MutableStateFlow<List<RoadmapEntity>>(emptyList())
    private val modules = MutableStateFlow<List<RoadmapModuleEntity>>(emptyList())
    private val topicSessions = MutableStateFlow<Map<Pair<String, String>, RoadmapTopicSessionEntity>>(emptyMap())
    private val patternDrills = MutableStateFlow<List<PatternSprintEntity>>(emptyList())
    private val parsonsDrills = MutableStateFlow<List<ParsonsEntity>>(emptyList())
    private val dailies = MutableStateFlow<Map<String, DailyChallengeEntity>>(emptyMap())

    override fun observeManifest(): Flow<ManifestMetadataEntity?> = manifest
    override suspend fun getManifest(): ManifestMetadataEntity? = manifest.value
    override suspend fun getProblemCount(): Int = summaries.value.size
    override suspend fun getJudgedProblemCount(): Int = summaries.value.count { it.hasPythonJudge }
    override fun observeJudgedProblemCount(): Flow<Int> =
        summaries.map { list -> list.count { it.hasPythonJudge } }
    override fun observeJudgedDifficultyCounts(): Flow<List<CatalogDao.DifficultyJudgeCountTuple>> =
        summaries.map { list ->
            list.filter { it.hasPythonJudge }
                .groupingBy { it.difficulty }
                .eachCount()
                .map { (d, t) -> CatalogDao.DifficultyJudgeCountTuple(d, t) }
        }
    override suspend fun getProblemMetaBySlugs(slugs: List<String>): List<CatalogDao.SlugMetaTuple> =
        summaries.value.filter { it.slug in slugs }
            .map { CatalogDao.SlugMetaTuple(it.slug, it.difficulty, it.pattern) }
    override suspend fun getRandomUnsolvedJudgedSlug(excludedSlug: String?): String? =
        summaries.value.firstOrNull { it.hasPythonJudge && it.slug != excludedSlug }?.slug
    override suspend fun getRandomJudgedSlug(excludedSlug: String?): String? =
        summaries.value.firstOrNull { it.hasPythonJudge && it.slug != excludedSlug }?.slug
    override suspend fun getProblemsBySlugs(slugs: List<String>): List<ProblemSummaryEntity> =
        summaries.value.filter { it.slug in slugs }
    override suspend fun getProblemByApiId(apiId: Int): ProblemSummaryEntity? =
        summaries.value.firstOrNull { it.apiId == apiId }
    override suspend fun getProblemsByApiIds(apiIds: List<Int>): List<ProblemSummaryEntity> =
        summaries.value.filter { it.apiId != null && it.apiId in apiIds }
    override suspend fun getProblemSummary(slug: String): ProblemSummaryEntity? =
        summaries.value.firstOrNull { it.slug == slug }
    override fun observeProblemSummary(slug: String): Flow<ProblemSummaryEntity?> =
        summaries.map { list -> list.firstOrNull { it.slug == slug } }
    override fun observeSolvedApiIds(): Flow<List<Int>> = MutableStateFlow(emptyList())
    override suspend fun filterExistingSlugs(slugs: List<String>): List<String> =
        summaries.value.map { it.slug }.let { existing -> slugs.filter { it in existing } }
    override fun observeAllPatterns(): Flow<List<String>> =
        summaries.map { list -> list.map { it.pattern }.filter { it.isNotEmpty() }.distinct().sorted() }
    override suspend fun getJudgedProblems(): List<ProblemSummaryEntity> =
        summaries.value.filter { it.hasPythonJudge }
    override fun observeAllProblems(): Flow<List<ProblemSummaryEntity>> = summaries
    override fun observeFilteredProblems(
        judgeOnly: Boolean,
        difficulty: String?,
        pattern: String?,
        bookmarkedOnly: Boolean,
        statusFilter: String?
    ): Flow<List<ProblemSummaryEntity>> = summaries
    override fun searchFilteredProblems(
        ftsQuery: String,
        judgeOnly: Boolean,
        difficulty: String?,
        pattern: String?,
        bookmarkedOnly: Boolean,
        statusFilter: String?
    ): Flow<List<ProblemSummaryEntity>> = summaries
    override fun observeProblemDetail(slug: String): Flow<ProblemDetailEntity?> =
        details.map { it[slug] }
    override suspend fun getProblemDetail(slug: String): ProblemDetailEntity? = details.value[slug]
    override suspend fun getProblemDetailByApiId(apiId: Int): ProblemDetailEntity? =
        details.value.values.firstOrNull { it.apiId == apiId }
    override fun observeCachedProblemSlugs(): Flow<List<String>> =
        details.map { map -> map.values.filter { !it.isStale }.map { it.slug } }
    override suspend fun upsertProblemDetail(detail: ProblemDetailEntity) {
        details.value = details.value + (detail.slug to detail)
    }
    override fun observeRoadmaps(): Flow<List<RoadmapEntity>> = roadmaps
    override suspend fun getRoadmap(roadmapId: String): RoadmapEntity? =
        roadmaps.value.firstOrNull { it.id == roadmapId }
    override fun observeModulesForRoadmap(roadmapId: String): Flow<List<RoadmapModuleEntity>> =
        modules.map { list -> list.filter { it.roadmapId == roadmapId } }
    override suspend fun getRoadmapModule(roadmapId: String, moduleId: String): RoadmapModuleEntity? =
        modules.value.firstOrNull { it.roadmapId == roadmapId && it.moduleId == moduleId }
    override fun observeRoadmapTopicSessions(): Flow<List<RoadmapTopicSessionEntity>> =
        topicSessions.map { it.values.toList() }
    override suspend fun getRoadmapTopicSession(
        roadmapId: String,
        moduleId: String
    ): RoadmapTopicSessionEntity? = topicSessions.value[roadmapId to moduleId]
    override suspend fun upsertRoadmapTopicSession(session: RoadmapTopicSessionEntity) {
        topicSessions.value = topicSessions.value + ((session.roadmapId to session.moduleId) to session)
    }
    override suspend fun deleteRoadmapTopicSession(roadmapId: String, moduleId: String) {
        topicSessions.value = topicSessions.value - (roadmapId to moduleId)
    }
    override fun observePatternDrills(): Flow<List<PatternSprintEntity>> = patternDrills
    override suspend fun getPatternDrill(id: String): PatternSprintEntity? = null
    override fun observeParsonsDrills(): Flow<List<ParsonsEntity>> = parsonsDrills
    override suspend fun getParsonsDrill(id: String): ParsonsEntity? = null
    override fun observeDailyForDate(date: String): Flow<DailyChallengeEntity?> = dailies.map { it[date] }
    override fun observeLatestDaily(): Flow<DailyChallengeEntity?> =
        dailies.map { it.values.maxByOrNull { d -> d.date } }
    override suspend fun getDailyForDate(date: String): DailyChallengeEntity? = dailies.value[date]
    override suspend fun upsertDaily(daily: DailyChallengeEntity) {
        dailies.value = dailies.value + (daily.date to daily)
    }
    override suspend fun deleteAllSummaries() { summaries.value = emptyList() }
    override suspend fun insertSummaries(items: List<ProblemSummaryEntity>) {
        val bySlug = summaries.value.associateBy { it.slug }.toMutableMap()
        items.forEach { bySlug[it.slug] = it }
        summaries.value = bySlug.values.toList()
    }
    override suspend fun insertSummariesIgnore(items: List<ProblemSummaryEntity>) {
        val existing = summaries.value.map { it.slug }.toSet()
        summaries.value = summaries.value + items.filter { it.slug !in existing }
    }
    override suspend fun getRandomProblems(
        difficulties: List<String>,
        pattern: String?,
        judgeOnly: Boolean,
        limit: Int
    ): List<ProblemSummaryEntity> = emptyList()
    override suspend fun deleteAllRoadmaps() { roadmaps.value = emptyList() }
    override suspend fun insertRoadmaps(items: List<RoadmapEntity>) { roadmaps.value = items }
    override suspend fun deleteAllRoadmapModules() { modules.value = emptyList() }
    override suspend fun insertRoadmapModules(items: List<RoadmapModuleEntity>) { modules.value = items }
    override suspend fun deleteAllPatternDrills() { patternDrills.value = emptyList() }
    override suspend fun insertPatternDrills(items: List<PatternSprintEntity>) { patternDrills.value = items }
    override suspend fun deleteAllParsonsDrills() { parsonsDrills.value = emptyList() }
    override suspend fun insertParsonsDrills(items: List<ParsonsEntity>) { parsonsDrills.value = items }
    override suspend fun markAllProblemDetailsStale() {
        details.value = details.value.mapValues { (_, v) -> v.copy(isStale = true) }
    }
    override suspend fun upsertManifest(manifest: ManifestMetadataEntity) {
        this.manifest.value = manifest
    }
}

private class DynamicFakeUserDataDao : UserDataDao {
    private val progressMap = MutableStateFlow<Map<String, UserProgressEntity>>(emptyMap())
    private val draftMap = MutableStateFlow<Map<Pair<String, String>, CodeDraftEntity>>(emptyMap())
    private val attemptsList = MutableStateFlow<List<AttemptLogEntity>>(emptyList())
    private val mocksList = MutableStateFlow<List<MockSessionEntity>>(emptyList())

    override fun observeAllProgress(): Flow<List<UserProgressEntity>> =
        progressMap.map { it.values.toList() }
    override suspend fun getAllProgress(): List<UserProgressEntity> = progressMap.value.values.toList()
    override fun observeProgress(slug: String): Flow<UserProgressEntity?> =
        progressMap.map { it[slug] }
    override suspend fun getProgress(slug: String): UserProgressEntity? = progressMap.value[slug]
    override fun observeBookmarkedProgress(): Flow<List<UserProgressEntity>> =
        progressMap.map { m -> m.values.filter { it.isBookmarked } }
    override fun observeNotedProgress(): Flow<List<UserProgressEntity>> =
        progressMap.map { m -> m.values.filter { it.notesMd.isNotEmpty() } }
    override fun observeDueReviews(nowMillis: Long): Flow<List<UserProgressEntity>> =
        progressMap.map { m -> m.values.filter { it.nextReviewAt != null && it.nextReviewAt <= nowMillis } }
    override fun observeSolvedApiIdsDirect(): Flow<List<Int>> =
        progressMap.map { m ->
            m.values.filter { it.status == "solved" && it.apiId != null }.mapNotNull { it.apiId }.distinct()
        }
    override fun observeSolvedCount(): Flow<Int> =
        progressMap.map { m -> m.values.count { it.status == "solved" } }
    override suspend fun getSolvedApiIdsDirect(): List<Int> =
        progressMap.value.values.filter { it.status == "solved" && it.apiId != null }.mapNotNull { it.apiId }.distinct()
    override suspend fun updateProgressApiId(slug: String, apiId: Int) {
        val current = progressMap.value[slug] ?: return
        if (current.apiId == null) {
            progressMap.value = progressMap.value + (slug to current.copy(apiId = apiId))
        }
    }
    override suspend fun upsertProgress(progress: UserProgressEntity) {
        progressMap.value = progressMap.value + (progress.slug to progress)
    }
    override suspend fun upsertProgressList(items: List<UserProgressEntity>) {
        val copy = progressMap.value.toMutableMap()
        items.forEach { copy[it.slug] = it }
        progressMap.value = copy
    }
    override suspend fun getDraft(slug: String, language: String): CodeDraftEntity? =
        draftMap.value[slug to language]
    override fun observeDraft(slug: String, language: String): Flow<CodeDraftEntity?> =
        draftMap.map { it[slug to language] }
    override suspend fun getAllDrafts(): List<CodeDraftEntity> = draftMap.value.values.toList()
    override suspend fun upsertDraft(draft: CodeDraftEntity) {
        draftMap.value = draftMap.value + ((draft.slug to draft.language) to draft)
    }
    override suspend fun upsertDrafts(items: List<CodeDraftEntity>) {
        val copy = draftMap.value.toMutableMap()
        items.forEach { copy[it.slug to it.language] = it }
        draftMap.value = copy
    }
    override suspend fun deleteDraft(slug: String, language: String) {
        draftMap.value = draftMap.value - (slug to language)
    }
    override fun observeAllAttempts(): Flow<List<AttemptLogEntity>> = attemptsList
    override suspend fun getAllAttempts(): List<AttemptLogEntity> = attemptsList.value
    override fun observeAttemptsForSlug(slug: String): Flow<List<AttemptLogEntity>> =
        attemptsList.map { list -> list.filter { it.slug == slug } }
    override fun observeAttemptsForDay(epochDay: Long): Flow<List<AttemptLogEntity>> =
        attemptsList.map { list -> list.filter { it.epochDay == epochDay } }
    override suspend fun insertAttempt(attempt: AttemptLogEntity): Long {
        attemptsList.value = attemptsList.value + attempt
        return 1L
    }
    override suspend fun insertAttempts(items: List<AttemptLogEntity>) {
        attemptsList.value = attemptsList.value + items
    }
    override fun observeMockSessions(): Flow<List<MockSessionEntity>> = mocksList
    override suspend fun getAllMockSessions(): List<MockSessionEntity> = mocksList.value
    override fun observeMockSession(id: Long): Flow<MockSessionEntity?> =
        mocksList.map { list -> list.firstOrNull { it.id == id } }
    override suspend fun getMockSession(id: Long): MockSessionEntity? =
        mocksList.value.firstOrNull { it.id == id }
    override fun observeActiveMockSession(): Flow<MockSessionEntity?> =
        mocksList.map { list -> list.firstOrNull { it.completedAt == null } }
    override suspend fun upsertMockSession(session: MockSessionEntity): Long = 1L
    override suspend fun insertMockSessions(items: List<MockSessionEntity>) {}
}
