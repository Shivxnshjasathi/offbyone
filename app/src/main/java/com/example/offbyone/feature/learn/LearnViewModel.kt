package com.example.offbyone.feature.learn

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.data.preferences.AppPreferences
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.model.ApiManifest
import com.example.offbyone.domain.model.HardSetPage
import com.example.offbyone.domain.model.HardSetProblem
import com.example.offbyone.domain.model.ModuleDownloadProgress
import com.example.offbyone.domain.model.PatternTaxonomyItem
import com.example.offbyone.domain.model.ProblemStatus
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.Roadmap
import com.example.offbyone.domain.model.RoadmapModule
import com.example.offbyone.domain.model.RoadmapTopicSession
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.TopicRoadmap
import com.example.offbyone.domain.model.UserProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LearnMode {
    STUDY_PLAN,
    TOPIC_TRACKS
}

@Immutable
data class ModuleProgressStats(
    val solvedCount: Int = 0,
    val cachedCount: Int = 0,
    val totalCount: Int = 0,
    val batchSize: Int = 8,
    val totalProblemCount: Int = 0,
    val isCurrentBatchComplete: Boolean = false,
    val hasMoreProblems: Boolean = false,
    val canLoadMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val isExhausted: Boolean = false,
    val isPrefetchingDetails: Boolean = false,
    val detailPrefetchError: String? = null
)

@Immutable
data class StudyPlanModuleUi(
    val module: RoadmapModule,
    val displaySlugs: List<String>,
    val stats: ModuleProgressStats,
    val downloadProgress: ModuleDownloadProgress? = null
)

@Immutable
data class LearnUiState(
    val mode: LearnMode = LearnMode.STUDY_PLAN,
    val selectedAudience: String = "student",
    val activeRoadmap: Roadmap? = null,
    val roadmapsCount: Int = 0,
    val studyPlanModules: List<StudyPlanModuleUi> = emptyList(),
    val studyPlanSolvedCount: Int = 0,
    val studyPlanTotalCount: Int = 0,
    val expandedModuleId: String? = null,
    val expandedConceptModuleId: String? = null,
    val problemsBySlug: Map<String, ProblemSummary> = emptyMap(),
    val progressBySlug: Map<String, UserProgress> = emptyMap(),
    val availableTopics: List<PatternTaxonomyItem> = emptyList(),
    val selectedTopicId: String = "arrays-hashing",
    val isTopicLoading: Boolean = true,
    val topicError: String? = null,
    val topicRoadmap: TopicRoadmap? = null,
    val offlineFallbackProblems: List<ProblemSummary> = emptyList(),
    val isOfflineTopicFallback: Boolean = false,
    val practiceMediumIds: List<Int> = emptyList(),
    val practiceMediumNextOffset: Int? = null,
    val isLoadingMoreMedium: Boolean = false,
    val mediumLoadError: String? = null,
    val hardSetPage: HardSetPage? = null,
    val hardSetProblems: List<HardSetProblem> = emptyList(),
    val isHardSetLoading: Boolean = false,
    val isLoadingMoreHard: Boolean = false,
    val hardSetError: String? = null,
    val bossSetPage: HardSetPage? = null,
    val bossSetProblems: List<HardSetProblem> = emptyList(),
    val isBossSetLoading: Boolean = false,
    val isLoadingMoreBoss: Boolean = false,
    val bossSetError: String? = null,
    val problemsByApiId: Map<Int, ProblemSummary> = emptyMap(),
    val solvedApiIds: Set<Int> = emptySet(),
    val cachedSlugs: Set<String> = emptySet(),
    val showGuidance: Boolean = false,
    val manifestError: String? = null,
    val syncState: SyncState = SyncState.Idle
)

@HiltViewModel
class LearnViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    userDataRepository: UserDataRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val learnMode = MutableStateFlow(LearnMode.STUDY_PLAN)
    private val selectedTopicId = MutableStateFlow("arrays-hashing")
    private val showGuidance = MutableStateFlow(false)
    private val expandedModuleId = MutableStateFlow<String?>(null)
    private val expandedConceptModuleId = MutableStateFlow<String?>(null)
    private val dynamicState = MutableStateFlow(DynamicRoadmapState())
    private val problemsByApiId = MutableStateFlow<Map<Int, ProblemSummary>>(emptyMap())
    private val studyPlanProblemsBySlug = MutableStateFlow<Map<String, ProblemSummary>>(emptyMap())
    private val moduleActionStates = MutableStateFlow<Map<String, ModuleActionState>>(emptyMap())
    private val downloadStates = MutableStateFlow<Map<String, ModuleDownloadProgress>>(emptyMap())

    private var latestSolvedIds: Set<Int> = emptySet()
    private var loadTopicJob: Job? = null
    private var loadHardJob: Job? = null
    private var loadBossJob: Job? = null

    private val localSignalsFlow = combine(
        catalogRepository.apiManifest,
        catalogRepository.observeSolvedApiIds(),
        catalogRepository.observeCachedProblemSlugs(),
        catalogRepository.syncState,
        catalogRepository.observeAllPatterns()
    ) { apiManifest, solvedIds, cachedSlugs, syncState, localPatterns ->
        LocalSignalsBundle(apiManifest, solvedIds, cachedSlugs, syncState, localPatterns)
    }

    private val studyPlanBundleFlow = combine(
        appPreferences.selectedAudience,
        catalogRepository.observeRoadmaps(),
        catalogRepository.observeRoadmapTopicSessions(),
        userDataRepository.observeAllProgress(),
        combine(
            expandedModuleId,
            expandedConceptModuleId,
            studyPlanProblemsBySlug,
            moduleActionStates,
            downloadStates
        ) { expMod, expConcept, bySlug, actionMap, dlMap ->
            StudyPlanUiRefs(expMod, expConcept, bySlug, actionMap, dlMap)
        }
    ) { audience, roadmaps, sessions, progressMap, refs ->
        StudyPlanBundle(audience, roadmaps, sessions, progressMap, refs)
    }

    private val uiControlFlow = combine(
        learnMode,
        selectedTopicId,
        showGuidance,
        dynamicState,
        problemsByApiId
    ) { mode, topicId, guidance, dynamic, apiMap ->
        UiControlBundle(mode, topicId, guidance, dynamic, apiMap)
    }

    val uiState: StateFlow<LearnUiState> = combine(
        uiControlFlow,
        localSignalsFlow,
        studyPlanBundleFlow
    ) { ctrl, signals, plan ->
        val topics = signals.apiManifest?.patternTaxonomy?.takeIf { it.isNotEmpty() }
            ?: signals.localPatterns.map { pat ->
                PatternTaxonomyItem(
                    id = slugifyPattern(pat),
                    label = pat,
                    interviewFrequency = 0,
                    interviewFrequencyBasis = "offline",
                    problemCount = 0,
                    difficultyCounts = emptyMap()
                )
            }

        val activeRoadmap = selectRoadmapForAudience(plan.roadmaps, plan.audience)
        val moduleUiList = activeRoadmap?.modules?.map { module ->
            val session = plan.sessions[activeRoadmap.id to module.moduleId]
            val action = plan.refs.actionStates["${activeRoadmap.id}:${module.moduleId}"]
            val computed = computeModuleBatchUiState(
                module = module,
                session = session,
                progressMap = plan.progressMap,
                cachedSlugs = signals.cachedSlugs,
                isLoadingMore = action?.isLoadingMore == true,
                loadMoreError = action?.loadMoreError,
                isPrefetchingDetails = action?.isPrefetchingDetails == true,
                detailPrefetchError = action?.detailPrefetchError
            )
            StudyPlanModuleUi(
                module = module,
                displaySlugs = computed.displaySlugs,
                stats = computed.stats,
                downloadProgress = plan.refs.downloadStates["${activeRoadmap.id}:${module.moduleId}"]
            )
        }.orEmpty()

        val planSolved = moduleUiList.sumOf { it.stats.solvedCount }
        val planTotal = moduleUiList.sumOf { it.stats.totalCount }

        LearnUiState(
            mode = ctrl.mode,
            selectedAudience = plan.audience,
            activeRoadmap = activeRoadmap,
            roadmapsCount = plan.roadmaps.size,
            studyPlanModules = moduleUiList,
            studyPlanSolvedCount = planSolved,
            studyPlanTotalCount = planTotal,
            expandedModuleId = plan.refs.expandedModuleId,
            expandedConceptModuleId = plan.refs.expandedConceptModuleId,
            problemsBySlug = plan.refs.problemsBySlug,
            progressBySlug = plan.progressMap,
            availableTopics = topics,
            selectedTopicId = ctrl.topicId,
            isTopicLoading = ctrl.dynamic.isTopicLoading,
            topicError = ctrl.dynamic.topicError,
            topicRoadmap = ctrl.dynamic.topicRoadmap,
            offlineFallbackProblems = ctrl.dynamic.offlineFallbackProblems,
            isOfflineTopicFallback = ctrl.dynamic.isOfflineTopicFallback,
            practiceMediumIds = ctrl.dynamic.practiceMediumIds,
            practiceMediumNextOffset = ctrl.dynamic.practiceMediumNextOffset,
            isLoadingMoreMedium = ctrl.dynamic.isLoadingMoreMedium,
            mediumLoadError = ctrl.dynamic.mediumLoadError,
            hardSetPage = ctrl.dynamic.hardSetPage,
            hardSetProblems = ctrl.dynamic.hardSetProblems,
            isHardSetLoading = ctrl.dynamic.isHardSetLoading,
            isLoadingMoreHard = ctrl.dynamic.isLoadingMoreHard,
            hardSetError = ctrl.dynamic.hardSetError,
            bossSetPage = ctrl.dynamic.bossSetPage,
            bossSetProblems = ctrl.dynamic.bossSetProblems,
            isBossSetLoading = ctrl.dynamic.isBossSetLoading,
            isLoadingMoreBoss = ctrl.dynamic.isLoadingMoreBoss,
            bossSetError = ctrl.dynamic.bossSetError,
            problemsByApiId = ctrl.apiMap,
            solvedApiIds = signals.solvedIds,
            cachedSlugs = signals.cachedSlugs,
            showGuidance = ctrl.guidance,
            manifestError = ctrl.dynamic.manifestError,
            syncState = signals.syncState
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LearnUiState()
        )

    init {
        viewModelScope.launch {
            loadManifestIfNeeded()
        }
        viewModelScope.launch {
            combine(
                catalogRepository.observeRoadmaps(),
                catalogRepository.observeRoadmapTopicSessions(),
                appPreferences.selectedAudience
            ) { roadmaps, sessions, audience ->
                val active = selectRoadmapForAudience(roadmaps, audience) ?: return@combine emptyList()
                active.modules.flatMap { mod ->
                    val extra = sessions[active.id to mod.moduleId]?.extraSlugs.orEmpty()
                    mod.problemSlugs + extra
                }.distinct()
            }.distinctUntilChanged().collect { slugs ->
                if (slugs.isNotEmpty()) {
                    val resolved = withContext(Dispatchers.IO) {
                        catalogRepository.getProblemsBySlugs(slugs).associateBy { it.slug }
                    }
                    studyPlanProblemsBySlug.update { it + resolved }
                }
            }
        }
        viewModelScope.launch {
            combine(
                selectedTopicId,
                catalogRepository.observeSolvedApiIds().distinctUntilChanged()
            ) { topic, solvedIds ->
                topic to solvedIds
            }.distinctUntilChanged().collect { (topic, solvedIds) ->
                latestSolvedIds = solvedIds
                loadTopicRoadmap(topic, solvedIds)
            }
        }
    }

    fun setMode(mode: LearnMode) {
        learnMode.value = mode
    }

    fun setAudience(audience: String) {
        viewModelScope.launch {
            appPreferences.setSelectedAudience(audience)
        }
    }

    fun toggleModule(roadmapId: String, module: RoadmapModule) {
        val next = if (expandedModuleId.value == module.moduleId) null else module.moduleId
        expandedModuleId.value = next
        if (next != null) {
            prefetchModuleDetails(roadmapId, module)
        }
    }

    fun toggleConceptCard(moduleId: String) {
        expandedConceptModuleId.update { if (it == moduleId) null else moduleId }
    }

    fun loadMoreModuleProblems(roadmapId: String, moduleId: String) {
        val key = "$roadmapId:$moduleId"
        if (moduleActionStates.value[key]?.isLoadingMore == true) return
        viewModelScope.launch {
            moduleActionStates.update {
                it + (key to (it[key] ?: ModuleActionState()).copy(isLoadingMore = true, loadMoreError = null))
            }
            catalogRepository.loadNextRoadmapBatch(roadmapId, moduleId)
                .onSuccess { res ->
                    if (res.addedSlugs.isNotEmpty()) {
                        val added = withContext(Dispatchers.IO) {
                            catalogRepository.getProblemsBySlugs(res.addedSlugs).associateBy { it.slug }
                        }
                        studyPlanProblemsBySlug.update { it + added }
                    }
                    val detailWarning = if (res.failedDetailSlugs.isNotEmpty()) {
                        "Loaded ${res.addedSlugs.size} problems (${res.failedDetailSlugs.size} detail(s) deferred)."
                    } else {
                        null
                    }
                    moduleActionStates.update {
                        it + (key to (it[key] ?: ModuleActionState()).copy(
                            isLoadingMore = false,
                            loadMoreError = null,
                            detailPrefetchError = detailWarning
                        ))
                    }
                }
                .onFailure { err ->
                    moduleActionStates.update {
                        it + (key to (it[key] ?: ModuleActionState()).copy(
                            isLoadingMore = false,
                            loadMoreError = err.toUserFriendlyMessage("Couldn't load the next batch.")
                        ))
                    }
                }
        }
    }

    fun downloadModuleOffline(roadmapId: String, moduleId: String) {
        val key = "$roadmapId:$moduleId"
        viewModelScope.launch {
            catalogRepository.downloadModuleProblems(roadmapId, moduleId).collect { progress ->
                downloadStates.update { it + (key to progress) }
            }
        }
    }

    private fun prefetchModuleDetails(roadmapId: String, module: RoadmapModule) {
        val key = "$roadmapId:${module.moduleId}"
        viewModelScope.launch {
            moduleActionStates.update {
                it + (key to (it[key] ?: ModuleActionState()).copy(isPrefetchingDetails = true, detailPrefetchError = null))
            }
            val currentModuleUi = uiState.value.studyPlanModules.firstOrNull { it.module.moduleId == module.moduleId }
            val slugs = currentModuleUi?.displaySlugs ?: module.problemSlugs
            val cached = uiState.value.cachedSlugs
            val missing = slugs.filter { it !in cached }
            if (missing.isEmpty()) {
                moduleActionStates.update {
                    it + (key to (it[key] ?: ModuleActionState()).copy(isPrefetchingDetails = false))
                }
                return@launch
            }
            val res = catalogRepository.ensureProblemDetailsLoaded(missing)
            moduleActionStates.update {
                it + (key to (it[key] ?: ModuleActionState()).copy(
                    isPrefetchingDetails = false,
                    detailPrefetchError = res.exceptionOrNull()?.toUserFriendlyMessage("Couldn't cache all problem details.")
                ))
            }
        }
    }

    fun selectTopic(topicId: String) {
        if (topicId.isBlank() || topicId == selectedTopicId.value) return
        selectedTopicId.value = topicId
    }

    fun toggleGuidance() {
        showGuidance.update { !it }
    }

    fun refresh() {
        viewModelScope.launch {
            catalogRepository.syncIfNeeded(force = learnMode.value == LearnMode.STUDY_PLAN)
            loadManifestIfNeeded(forceRefresh = true)
            loadTopicRoadmap(selectedTopicId.value, latestSolvedIds)
        }
    }

    fun loadMorePracticeMedium() {
        val current = dynamicState.value
        val nextOffset = current.practiceMediumNextOffset ?: return
        if (current.isTopicLoading || current.isLoadingMoreMedium) return
        val topic = selectedTopicId.value

        viewModelScope.launch {
            dynamicState.update { it.copy(isLoadingMoreMedium = true, mediumLoadError = null) }
            catalogRepository.fetchTopicRoadmap(
                topic = topic,
                solvedApiIds = latestSolvedIds,
                limit = ROADMAP_PAGE_LIMIT,
                offset = nextOffset
            ).onSuccess { roadmap ->
                val incomingIds = roadmap.practiceMedium.problemIds
                dynamicState.update { prev ->
                    val merged = (prev.practiceMediumIds + incomingIds).distinct()
                    prev.copy(
                        topicRoadmap = roadmap,
                        practiceMediumIds = merged,
                        practiceMediumNextOffset = roadmap.practiceMedium.nextOffset,
                        isLoadingMoreMedium = false,
                        mediumLoadError = null
                    )
                }
                resolveIdsIntoCache(incomingIds)
            }.onFailure { err ->
                dynamicState.update {
                    it.copy(
                        isLoadingMoreMedium = false,
                        mediumLoadError = err.toUserFriendlyMessage("Couldn't load more medium problems.")
                    )
                }
            }
        }
    }

    fun checkOrLoadHardSet(mode: String = "hard") {
        val topic = selectedTopicId.value
        fetchHardSetPage(topic = topic, solvedIds = latestSolvedIds, mode = mode, offset = 0, append = false)
    }

    fun loadMoreHardSet(mode: String) {
        val current = dynamicState.value
        val nextOffset = if (mode == "boss") {
            current.bossSetPage?.nextOffset
        } else {
            current.hardSetPage?.nextOffset
        } ?: return
        fetchHardSetPage(
            topic = selectedTopicId.value,
            solvedIds = latestSolvedIds,
            mode = mode,
            offset = nextOffset,
            append = true
        )
    }

    private suspend fun loadManifestIfNeeded(forceRefresh: Boolean = false) {
        catalogRepository.fetchApiManifest(forceRefresh = forceRefresh)
            .onSuccess { manifest ->
                dynamicState.update { it.copy(manifestError = null) }
                val topics = manifest.patternTaxonomy
                if (topics.isNotEmpty() && topics.none { it.id == selectedTopicId.value }) {
                    selectedTopicId.value = topics.first().id
                }
            }
            .onFailure { err ->
                dynamicState.update {
                    it.copy(manifestError = err.toUserFriendlyMessage("Couldn't load topic list."))
                }
            }
    }

    private fun loadTopicRoadmap(topic: String, solvedIds: Set<Int>) {
        loadTopicJob?.cancel()
        loadHardJob?.cancel()
        loadBossJob?.cancel()
        loadTopicJob = viewModelScope.launch {
            dynamicState.update {
                it.copy(
                    isTopicLoading = true,
                    topicError = null,
                    isOfflineTopicFallback = false,
                    offlineFallbackProblems = emptyList(),
                    mediumLoadError = null,
                    hardSetError = null,
                    bossSetError = null,
                    hardSetPage = null,
                    hardSetProblems = emptyList(),
                    bossSetPage = null,
                    bossSetProblems = emptyList()
                )
            }
            catalogRepository.fetchTopicRoadmap(
                topic = topic,
                solvedApiIds = solvedIds,
                limit = ROADMAP_PAGE_LIMIT,
                offset = 0
            ).onSuccess { roadmap ->
                dynamicState.update {
                    it.copy(
                        isTopicLoading = false,
                        topicError = null,
                        isOfflineTopicFallback = false,
                        offlineFallbackProblems = emptyList(),
                        topicRoadmap = roadmap,
                        practiceMediumIds = roadmap.practiceMedium.problemIds,
                        practiceMediumNextOffset = roadmap.practiceMedium.nextOffset
                    )
                }
                val allIds = buildList {
                    addAll(roadmap.learnCore.problemIds)
                    addAll(roadmap.practiceMedium.problemIds)
                    addAll(roadmap.hardGauntlet.problemIds)
                    addAll(roadmap.bossMix.problemIds)
                }.distinct()
                resolveIdsIntoCache(allIds)

                if (roadmap.hardGauntlet.unlocked) {
                    fetchHardSetPage(topic, solvedIds, mode = "hard", offset = 0, append = false)
                }
                if (roadmap.bossMix.unlocked) {
                    fetchHardSetPage(topic, solvedIds, mode = "boss", offset = 0, append = false)
                }
            }.onFailure { err ->
                val offlineMatches = loadOfflineTopicProblems(topic)
                dynamicState.update {
                    it.copy(
                        isTopicLoading = false,
                        topicError = err.toUserFriendlyMessage("Couldn't load topic track."),
                        isOfflineTopicFallback = offlineMatches.isNotEmpty(),
                        offlineFallbackProblems = offlineMatches
                    )
                }
            }
        }
    }

    private suspend fun loadOfflineTopicProblems(topicId: String): List<ProblemSummary> = withContext(Dispatchers.IO) {
        val normalizedTarget = topicId.replace("-", " ").lowercase()
        val matchingPattern = catalogRepository.observeAllPatterns().first()
            .firstOrNull { pat ->
                pat.equals(topicId, ignoreCase = true) ||
                    slugifyPattern(pat) == topicId.lowercase() ||
                    pat.lowercase().contains(normalizedTarget)
            }
        if (matchingPattern != null) {
            catalogRepository.observeProblems(
                query = "",
                judgeOnly = false,
                difficulty = null,
                pattern = matchingPattern,
                bookmarkedOnly = false,
                statusFilter = null
            ).first().take(25)
        } else {
            emptyList()
        }
    }

    private fun fetchHardSetPage(
        topic: String,
        solvedIds: Set<Int>,
        mode: String,
        offset: Int,
        append: Boolean
    ) {
        val isBoss = mode == "boss"
        val job = viewModelScope.launch {
            dynamicState.update {
                if (isBoss) {
                    it.copy(
                        isBossSetLoading = !append,
                        isLoadingMoreBoss = append,
                        bossSetError = null
                    )
                } else {
                    it.copy(
                        isHardSetLoading = !append,
                        isLoadingMoreHard = append,
                        hardSetError = null
                    )
                }
            }
            catalogRepository.fetchTopicHardSet(
                topic = topic,
                solvedApiIds = solvedIds,
                mode = mode,
                limit = ROADMAP_PAGE_LIMIT,
                offset = offset
            ).onSuccess { page ->
                dynamicState.update { prev ->
                    if (isBoss) {
                        val existing = if (append) prev.bossSetProblems else emptyList()
                        val seen = existing.mapTo(HashSet()) { it.id }
                        val merged = existing + page.problems.filter { seen.add(it.id) }
                        prev.copy(
                            bossSetPage = page,
                            bossSetProblems = merged,
                            isBossSetLoading = false,
                            isLoadingMoreBoss = false,
                            bossSetError = null
                        )
                    } else {
                        val existing = if (append) prev.hardSetProblems else emptyList()
                        val seen = existing.mapTo(HashSet()) { it.id }
                        val merged = existing + page.problems.filter { seen.add(it.id) }
                        prev.copy(
                            hardSetPage = page,
                            hardSetProblems = merged,
                            isHardSetLoading = false,
                            isLoadingMoreHard = false,
                            hardSetError = null
                        )
                    }
                }
                resolveIdsIntoCache(page.problems.map { it.id })
            }.onFailure { err ->
                dynamicState.update {
                    if (isBoss) {
                        it.copy(
                            isBossSetLoading = false,
                            isLoadingMoreBoss = false,
                            bossSetError = err.toUserFriendlyMessage("Boss Mix is locked.")
                        )
                    } else {
                        it.copy(
                            isHardSetLoading = false,
                            isLoadingMoreHard = false,
                            hardSetError = err.toUserFriendlyMessage("Hard Gauntlet is locked.")
                        )
                    }
                }
            }
        }
        if (isBoss) {
            loadBossJob?.cancel()
            loadBossJob = job
        } else {
            loadHardJob?.cancel()
            loadHardJob = job
        }
    }

    private fun resolveIdsIntoCache(ids: List<Int>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val resolved = catalogRepository.resolveProblemsByApiIds(ids)
            if (resolved.isNotEmpty()) {
                problemsByApiId.update { prev -> prev + resolved }
            }
        }
    }

    private data class ModuleActionState(
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null,
        val isPrefetchingDetails: Boolean = false,
        val detailPrefetchError: String? = null
    )

    private data class StudyPlanUiRefs(
        val expandedModuleId: String?,
        val expandedConceptModuleId: String?,
        val problemsBySlug: Map<String, ProblemSummary>,
        val actionStates: Map<String, ModuleActionState>,
        val downloadStates: Map<String, ModuleDownloadProgress>
    )

    private data class StudyPlanBundle(
        val audience: String,
        val roadmaps: List<Roadmap>,
        val sessions: Map<Pair<String, String>, RoadmapTopicSession>,
        val progressMap: Map<String, UserProgress>,
        val refs: StudyPlanUiRefs
    )

    private data class UiControlBundle(
        val mode: LearnMode,
        val topicId: String,
        val guidance: Boolean,
        val dynamic: DynamicRoadmapState,
        val apiMap: Map<Int, ProblemSummary>
    )

    private data class LocalSignalsBundle(
        val apiManifest: ApiManifest?,
        val solvedIds: Set<Int>,
        val cachedSlugs: Set<String>,
        val syncState: SyncState,
        val localPatterns: List<String>
    )

    private data class DynamicRoadmapState(
        val isTopicLoading: Boolean = true,
        val topicError: String? = null,
        val manifestError: String? = null,
        val topicRoadmap: TopicRoadmap? = null,
        val offlineFallbackProblems: List<ProblemSummary> = emptyList(),
        val isOfflineTopicFallback: Boolean = false,
        val practiceMediumIds: List<Int> = emptyList(),
        val practiceMediumNextOffset: Int? = null,
        val isLoadingMoreMedium: Boolean = false,
        val mediumLoadError: String? = null,
        val hardSetPage: HardSetPage? = null,
        val hardSetProblems: List<HardSetProblem> = emptyList(),
        val isHardSetLoading: Boolean = false,
        val isLoadingMoreHard: Boolean = false,
        val hardSetError: String? = null,
        val bossSetPage: HardSetPage? = null,
        val bossSetProblems: List<HardSetProblem> = emptyList(),
        val isBossSetLoading: Boolean = false,
        val isLoadingMoreBoss: Boolean = false,
        val bossSetError: String? = null
    )

    companion object {
        const val ROADMAP_PAGE_LIMIT = 20

        fun selectRoadmapForAudience(roadmaps: List<Roadmap>, audience: String): Roadmap? {
            if (roadmaps.isEmpty()) return null
            val targetAudience = if (audience.equals("professional", ignoreCase = true) ||
                audience.equals("pro", ignoreCase = true)
            ) {
                "professional"
            } else {
                "student"
            }
            return roadmaps.firstOrNull { it.audience.equals(targetAudience, ignoreCase = true) }
                ?: roadmaps.firstOrNull {
                    if (targetAudience == "professional") it.id.contains("pro") else it.id.contains("student")
                }
                ?: roadmaps.first()
        }

        private fun slugifyPattern(label: String): String =
            label.trim().lowercase()
                .replace("&", "")
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
    }
}

internal data class ComputedModuleBatchUi(
    val displaySlugs: List<String>,
    val stats: ModuleProgressStats
)

internal fun computeModuleBatchUiState(
    module: RoadmapModule,
    session: RoadmapTopicSession?,
    progressMap: Map<String, UserProgress>,
    cachedSlugs: Set<String>,
    isLoadingMore: Boolean = false,
    loadMoreError: String? = null,
    isPrefetchingDetails: Boolean = false,
    detailPrefetchError: String? = null
): ComputedModuleBatchUi {
    val displaySlugs = if (session == null || session.extraSlugs.isEmpty()) {
        module.problemSlugs
    } else {
        (module.problemSlugs + session.extraSlugs).distinct()
    }
    var solved = 0
    var cached = 0
    displaySlugs.forEach { slug ->
        if (progressMap[slug]?.status == ProblemStatus.SOLVED) solved++
        if (slug in cachedSlugs) cached++
    }
    val total = displaySlugs.size
    val isBatchComplete = displaySlugs.isNotEmpty() && solved == total
    val hasMore = session?.hasMore ?: module.hasMoreProblems
    val canLoadMore = isBatchComplete && hasMore
    val isExhausted = session != null && !session.hasMore

    return ComputedModuleBatchUi(
        displaySlugs = displaySlugs,
        stats = ModuleProgressStats(
            solvedCount = solved,
            cachedCount = cached,
            totalCount = total,
            batchSize = module.batchSize,
            totalProblemCount = maxOf(module.totalProblemCount, total),
            isCurrentBatchComplete = isBatchComplete,
            hasMoreProblems = hasMore,
            canLoadMore = canLoadMore,
            isLoadingMore = isLoadingMore,
            loadMoreError = loadMoreError,
            isExhausted = isExhausted,
            isPrefetchingDetails = isPrefetchingDetails,
            detailPrefetchError = detailPrefetchError
        )
    )
}
