package com.example.offbyone.data.repository

import com.example.offbyone.core.database.CatalogDao
import com.example.offbyone.core.database.ProblemDetailEntity
import com.example.offbyone.core.database.ProblemSummaryEntity
import com.example.offbyone.core.database.RoadmapTopicSessionEntity
import com.example.offbyone.core.network.DsaApiService
import com.example.offbyone.core.network.IndexStreamParser
import com.example.offbyone.core.network.normalizeRelativePath
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.core.network.unwrapOrThrow
import com.example.offbyone.domain.model.ApiManifest
import com.example.offbyone.domain.model.DailyChallenge
import com.example.offbyone.domain.model.DynamicParsonsBatch
import com.example.offbyone.domain.model.DynamicPatternSprintBatch
import com.example.offbyone.domain.model.HardSetPage
import com.example.offbyone.domain.model.HealthInfo
import com.example.offbyone.domain.model.ManifestInfo
import com.example.offbyone.domain.model.ModuleDownloadProgress
import com.example.offbyone.domain.model.ParsonsDrill
import com.example.offbyone.domain.model.PatternSprintDrill
import com.example.offbyone.domain.model.ProblemDetail
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.ProblemsPage
import com.example.offbyone.domain.model.RandomProblemsBatch
import com.example.offbyone.domain.model.Roadmap
import com.example.offbyone.domain.model.RoadmapBatchLoadResult
import com.example.offbyone.domain.model.RoadmapTopicSession
import com.example.offbyone.domain.model.SmartAnalysis
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.TopicRoadmap
import com.example.offbyone.domain.util.SolvedBitmaskCodec
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Singleton
class CatalogRepository @Inject constructor(
    private val api: DsaApiService,
    private val catalogDao: CatalogDao,
    private val indexStreamParser: IndexStreamParser,
    private val json: Json
) {
    private val syncMutex = Mutex()
    private val batchLoadMutex = Mutex()
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _apiManifest = MutableStateFlow<ApiManifest?>(null)
    val apiManifest: StateFlow<ApiManifest?> = _apiManifest.asStateFlow()

    private val _latestDaily = MutableStateFlow<DailyChallenge?>(null)
    val latestDaily: StateFlow<DailyChallenge?> = _latestDaily.asStateFlow()

    fun observeManifest(): Flow<ManifestInfo?> =
        catalogDao.observeManifest().map { it?.toDomain() }

    fun observeAllPatterns(): Flow<List<String>> =
        catalogDao.observeAllPatterns()

    fun observeCachedProblemSlugs(): Flow<Set<String>> =
        catalogDao.observeCachedProblemSlugs().map { it.toSet() }

    fun observeSolvedApiIds(): Flow<Set<Int>> =
        catalogDao.observeSolvedApiIds().map { it.toSet() }

    fun observeSolvedBits(): Flow<String> =
        catalogDao.observeSolvedApiIds().map { SolvedBitmaskCodec.encode(it) }

    fun observeRoadmapTopicSessions(): Flow<Map<Pair<String, String>, RoadmapTopicSession>> =
        catalogDao.observeRoadmapTopicSessions().map { list ->
            list.associate { entity ->
                (entity.roadmapId to entity.moduleId) to entity.toDomain(json)
            }
        }

    fun observeProblems(
        query: String,
        judgeOnly: Boolean,
        difficulty: String?,
        pattern: String?,
        bookmarkedOnly: Boolean,
        statusFilter: String?
    ): Flow<List<ProblemSummary>> {
        val ftsQuery = buildFtsQuery(query)
        val source = if (ftsQuery == null) {
            catalogDao.observeFilteredProblems(
                judgeOnly = judgeOnly,
                difficulty = difficulty,
                pattern = pattern,
                bookmarkedOnly = bookmarkedOnly,
                statusFilter = statusFilter
            )
        } else {
            catalogDao.searchFilteredProblems(
                ftsQuery = ftsQuery,
                judgeOnly = judgeOnly,
                difficulty = difficulty,
                pattern = pattern,
                bookmarkedOnly = bookmarkedOnly,
                statusFilter = statusFilter
            )
        }
        return source.map { list -> list.map { it.toDomain(json) } }.flowOn(Dispatchers.Default)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeRoadmaps(): Flow<List<Roadmap>> =
        catalogDao.observeRoadmaps().flatMapLatest { roadmaps ->
            if (roadmaps.isEmpty()) {
                kotlinx.coroutines.flow.flowOf(emptyList())
            } else {
                combine(
                    roadmaps.map { roadmap ->
                        catalogDao.observeModulesForRoadmap(roadmap.id).map { modules ->
                            Roadmap(
                                id = roadmap.id,
                                title = roadmap.title,
                                audience = roadmap.audience,
                                description = roadmap.description,
                                modules = modules.map { it.toDomain(json) }
                            )
                        }
                    }
                ) { it.toList() }
            }
        }.flowOn(Dispatchers.Default)

    fun observePatternDrills(): Flow<List<PatternSprintDrill>> =
        catalogDao.observePatternDrills().map { list -> list.map { it.toDomain(json) } }.flowOn(Dispatchers.Default)

    fun observeParsonsDrills(): Flow<List<ParsonsDrill>> =
        catalogDao.observeParsonsDrills().map { list -> list.map { it.toDomain(json) } }.flowOn(Dispatchers.Default)

    fun observeProblemDetail(slug: String): Flow<ProblemDetail?> =
        catalogDao.observeProblemDetail(slug).map { entity ->
            if (entity == null) return@map null
            val rawSimilar = runCatching {
                json.decodeFromString<List<String>>(entity.similarSlugsJson)
            }.getOrDefault(emptyList())
            val validSimilar = if (rawSimilar.isEmpty()) {
                emptyList()
            } else {
                rawSimilar.distinct().chunked(500).flatMap { chunk ->
                    catalogDao.filterExistingSlugs(chunk)
                }
            }
            entity.toDomain(json, validSimilar)
        }.flowOn(Dispatchers.Default)

    fun observeProblemSummary(slug: String): Flow<ProblemSummary?> =
        catalogDao.observeProblemSummary(slug).map { it?.toDomain(json) }.flowOn(Dispatchers.Default)

    fun observeHasJudgedProblems(): Flow<Boolean> =
        catalogDao.observeJudgedProblemCount().map { it > 0 }

    fun observeJudgedDifficultyCounts(): Flow<Map<String, Int>> =
        catalogDao.observeJudgedDifficultyCounts().map { list ->
            list.associate { it.difficulty to it.total }
        }

    suspend fun getProblemMetaBySlugs(slugs: List<String>): Map<String, CatalogDao.SlugMetaTuple> =
        withContext(Dispatchers.IO) {
            if (slugs.isEmpty()) {
                emptyMap()
            } else {
                slugs.distinct().chunked(500).flatMap { chunk ->
                    catalogDao.getProblemMetaBySlugs(chunk)
                }.associateBy { it.slug }
            }
        }

    suspend fun pickRandomJudgedSlug(excludedSlug: String?): String? = withContext(Dispatchers.IO) {
        catalogDao.getRandomUnsolvedJudgedSlug(excludedSlug)
            ?: catalogDao.getRandomJudgedSlug(excludedSlug)
            ?: if (excludedSlug != null) catalogDao.getRandomJudgedSlug(null) else null
    }

    suspend fun getProblemsBySlugs(slugs: List<String>): List<ProblemSummary> =
        withContext(Dispatchers.Default) {
            if (slugs.isEmpty()) {
                emptyList()
            } else {
                slugs.distinct().chunked(500).flatMap { chunk ->
                    catalogDao.getProblemsBySlugs(chunk)
                }.map { it.toDomain(json) }
            }
        }

    suspend fun getProblemsByApiIds(apiIds: List<Int>): Map<Int, ProblemSummary> {
        val valid = apiIds.filter { it > 0 }.distinct()
        if (valid.isEmpty()) return emptyMap()
        return valid.chunked(500).flatMap { chunk ->
            catalogDao.getProblemsByApiIds(chunk)
        }.mapNotNull { entity ->
            val domain = entity.toDomain(json)
            domain.apiId?.let { it to domain }
        }.toMap()
    }

    suspend fun getProblemByApiId(apiId: Int): ProblemSummary? {
        if (apiId <= 0) return null
        return catalogDao.getProblemByApiId(apiId)?.toDomain(json)
    }

    /**
     * Resolves problem summaries by API ID from Room first, fetching any missing ones via GET /api/problems/{id}.
     */
    suspend fun resolveProblemsByApiIds(apiIds: List<Int>): Map<Int, ProblemSummary> = withContext(Dispatchers.IO) {
        val valid = apiIds.filter { it > 0 }.distinct()
        if (valid.isEmpty()) return@withContext emptyMap()
        val cached = getProblemsByApiIds(valid).toMutableMap()
        val missing = valid.filter { it !in cached }
        if (missing.isNotEmpty()) {
            val semaphore = Semaphore(4)
            val mutex = Mutex()
            coroutineScope {
                missing.map { id ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            fetchApiProblemDetail(id).onSuccess { detail ->
                                val summary = ProblemSummary(
                                    id = detail.id,
                                    slug = detail.slug,
                                    title = detail.title,
                                    difficulty = detail.difficulty,
                                    pattern = detail.pattern,
                                    topics = detail.topics,
                                    acceptanceRate = null,
                                    hasPythonJudge = detail.hasPythonJudge,
                                    detailPath = "/data/problems/${detail.slug}.json",
                                    apiId = detail.effectiveApiId,
                                    difficultyScore = detail.difficultyScore,
                                    estimatedMinutes = detail.estimatedMinutes,
                                    interviewFrequency = detail.interviewFrequency,
                                    verificationStatus = detail.verificationStatus,
                                    dataQualityStatus = detail.dataQualityStatus,
                                    qualityFlags = detail.qualityFlags
                                )
                                mutex.withLock { cached[id] = summary }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        cached
    }

    fun observeDailyChallenge(todayDate: String = LocalDate.now().toString()): Flow<DailyChallenge?> =
        combine(_latestDaily, catalogDao.observeLatestDaily()) { liveDaily, cached ->
            liveDaily ?: cached?.toDomain() ?: deterministicOfflineDaily(todayDate)
        }

    // --- Dynamic /api/* GET repository methods (explicit error handling, no silent dummy fallbacks) ---

    suspend fun fetchApiHealth(): Result<HealthInfo> = withContext(Dispatchers.IO) {
        runCatching {
            api.getApiHealth().unwrapOrThrow(json).toDomain()
        }
    }

    suspend fun fetchApiManifest(forceRefresh: Boolean = false): Result<ApiManifest> =
        withContext(Dispatchers.IO) {
            val cached = _apiManifest.value
            if (!forceRefresh && cached != null) {
                return@withContext Result.success(cached)
            }
            runCatching {
                val manifest = api.getApiManifest().unwrapOrThrow(json).toDomain()
                _apiManifest.value = manifest
                manifest
            }
        }

    suspend fun fetchApiProblems(
        topic: String? = null,
        pattern: String? = null,
        difficulty: String? = null,
        search: String? = null,
        excludeSolved: Boolean = false,
        solvedApiIds: Collection<Int> = emptyList(),
        limit: Int = 25,
        cursor: String? = null,
        fields: String? = DEFAULT_API_PROBLEM_FIELDS
    ): Result<ProblemsPage> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedBits = SolvedBitmaskCodec.encodeOrNull(solvedApiIds)
            val dto = api.getApiProblems(
                topic = topic?.takeIf { it.isNotBlank() },
                pattern = pattern?.takeIf { it.isNotBlank() },
                difficulty = difficulty?.takeIf { it.isNotBlank() },
                search = search?.trim()?.takeIf { it.isNotEmpty() },
                excludeSolved = if (excludeSolved) true else null,
                solvedBits = encodedBits,
                limit = limit.coerceIn(1, 100),
                cursor = cursor?.takeIf { it.isNotBlank() },
                fields = fields
            ).unwrapOrThrow(json)

            if (dto.problems.isNotEmpty()) {
                val slugs = dto.problems.mapNotNull { it.slug.takeIf(String::isNotBlank) }
                val existingBySlug = if (slugs.isEmpty()) {
                    emptyMap()
                } else {
                    catalogDao.getProblemsBySlugs(slugs).associateBy { it.slug }
                }
                val entities = dto.problems
                    .filter { it.slug.isNotBlank() }
                    .map { it.toEntity(json, existingBySlug[it.slug]) }
                if (entities.isNotEmpty()) {
                    catalogDao.insertSummaries(entities)
                }
            }
            dto.toDomain()
        }
    }

    suspend fun fetchApiProblemDetail(
        id: Int,
        fields: String? = null
    ): Result<ProblemDetail> = withContext(Dispatchers.IO) {
        runCatching {
            val dto = api.getApiProblemDetail(id = id, fields = fields).unwrapOrThrow(json)
            val entity = dto.toEntity(json, fetchedAt = System.currentTimeMillis(), isDynamicApiId = true)
            catalogDao.upsertProblemDetail(entity)
            upsertSummaryFromDetail(entity)
            toDomainWithValidSimilar(entity)
        }
    }

    suspend fun fetchSmartAnalyze(
        solvedApiIds: Collection<Int>,
        fields: String? = null,
        recommendationLimit: Int = 5
    ): Result<SmartAnalysis> = withContext(Dispatchers.IO) {
        runCatching {
            val bits = SolvedBitmaskCodec.encodeOrNull(solvedApiIds)
            val analysis = api.getSmartAnalyze(
                solvedBits = bits,
                fields = fields,
                recommendationLimit = recommendationLimit.coerceIn(1, 25)
            ).unwrapOrThrow(json).toDomain()

            // Persist API IDs of recommended problems so tapping them can fetch /api/problems/{id}
            if (analysis.topRecommendations.isNotEmpty()) {
                val slugs = analysis.topRecommendations.map { it.slug }.filter { it.isNotBlank() }
                val existing = if (slugs.isEmpty()) emptyMap() else catalogDao.getProblemsBySlugs(slugs).associateBy { it.slug }
                val entities = analysis.topRecommendations.mapNotNull { rec ->
                    if (rec.slug.isBlank()) return@mapNotNull null
                    val prev = existing[rec.slug]
                    ProblemSummaryEntity(
                        slug = rec.slug,
                        id = prev?.id ?: rec.id,
                        title = rec.title.ifBlank { prev?.title.orEmpty() },
                        difficulty = rec.difficulty.ifBlank { prev?.difficulty ?: "Easy" },
                        pattern = rec.primaryPattern.ifBlank { prev?.pattern.orEmpty() },
                        topicsJson = prev?.topicsJson ?: "[]",
                        topicsSearchable = prev?.topicsSearchable ?: "",
                        acceptanceRate = prev?.acceptanceRate,
                        hasPythonJudge = prev?.hasPythonJudge ?: false,
                        detailPath = prev?.detailPath?.takeIf { it.isNotBlank() } ?: "/data/problems/${rec.slug}.json",
                        apiId = rec.id.takeIf { it > 0 } ?: prev?.apiId,
                        difficultyScore = rec.difficultyScore ?: prev?.difficultyScore,
                        estimatedMinutes = rec.estimatedMinutes ?: prev?.estimatedMinutes,
                        interviewFrequency = prev?.interviewFrequency,
                        verificationStatus = prev?.verificationStatus.orEmpty(),
                        dataQualityStatus = prev?.dataQualityStatus.orEmpty(),
                        qualityFlagsJson = prev?.qualityFlagsJson ?: "[]"
                    )
                }
                if (entities.isNotEmpty()) catalogDao.insertSummaries(entities)
            }
            analysis
        }
    }

    suspend fun fetchTopicRoadmap(
        topic: String,
        solvedApiIds: Collection<Int>,
        limit: Int = 20,
        offset: Int = 0
    ): Result<TopicRoadmap> = withContext(Dispatchers.IO) {
        runCatching {
            val bits = SolvedBitmaskCodec.encodeOrNull(solvedApiIds)
            api.getApiRoadmapTopic(
                topic = topic,
                solvedBits = bits,
                limit = limit.coerceIn(1, 50),
                offset = offset.coerceAtLeast(0)
            ).unwrapOrThrow(json).toDomain()
        }
    }

    suspend fun fetchTopicHardSet(
        topic: String,
        solvedApiIds: Collection<Int>,
        mode: String = "hard",
        limit: Int = 20,
        offset: Int = 0
    ): Result<HardSetPage> = withContext(Dispatchers.IO) {
        runCatching {
            val bits = SolvedBitmaskCodec.encodeOrNull(solvedApiIds)
            val page = api.getApiRoadmapHardSet(
                topic = topic,
                solvedBits = bits,
                mode = mode,
                limit = limit.coerceIn(1, 50),
                offset = offset.coerceAtLeast(0)
            ).unwrapOrThrow(json).toDomain()

            if (page.problems.isNotEmpty()) {
                val slugs = page.problems.mapNotNull { it.slug.takeIf(String::isNotBlank) }
                val existing = if (slugs.isEmpty()) emptyMap() else catalogDao.getProblemsBySlugs(slugs).associateBy { it.slug }
                val entities = page.problems.mapNotNull { p ->
                    if (p.slug.isBlank()) return@mapNotNull null
                    val prev = existing[p.slug]
                    ProblemSummaryEntity(
                        slug = p.slug,
                        id = prev?.id ?: p.id,
                        title = p.title.ifBlank { prev?.title.orEmpty() },
                        difficulty = p.difficulty.ifBlank { prev?.difficulty ?: "Hard" },
                        pattern = p.primaryPattern.ifBlank { prev?.pattern.orEmpty() },
                        topicsJson = prev?.topicsJson ?: "[]",
                        topicsSearchable = prev?.topicsSearchable ?: "",
                        acceptanceRate = prev?.acceptanceRate,
                        hasPythonJudge = prev?.hasPythonJudge ?: false,
                        detailPath = prev?.detailPath?.takeIf { it.isNotBlank() } ?: "/data/problems/${p.slug}.json",
                        apiId = p.id.takeIf { it > 0 } ?: prev?.apiId,
                        difficultyScore = p.difficultyScore ?: prev?.difficultyScore,
                        estimatedMinutes = p.estimatedMinutes ?: prev?.estimatedMinutes,
                        interviewFrequency = p.interviewFrequency ?: prev?.interviewFrequency,
                        verificationStatus = prev?.verificationStatus.orEmpty(),
                        dataQualityStatus = prev?.dataQualityStatus.orEmpty(),
                        qualityFlagsJson = prev?.qualityFlagsJson ?: "[]"
                    )
                }
                if (entities.isNotEmpty()) catalogDao.insertSummaries(entities)
            }
            page
        }
    }

    suspend fun fetchDynamicPatternSprint(
        topic: String? = null,
        difficulty: String? = null,
        count: Int = 5,
        seed: String? = null,
        solvedApiIds: Collection<Int> = emptyList()
    ): Result<DynamicPatternSprintBatch> = withContext(Dispatchers.IO) {
        runCatching {
            val bits = SolvedBitmaskCodec.encodeOrNull(solvedApiIds)
            api.getApiPatternSprint(
                topic = topic?.takeIf { it.isNotBlank() },
                difficulty = difficulty?.takeIf { it.isNotBlank() },
                count = count.coerceIn(1, 25),
                seed = seed?.takeIf { it.isNotBlank() },
                solvedBits = bits
            ).unwrapOrThrow(json).toDomain()
        }
    }

    suspend fun fetchDynamicParsons(
        topic: String? = null,
        count: Int = 5,
        reveal: Boolean = false
    ): Result<DynamicParsonsBatch> = withContext(Dispatchers.IO) {
        runCatching {
            api.getApiParsons(
                topic = topic?.takeIf { it.isNotBlank() },
                count = count.coerceIn(1, 5),
                reveal = reveal
            ).unwrapOrThrow(json).toDomain()
        }
    }

    suspend fun fetchApiDaily(): Result<DailyChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val dto = api.getApiDaily().unwrapOrThrow(json)
            val daily = dto.toDomain()
            _latestDaily.value = daily
            if (daily.problemSlug.isNotBlank() && daily.date.isNotBlank()) {
                catalogDao.upsertDaily(dto.toEntity(System.currentTimeMillis()))
            }
            // Cache API IDs for daily & hard bonus
            val itemsToCache = listOfNotNull(
                dto.problem.takeIf { it.slug.isNotBlank() }?.let {
                    Triple(it.id, it.slug, it.title) to Triple(it.difficulty, it.primaryPattern, it.difficultyScore to it.estimatedMinutes)
                },
                dto.hardBonus?.takeIf { it.slug.isNotBlank() }?.let {
                    Triple(it.id, it.slug, it.title) to Triple(it.difficulty, it.primaryPattern, it.difficultyScore to it.estimatedMinutes)
                }
            )
            if (itemsToCache.isNotEmpty()) {
                val slugs = itemsToCache.map { it.first.second }
                val existing = catalogDao.getProblemsBySlugs(slugs).associateBy { it.slug }
                val entities = itemsToCache.map { (idSlugTitle, diffPatScores) ->
                    val (id, slug, title) = idSlugTitle
                    val (diff, pat, scores) = diffPatScores
                    val prev = existing[slug]
                    ProblemSummaryEntity(
                        slug = slug,
                        id = prev?.id ?: id,
                        title = title.ifBlank { prev?.title.orEmpty() },
                        difficulty = diff.ifBlank { prev?.difficulty ?: "Easy" },
                        pattern = pat.ifBlank { prev?.pattern.orEmpty() },
                        topicsJson = prev?.topicsJson ?: "[]",
                        topicsSearchable = prev?.topicsSearchable ?: "",
                        acceptanceRate = prev?.acceptanceRate,
                        hasPythonJudge = prev?.hasPythonJudge ?: false,
                        detailPath = prev?.detailPath?.takeIf { it.isNotBlank() } ?: "/data/problems/$slug.json",
                        apiId = id.takeIf { it > 0 } ?: prev?.apiId,
                        difficultyScore = scores.first ?: prev?.difficultyScore,
                        estimatedMinutes = scores.second ?: prev?.estimatedMinutes,
                        interviewFrequency = prev?.interviewFrequency,
                        verificationStatus = prev?.verificationStatus.orEmpty(),
                        dataQualityStatus = prev?.dataQualityStatus.orEmpty(),
                        qualityFlagsJson = prev?.qualityFlagsJson ?: "[]"
                    )
                }
                catalogDao.insertSummaries(entities)
            }
            daily
        }
    }

    // --- Offline catalog sync & legacy /data/* support ---

    suspend fun syncIfNeeded(force: Boolean = false): Result<ManifestInfo> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            _syncState.value = SyncState.Syncing("Checking manifest…")
            try {
                val manifest = api.getManifest()
                val localManifest = catalogDao.getManifest()
                val needsCatalogSync = force ||
                    localManifest == null ||
                    manifest.version > localManifest.version ||
                    manifest.generatedAt != localManifest.generatedAt ||
                    catalogDao.getProblemCount() == 0

                if (needsCatalogSync) {
                    _syncState.value = SyncState.Syncing("Downloading catalog…")

                    // Download all catalog files first so a failed sync leaves existing Room data intact
                    val summaryEntities = mutableListOf<ProblemSummaryEntity>()
                    api.downloadStream(normalizeRelativePath(manifest.files.index))
                        .use { body ->
                            body.byteStream().use { stream ->
                                indexStreamParser.parseIndexStream(stream) { chunk ->
                                    summaryEntities.addAll(chunk.map { it.toEntity(json, fromDynamicEndpoint = false) })
                                }
                            }
                        }

                    val roadmapsDto = api.getRoadmaps(normalizeRelativePath(manifest.files.roadmaps))
                    val patternDrillsDto = api.getPatternSprint(normalizeRelativePath(manifest.files.patternSprint))
                    val parsonsDrillsDto = api.getParsons(normalizeRelativePath(manifest.files.parsons))

                    val now = System.currentTimeMillis()
                    val roadmapEntities = roadmapsDto.map { it.toEntity() }
                    val moduleEntities = roadmapsDto.flatMap { rm ->
                        rm.modules.map { mod -> mod.toEntity(rm.id, json) }
                    }
                    val patternEntities = patternDrillsDto.map { it.toEntity(json) }
                    val parsonsEntities = parsonsDrillsDto.map { it.toEntity(json) }
                    val manifestEntity = manifest.toEntity(now)

                    _syncState.value = SyncState.Syncing("Saving offline catalog…")
                    catalogDao.replaceCatalogAtomically(
                        manifest = manifestEntity,
                        summaries = summaryEntities,
                        roadmaps = roadmapEntities,
                        modules = moduleEntities,
                        patternDrills = patternEntities,
                        parsonsDrills = parsonsEntities
                    )
                }

                // Refresh daily and dynamic manifest silently without failing catalog sync
                refreshDailySilently()
                runCatching { fetchApiManifest(forceRefresh = needsCatalogSync) }

                val updatedManifest = catalogDao.getManifest()?.toDomain()
                    ?: manifest.toEntity(System.currentTimeMillis()).toDomain()
                _syncState.value = SyncState.Success(
                    upToDate = !needsCatalogSync,
                    totalProblems = updatedManifest.totalProblems
                )
                Result.success(updatedManifest)
            } catch (e: Throwable) {
                val stillHasCatalog = catalogDao.getProblemCount() > 0
                _syncState.value = SyncState.Error(
                    message = e.toUserFriendlyMessage("Unable to sync offline catalog. Check your connection and try again."),
                    hasCachedCatalog = stillHasCatalog
                )
                Result.failure(e)
            }
        }
    }

    suspend fun refreshDailySilently() {
        withContext(Dispatchers.IO) {
            runCatching {
                val dailyDto = api.getDaily().unwrapOrThrow(json)
                val daily = dailyDto.toDomain()
                _latestDaily.value = daily
                if (daily.problemSlug.isNotBlank() && daily.date.isNotBlank()) {
                    catalogDao.upsertDaily(dailyDto.toEntity(System.currentTimeMillis()))
                }
            }
        }
    }

    suspend fun getRandomProblems(
        count: Int = 10,
        audience: String? = null,
        pattern: String? = null,
        difficulty: String? = null,
        judgeOnlyFallback: Boolean = false
    ): Result<RandomProblemsBatch> = withContext(Dispatchers.IO) {
        val safeCount = count.coerceIn(1, 50)
        val cleanPattern = pattern?.trim()?.takeIf { it.isNotEmpty() }
        val cleanDifficulty = difficulty?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAudience = audience?.trim()?.takeIf { it.isNotEmpty() }
        try {
            val response = api.getRandomProblems(
                count = safeCount,
                audience = cleanAudience,
                pattern = cleanPattern,
                difficulty = cleanDifficulty
            ).unwrapOrThrow(json)
            val entities = response.problems.map { it.toEntity(json, fromDynamicEndpoint = true) }
            if (entities.isNotEmpty()) {
                catalogDao.insertSummaries(entities)
            }
            val domain = entities.map { it.toDomain(json) }
            if (domain.isNotEmpty()) {
                Result.success(
                    RandomProblemsBatch(
                        totalAvailable = response.totalAvailable.coerceAtLeast(domain.size),
                        problems = domain,
                        isOfflineFallback = false
                    )
                )
            } else {
                fallbackRandomProblems(
                    count = safeCount,
                    audience = cleanAudience,
                    pattern = cleanPattern,
                    difficulty = cleanDifficulty,
                    judgeOnly = judgeOnlyFallback,
                    cause = IllegalStateException("Empty random response")
                )
            }
        } catch (e: Throwable) {
            fallbackRandomProblems(
                count = safeCount,
                audience = cleanAudience,
                pattern = cleanPattern,
                difficulty = cleanDifficulty,
                judgeOnly = judgeOnlyFallback,
                cause = e
            )
        }
    }

    private suspend fun fallbackRandomProblems(
        count: Int,
        audience: String?,
        pattern: String?,
        difficulty: String?,
        judgeOnly: Boolean,
        cause: Throwable
    ): Result<RandomProblemsBatch> {
        val difficulties = when {
            difficulty != null -> listOf(difficulty)
            audience.equals("student", ignoreCase = true) -> listOf("Easy", "Medium")
            audience.equals("professional", ignoreCase = true) ||
                audience.equals("pro", ignoreCase = true) -> listOf("Medium", "Hard")
            else -> listOf("Easy", "Medium", "Hard")
        }
        val sampled = catalogDao.getRandomProblems(
            difficulties = difficulties,
            pattern = pattern,
            judgeOnly = judgeOnly,
            limit = count
        )
        return if (sampled.isNotEmpty()) {
            Result.success(
                RandomProblemsBatch(
                    totalAvailable = sampled.size,
                    problems = sampled.map { it.toDomain(json) },
                    isOfflineFallback = true
                )
            )
        } else {
            Result.failure(cause)
        }
    }

    suspend fun getOrFetchProblemDetail(
        slug: String,
        fallbackDetailPath: String? = null,
        preferFallbackPath: Boolean = false,
        apiId: Int? = null
    ): Result<ProblemDetail> = withContext(Dispatchers.IO) {
        val cached = if (slug.isNotBlank()) {
            catalogDao.getProblemDetail(slug)
        } else {
            apiId?.let { catalogDao.getProblemDetailByApiId(it) }
        }
        if (cached != null && !cached.isStale) {
            // Prefer returning cached only if it already has smartContext/apiId or we have no apiId to enrich
            if (cached.smartContextJson != null || (apiId == null && cached.apiId == null)) {
                return@withContext Result.success(toDomainWithValidSimilar(cached))
            }
        }
        try {
            val summary = if (slug.isNotBlank()) catalogDao.getProblemSummary(slug) else null
            val resolvedApiId = apiId?.takeIf { it > 0 } ?: summary?.apiId?.takeIf { it > 0 }
            if (resolvedApiId != null && !preferFallbackPath) {
                val dynamicRes = fetchApiProblemDetail(resolvedApiId)
                if (dynamicRes.isSuccess) return@withContext dynamicRes
                if (cached != null) return@withContext Result.success(toDomainWithValidSimilar(cached))
                return@withContext dynamicRes
            }

            val resolvedPath = if (preferFallbackPath && !fallbackDetailPath.isNullOrBlank()) {
                fallbackDetailPath
            } else {
                summary?.detailPath?.takeIf { it.isNotBlank() }
                    ?: fallbackDetailPath?.takeIf { it.isNotBlank() }
                    ?: "data/problems/$slug.json"
            }
            val path = normalizeRelativePath(resolvedPath)
            val dto = api.getProblemDetail(path)
            val entity = dto.toEntity(json, System.currentTimeMillis(), isDynamicApiId = dto.smartContext != null || dto.sourceId != null)
            catalogDao.upsertProblemDetail(entity)
            Result.success(toDomainWithValidSimilar(entity))
        } catch (e: Throwable) {
            if (cached != null) {
                Result.success(toDomainWithValidSimilar(cached))
            } else {
                Result.failure(e)
            }
        }
    }

    suspend fun ensureProblemDetailsLoaded(slugs: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        if (slugs.isEmpty()) return@withContext Result.success(0)
        val distinctSlugs = slugs.distinct()
        val summariesBySlug = getProblemsBySlugs(distinctSlugs).associateBy { it.slug }
        val targets = distinctSlugs.map { slug ->
            slug to summariesBySlug[slug]?.detailPath?.takeIf { it.isNotBlank() }
        }
        val failed = prefetchProblemDetailsInternal(targets, preferProvidedPath = false)
        if (failed.isEmpty()) {
            Result.success(targets.size)
        } else {
            Result.failure(
                IllegalStateException("Unable to load ${failed.size} problem detail(s). Check your connection and retry.")
            )
        }
    }

    suspend fun loadNextRoadmapBatch(
        roadmapId: String,
        moduleId: String,
        seedGenerator: () -> String = { kotlin.random.Random.nextInt(100_000_000, 999_999_999).toString() }
    ): Result<RoadmapBatchLoadResult> = batchLoadMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val roadmap = catalogDao.getRoadmap(roadmapId)
                    ?: return@withContext Result.failure(IllegalStateException("Roadmap not found"))
                val module = catalogDao.getRoadmapModule(roadmapId, moduleId)
                    ?: return@withContext Result.failure(IllegalStateException("Module not found"))

                val initialSlugs = runCatching {
                    json.decodeFromString<List<String>>(module.problemSlugsJson)
                }.getOrDefault(emptyList())
                val existingSession = catalogDao.getRoadmapTopicSession(roadmapId, moduleId)
                val existingExtraSlugs = existingSession?.let {
                    runCatching { json.decodeFromString<List<String>>(it.extraSlugsJson) }.getOrDefault(emptyList())
                }.orEmpty()

                if (existingSession != null && !existingSession.hasMore) {
                    return@withContext Result.success(
                        RoadmapBatchLoadResult(
                            addedSlugs = emptyList(),
                            allExtraSlugs = existingExtraSlugs,
                            hasMore = false,
                            nextOffset = existingSession.nextOffset
                        )
                    )
                }

                val seed = if (existingSession == null || existingSession.seed.isBlank()) {
                    seedGenerator()
                } else {
                    existingSession.seed
                }
                val offset = if (existingSession == null || existingSession.seed.isBlank()) {
                    0
                } else {
                    existingSession.nextOffset
                }
                val excludeParam = initialSlugs.takeIf { it.isNotEmpty() }?.joinToString(",")
                val count = module.batchSize.coerceAtLeast(1)

                val response = api.getRandomProblems(
                    count = count,
                    audience = roadmap.audience.takeIf { it.isNotBlank() },
                    pattern = module.pattern.takeIf { it.isNotBlank() },
                    exclude = excludeParam,
                    seed = seed,
                    offset = offset
                ).unwrapOrThrow(json)

                val seen = (initialSlugs + existingExtraSlugs).toMutableSet()
                val uniqueProblems = response.problems.filter { dto ->
                    dto.slug.isNotBlank() && seen.add(dto.slug)
                }

                if (response.problems.isNotEmpty()) {
                    catalogDao.insertSummaries(response.problems.map { it.toEntity(json, fromDynamicEndpoint = true) })
                }

                val failedDetailSlugs = if (uniqueProblems.isNotEmpty()) {
                    prefetchProblemDetailsInternal(
                        uniqueProblems.map { dto ->
                            dto.slug to dto.detailPath.takeIf { it.isNotBlank() }
                        },
                        preferProvidedPath = true
                    )
                } else {
                    emptyList()
                }

                val returnedNoNewProblems = response.problems.isEmpty() || uniqueProblems.isEmpty()
                val nextHasMore = !returnedNoNewProblems && (response.hasMore == true)
                val nextOffsetValue = response.nextOffset ?: (offset + response.problems.size)
                val updatedExtraSlugs = existingExtraSlugs + uniqueProblems.map { it.slug }

                catalogDao.upsertRoadmapTopicSession(
                    RoadmapTopicSessionEntity(
                        roadmapId = roadmapId,
                        moduleId = moduleId,
                        pattern = module.pattern,
                        audience = roadmap.audience,
                        seed = seed,
                        nextOffset = nextOffsetValue,
                        extraSlugsJson = json.encodeToString(updatedExtraSlugs),
                        hasMore = nextHasMore,
                        updatedAt = System.currentTimeMillis()
                    )
                )

                Result.success(
                    RoadmapBatchLoadResult(
                        addedSlugs = uniqueProblems.map { it.slug },
                        allExtraSlugs = updatedExtraSlugs,
                        hasMore = nextHasMore,
                        nextOffset = nextOffsetValue,
                        failedDetailSlugs = failedDetailSlugs
                    )
                )
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    private suspend fun prefetchProblemDetailsInternal(
        targets: List<Pair<String, String?>>,
        preferProvidedPath: Boolean
    ): List<String> = coroutineScope {
        if (targets.isEmpty()) return@coroutineScope emptyList()
        val semaphore = Semaphore(3)
        val mutex = Mutex()
        val failed = mutableListOf<String>()
        targets.map { (slug, path) ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val result = getOrFetchProblemDetail(
                        slug = slug,
                        fallbackDetailPath = path,
                        preferFallbackPath = preferProvidedPath
                    )
                    if (result.isFailure) {
                        mutex.withLock { failed.add(slug) }
                    }
                }
            }
        }.awaitAll()
        failed
    }

    fun downloadModuleProblems(roadmapId: String, moduleId: String): Flow<ModuleDownloadProgress> = channelFlow {
        val module = catalogDao.getRoadmapModule(roadmapId, moduleId)
        if (module == null) {
            send(ModuleDownloadProgress(roadmapId, moduleId, 0, 0, isRunning = false, error = "Module not found"))
            return@channelFlow
        }
        val initialSlugs = runCatching { json.decodeFromString<List<String>>(module.problemSlugsJson) }
            .getOrDefault(emptyList())
        val extraSlugs = catalogDao.getRoadmapTopicSession(roadmapId, moduleId)?.let { session ->
            runCatching { json.decodeFromString<List<String>>(session.extraSlugsJson) }
                .getOrDefault(emptyList())
        }.orEmpty()
        val slugs = (initialSlugs + extraSlugs).distinct()
        if (slugs.isEmpty()) {
            send(ModuleDownloadProgress(roadmapId, moduleId, 0, 0, isRunning = false))
            return@channelFlow
        }

        var completed = 0
        var firstError: String? = null
        send(ModuleDownloadProgress(roadmapId, moduleId, 0, slugs.size, isRunning = true))

        val semaphore = Semaphore(3)
        val mutex = Mutex()
        coroutineScope {
            slugs.map { slug ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val result = getOrFetchProblemDetail(slug)
                        mutex.withLock {
                            completed++
                            if (result.isFailure && firstError == null) {
                                firstError = result.exceptionOrNull()?.message ?: "Download failed"
                            }
                            send(
                                ModuleDownloadProgress(
                                    roadmapId = roadmapId,
                                    moduleId = moduleId,
                                    completed = completed,
                                    total = slugs.size,
                                    isRunning = completed < slugs.size,
                                    error = firstError
                                )
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun upsertSummaryFromDetail(entity: ProblemDetailEntity) {
        if (entity.slug.isBlank()) return
        val existing = catalogDao.getProblemSummary(entity.slug)
        val decodedTopics = runCatching { json.decodeFromString<List<String>>(entity.topicsJson) }
            .getOrDefault(emptyList())
        catalogDao.insertSummaries(
            listOf(
                ProblemSummaryEntity(
                    slug = entity.slug,
                    id = existing?.id ?: entity.id,
                    title = entity.title,
                    difficulty = entity.difficulty,
                    pattern = entity.pattern,
                    topicsJson = entity.topicsJson,
                    topicsSearchable = decodedTopics.joinToString(" "),
                    acceptanceRate = existing?.acceptanceRate,
                    hasPythonJudge = entity.hasPythonJudge,
                    detailPath = existing?.detailPath?.takeIf { it.isNotBlank() }
                        ?: "/data/problems/${entity.slug}.json",
                    apiId = entity.apiId ?: existing?.apiId,
                    difficultyScore = entity.difficultyScore ?: existing?.difficultyScore,
                    estimatedMinutes = entity.estimatedMinutes ?: existing?.estimatedMinutes,
                    interviewFrequency = entity.interviewFrequency ?: existing?.interviewFrequency,
                    verificationStatus = entity.verificationStatus.ifBlank { existing?.verificationStatus.orEmpty() },
                    dataQualityStatus = entity.dataQualityStatus.ifBlank { existing?.dataQualityStatus.orEmpty() },
                    qualityFlagsJson = entity.qualityFlagsJson.ifBlank { existing?.qualityFlagsJson ?: "[]" }
                )
            )
        )
    }

    private suspend fun deterministicOfflineDaily(dateStr: String): DailyChallenge? {
        val judged = catalogDao.getJudgedProblems()
        if (judged.isEmpty()) return null
        val index = Math.floorMod(dateStr.hashCode(), judged.size)
        val chosen = judged[index]
        return DailyChallenge(
            date = dateStr,
            problemSlug = chosen.slug,
            title = chosen.title,
            difficulty = chosen.difficulty,
            pattern = chosen.pattern,
            isOfflineFallback = true,
            apiId = chosen.apiId
        )
    }

    private suspend fun toDomainWithValidSimilar(entity: ProblemDetailEntity): ProblemDetail {
        val rawSimilar = runCatching {
            json.decodeFromString<List<String>>(entity.similarSlugsJson)
        }.getOrDefault(emptyList())
        val validSimilar = if (rawSimilar.isEmpty()) {
            emptyList()
        } else {
            catalogDao.filterExistingSlugs(rawSimilar)
        }
        return entity.toDomain(json, validSimilar)
    }

    companion object {
        const val DEFAULT_API_PROBLEM_FIELDS =
            "id,slug,title,difficulty,primary_pattern,topics,difficulty_score,estimated_minutes,interview_frequency,has_python_judge,verification_status,data_quality_status,quality_flags"

        fun buildFtsQuery(raw: String): String? {
            val tokens = raw.trim()
                .split(Regex("\\s+"))
                .map { token -> token.replace(Regex("[^A-Za-z0-9_]"), "") }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "$it*" }
        }
    }
}
