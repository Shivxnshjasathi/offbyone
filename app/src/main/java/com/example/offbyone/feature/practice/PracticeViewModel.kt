package com.example.offbyone.feature.practice

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.data.preferences.AppPreferences
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.model.ApiManifest
import com.example.offbyone.domain.model.ManifestInfo
import com.example.offbyone.domain.model.PatternTaxonomyItem
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.RandomProblemsBatch
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.TopicTaxonomyItem
import com.example.offbyone.domain.model.UserProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class PracticeFilterState(
    val query: String = "",
    val topic: String? = null,
    val pattern: String? = null,
    val difficulty: String? = null,
    val excludeSolved: Boolean = false,
    val judgeOnly: Boolean = false,
    val bookmarkedOnly: Boolean = false
) {
    val hasExtraFilters: Boolean
        get() = query.isNotBlank() ||
            topic != null ||
            pattern != null ||
            difficulty != null ||
            excludeSolved ||
            judgeOnly ||
            bookmarkedOnly
}

@Immutable
data class PracticeUiState(
    val filter: PracticeFilterState = PracticeFilterState(),
    val problems: List<ProblemSummary> = emptyList(),
    val totalAvailable: Int = 0,
    val nextCursor: String? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val loadMoreError: String? = null,
    val hasLoadedOnce: Boolean = false,
    val progressBySlug: Map<String, UserProgress> = emptyMap(),
    val availableTopics: List<TopicTaxonomyItem> = emptyList(),
    val availablePatterns: List<PatternTaxonomyItem> = emptyList(),
    val manifest: ManifestInfo? = null,
    val apiManifest: ApiManifest? = null,
    val syncState: SyncState = SyncState.Idle,
    val selectedAudience: String = "student",
    val randomBatch: RandomProblemsBatch? = null,
    val isRandomLoading: Boolean = false,
    val randomError: String? = null
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val userDataRepository: UserDataRepository,
    appPreferences: AppPreferences
) : ViewModel() {

    private val filterState = MutableStateFlow(PracticeFilterState())
    private val pageState = MutableStateFlow(PageBundle())
    private val randomState = MutableStateFlow(RandomBundle())

    private var solvedApiIds: Set<Int> = emptySet()
    private var fetchFirstPageJob: Job? = null
    private var fetchNextPageJob: Job? = null

    private val catalogMetaFlow = combine(
        catalogRepository.observeManifest(),
        catalogRepository.apiManifest,
        catalogRepository.syncState,
        appPreferences.selectedAudience
    ) { manifest, apiManifest, syncState, audience ->
        MetaHolder(manifest, apiManifest, syncState, audience)
    }

    val uiState: StateFlow<PracticeUiState> = combine(
        filterState,
        pageState,
        userDataRepository.observeAllProgress(),
        catalogMetaFlow,
        randomState
    ) { filter, page, progress, meta, random ->
        val filteredProblems = page.problems.filter { summary ->
            val judgeMatch = !filter.judgeOnly || summary.hasPythonJudge
            val bookmarkMatch = !filter.bookmarkedOnly || progress[summary.slug]?.isBookmarked == true
            judgeMatch && bookmarkMatch
        }

        PracticeUiState(
            filter = filter,
            problems = filteredProblems,
            totalAvailable = page.total,
            nextCursor = page.nextCursor,
            isLoading = page.isLoading,
            isLoadingMore = page.isLoadingMore,
            errorMessage = page.errorMessage,
            loadMoreError = page.loadMoreError,
            hasLoadedOnce = page.hasLoadedOnce,
            progressBySlug = progress,
            availableTopics = meta.apiManifest?.topicTaxonomy.orEmpty(),
            availablePatterns = meta.apiManifest?.patternTaxonomy.orEmpty(),
            manifest = meta.manifest,
            apiManifest = meta.apiManifest,
            syncState = meta.syncState,
            selectedAudience = meta.audience,
            randomBatch = random.batch,
            isRandomLoading = random.isLoading,
            randomError = random.error
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PracticeUiState()
        )

    init {
        viewModelScope.launch {
            catalogRepository.fetchApiManifest()
        }
        viewModelScope.launch {
            catalogRepository.observeSolvedApiIds()
                .distinctUntilChanged()
                .collect { ids ->
                    val changed = ids != solvedApiIds
                    solvedApiIds = ids
                    if (changed && filterState.value.excludeSolved) {
                        loadFirstPage()
                    }
                }
        }
        viewModelScope.launch {
            filterState
                .debounce(220L)
                .distinctUntilChanged { old, new ->
                    old.query == new.query &&
                        old.topic == new.topic &&
                        old.pattern == new.pattern &&
                        old.difficulty == new.difficulty &&
                        old.excludeSolved == new.excludeSolved
                }
                .collect {
                    loadFirstPage()
                }
        }
    }

    fun onQueryChanged(query: String) {
        filterState.update { it.copy(query = query) }
    }

    fun setTopic(topicSlug: String?) {
        filterState.update {
            it.copy(topic = if (it.topic == topicSlug) null else topicSlug)
        }
    }

    fun setPattern(patternId: String?) {
        filterState.update {
            it.copy(pattern = if (it.pattern == patternId) null else patternId)
        }
    }

    fun setDifficulty(difficulty: String?) {
        filterState.update {
            it.copy(difficulty = if (it.difficulty == difficulty) null else difficulty)
        }
    }

    fun toggleExcludeSolved() {
        filterState.update { it.copy(excludeSolved = !it.excludeSolved) }
    }

    fun toggleJudgeOnly() {
        filterState.update { it.copy(judgeOnly = !it.judgeOnly) }
    }

    fun toggleBookmarkedOnly() {
        filterState.update { it.copy(bookmarkedOnly = !it.bookmarkedOnly) }
    }

    fun clearFilters() {
        filterState.value = PracticeFilterState()
    }

    fun retry() {
        viewModelScope.launch {
            catalogRepository.fetchApiManifest()
        }
        loadFirstPage()
    }

    fun loadFirstPage() {
        val filter = filterState.value
        fetchNextPageJob?.cancel()
        fetchFirstPageJob?.cancel()
        fetchFirstPageJob = viewModelScope.launch {
            pageState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    errorMessage = null,
                    loadMoreError = null
                )
            }
            val result = catalogRepository.fetchApiProblems(
                topic = filter.topic,
                pattern = filter.pattern,
                difficulty = filter.difficulty,
                search = filter.query,
                excludeSolved = filter.excludeSolved,
                solvedApiIds = solvedApiIds,
                limit = PAGE_LIMIT,
                cursor = null
            )
            result.onSuccess { page ->
                pageState.value = PageBundle(
                    problems = page.problems,
                    total = page.total,
                    nextCursor = page.nextCursor,
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = null,
                    loadMoreError = null,
                    hasLoadedOnce = true
                )
            }.onFailure { err ->
                pageState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = err.toUserFriendlyMessage("Couldn't load problems right now."),
                        hasLoadedOnce = true
                    )
                }
            }
        }
    }

    fun loadNextPage() {
        val current = pageState.value
        val cursor = current.nextCursor ?: return
        if (current.isLoading || current.isLoadingMore) return
        val filter = filterState.value
        fetchNextPageJob?.cancel()
        fetchNextPageJob = viewModelScope.launch {
            pageState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            val result = catalogRepository.fetchApiProblems(
                topic = filter.topic,
                pattern = filter.pattern,
                difficulty = filter.difficulty,
                search = filter.query,
                excludeSolved = filter.excludeSolved,
                solvedApiIds = solvedApiIds,
                limit = PAGE_LIMIT,
                cursor = cursor
            )
            result.onSuccess { page ->
                pageState.update { prev ->
                    val seenSlugs = prev.problems.mapTo(HashSet()) { it.slug }
                    val appended = page.problems.filter { seenSlugs.add(it.slug) }
                    prev.copy(
                        problems = prev.problems + appended,
                        total = page.total,
                        nextCursor = page.nextCursor,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                }
            }.onFailure { err ->
                pageState.update {
                    it.copy(
                        isLoadingMore = false,
                        loadMoreError = err.toUserFriendlyMessage("Couldn't load more problems.")
                    )
                }
            }
        }
    }

    fun drawRandomBatch(count: Int = 10) {
        val current = uiState.value
        val filter = current.filter
        viewModelScope.launch {
            randomState.update { it.copy(isLoading = true, error = null) }
            val result = catalogRepository.getRandomProblems(
                count = count,
                audience = if (filter.difficulty == null) current.selectedAudience else null,
                pattern = filter.pattern,
                difficulty = filter.difficulty,
                judgeOnlyFallback = filter.judgeOnly
            )
            result.onSuccess { batch ->
                randomState.value = RandomBundle(batch = batch, isLoading = false, error = null)
            }.onFailure { err ->
                randomState.update {
                    it.copy(
                        isLoading = false,
                        error = err.toUserFriendlyMessage("Couldn't fetch a random set right now.")
                    )
                }
            }
        }
    }

    fun clearRandomBatch() {
        randomState.value = RandomBundle()
    }

    fun toggleBookmark(slug: String, apiId: Int? = null) {
        viewModelScope.launch {
            userDataRepository.toggleBookmark(slug = slug, apiId = apiId)
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            catalogRepository.syncIfNeeded(force = true)
        }
        retry()
    }

    private data class MetaHolder(
        val manifest: ManifestInfo?,
        val apiManifest: ApiManifest?,
        val syncState: SyncState,
        val audience: String
    )

    private data class PageBundle(
        val problems: List<ProblemSummary> = emptyList(),
        val total: Int = 0,
        val nextCursor: String? = null,
        val isLoading: Boolean = true,
        val isLoadingMore: Boolean = false,
        val errorMessage: String? = null,
        val loadMoreError: String? = null,
        val hasLoadedOnce: Boolean = false
    )

    private data class RandomBundle(
        val batch: RandomProblemsBatch? = null,
        val isLoading: Boolean = false,
        val error: String? = null
    )

    companion object {
        const val PAGE_LIMIT = 25
    }
}
