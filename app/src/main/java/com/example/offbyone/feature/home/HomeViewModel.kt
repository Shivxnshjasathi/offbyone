package com.example.offbyone.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.database.AttemptLogEntity
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.data.preferences.AppPreferences
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.model.ApiManifest
import com.example.offbyone.domain.model.DailyChallenge
import com.example.offbyone.domain.model.ManifestInfo
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.SmartAnalysis
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.UserProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class DueReviewItem(
    val progress: UserProgress,
    val summary: ProblemSummary?
)

@Immutable
data class HomeUiState(
    val selectedAudience: String = "student",
    val dailyGoal: Int = 3,
    val todaySolvedCount: Int = 0,
    val solvedTotalCount: Int = 0,
    val streakDays: Int = 0,
    val dailyChallenge: DailyChallenge? = null,
    val isDailyLoading: Boolean = false,
    val dailyError: String? = null,
    val smartAnalysis: SmartAnalysis? = null,
    val isSmartLoading: Boolean = false,
    val smartError: String? = null,
    val continueProblem: ProblemSummary? = null,
    val continueProgress: UserProgress? = null,
    val dueReviews: List<DueReviewItem> = emptyList(),
    val hasJudgedProblems: Boolean = false,
    val manifest: ManifestInfo? = null,
    val apiManifest: ApiManifest? = null,
    val syncState: SyncState = SyncState.Idle
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    userDataRepository: UserDataRepository,
    private val appPreferences: AppPreferences,
    private val clock: Clock
) : ViewModel() {

    private val dynamicState = MutableStateFlow(DynamicHomeBundle())

    private val continueProblemFlow = appPreferences.lastOpenedSlug.flatMapLatest { slug ->
        if (slug.isNullOrBlank()) {
            flowOf(null to null)
        } else {
            combine(
                catalogRepository.observeProblemSummary(slug),
                userDataRepository.observeProgress(slug)
            ) { summary, progress -> summary to progress }
        }
    }

    private val dueReviewItemsFlow = userDataRepository.observeDueReviews().map { dueList ->
        val summaries = catalogRepository.getProblemsBySlugs(dueList.map { it.slug })
            .associateBy { it.slug }
        dueList.map { progress ->
            DueReviewItem(
                progress = progress,
                summary = summaries[progress.slug]
            )
        }
    }

    private val prefsFlow = combine(
        appPreferences.selectedAudience,
        appPreferences.dailyGoal,
        continueProblemFlow
    ) { audience, goal, continuePair ->
        Triple(audience, goal, continuePair)
    }

    private val catalogFlow = combine(
        catalogRepository.observeManifest(),
        catalogRepository.observeDailyChallenge(),
        catalogRepository.syncState,
        catalogRepository.apiManifest
    ) { manifest, daily, syncState, apiManifest ->
        CatalogBundle(manifest, daily, syncState, apiManifest)
    }

    private val solvedAndJudgedFlow = combine(
        userDataRepository.observeSolvedCount(),
        catalogRepository.observeHasJudgedProblems()
    ) { solvedTotal, hasJudged ->
        solvedTotal to hasJudged
    }

    private val baseDataFlow = combine(
        prefsFlow,
        catalogFlow,
        dueReviewItemsFlow,
        userDataRepository.observeAllAttempts(),
        solvedAndJudgedFlow
    ) { prefs, catalog, dueReviews, attempts, solvedAndJudged ->
        BaseHomeBundle(prefs, catalog, dueReviews, attempts, solvedAndJudged)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        baseDataFlow,
        dynamicState
    ) { base, dynamic ->
        val todayEpochDay = Instant.ofEpochMilli(clock.millis())
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toEpochDay()
        val (streak, todaySolved) = computeStreakAndTodaySolved(base.attempts, todayEpochDay)

        HomeUiState(
            selectedAudience = base.prefs.first,
            dailyGoal = base.prefs.second,
            todaySolvedCount = todaySolved,
            solvedTotalCount = base.solvedAndJudged.first,
            streakDays = streak,
            dailyChallenge = base.catalog.daily,
            isDailyLoading = dynamic.isDailyLoading,
            dailyError = dynamic.dailyError,
            smartAnalysis = dynamic.smartAnalysis,
            isSmartLoading = dynamic.isSmartLoading,
            smartError = dynamic.smartError,
            continueProblem = base.prefs.third.first,
            continueProgress = base.prefs.third.second,
            dueReviews = base.dueReviews,
            hasJudgedProblems = base.solvedAndJudged.second,
            manifest = base.catalog.manifest,
            apiManifest = base.catalog.apiManifest,
            syncState = base.catalog.syncState
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState()
        )

    private var latestSolvedIds: Set<Int> = emptySet()

    init {
        refreshDailyAndManifest()
        viewModelScope.launch {
            catalogRepository.observeSolvedApiIds()
                .distinctUntilChanged()
                .collect { solvedIds ->
                    latestSolvedIds = solvedIds
                    refreshSmartAnalysis(solvedIds)
                }
        }
    }

    fun openRandomJudgedProblem(onPicked: (String) -> Unit) {
        viewModelScope.launch {
            val slug = catalogRepository.pickRandomJudgedSlug(
                excludedSlug = uiState.value.continueProblem?.slug
            )
            if (slug != null) {
                onPicked(slug)
            }
        }
    }

    fun setAudience(audience: String) {
        viewModelScope.launch {
            appPreferences.setSelectedAudience(audience)
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            catalogRepository.syncIfNeeded(force = true)
        }
        refreshDailyAndManifest(forceManifest = true)
        refreshSmartAnalysis(latestSolvedIds)
    }

    fun retryDaily() {
        refreshDailyAndManifest()
    }

    fun retrySmartAnalysis() {
        refreshSmartAnalysis(latestSolvedIds)
    }

    private fun refreshDailyAndManifest(forceManifest: Boolean = false) {
        viewModelScope.launch {
            dynamicState.update { it.copy(isDailyLoading = true, dailyError = null) }
            catalogRepository.fetchApiDaily()
                .onSuccess {
                    dynamicState.update { it.copy(isDailyLoading = false, dailyError = null) }
                }
                .onFailure { err ->
                    dynamicState.update {
                        it.copy(
                            isDailyLoading = false,
                            dailyError = err.toUserFriendlyMessage("Couldn't load today's challenge.")
                        )
                    }
                }
            catalogRepository.fetchApiManifest(forceRefresh = forceManifest)
        }
    }

    private fun refreshSmartAnalysis(solvedIds: Collection<Int>) {
        viewModelScope.launch {
            dynamicState.update { it.copy(isSmartLoading = true, smartError = null) }
            catalogRepository.fetchSmartAnalyze(
                solvedApiIds = solvedIds,
                recommendationLimit = 5
            ).onSuccess { analysis ->
                dynamicState.update {
                    it.copy(
                        smartAnalysis = analysis,
                        isSmartLoading = false,
                        smartError = null
                    )
                }
            }.onFailure { err ->
                dynamicState.update {
                    it.copy(
                        isSmartLoading = false,
                        smartError = err.toUserFriendlyMessage("Couldn't load smart recommendations right now.")
                    )
                }
            }
        }
    }

    private data class CatalogBundle(
        val manifest: ManifestInfo?,
        val daily: DailyChallenge?,
        val syncState: SyncState,
        val apiManifest: ApiManifest?
    )

    private data class BaseHomeBundle(
        val prefs: Triple<String, Int, Pair<ProblemSummary?, UserProgress?>>,
        val catalog: CatalogBundle,
        val dueReviews: List<DueReviewItem>,
        val attempts: List<AttemptLogEntity>,
        val solvedAndJudged: Pair<Int, Boolean>
    )

    private data class DynamicHomeBundle(
        val isDailyLoading: Boolean = false,
        val dailyError: String? = null,
        val smartAnalysis: SmartAnalysis? = null,
        val isSmartLoading: Boolean = false,
        val smartError: String? = null
    )

    companion object {
        fun computeStreakAndTodaySolved(
            attempts: List<AttemptLogEntity>,
            todayEpochDay: Long
        ): Pair<Int, Int> {
            val solvedAttempts = attempts.filter { it.verdict == "AC" }
            val todaySolved = solvedAttempts
                .filter { it.epochDay == todayEpochDay }
                .map { it.slug }
                .distinct()
                .size

            val activeDays = attempts
                .filter { it.mode != "run" || it.verdict == "AC" }
                .map { it.epochDay }
                .toHashSet()

            var cursor = when {
                todayEpochDay in activeDays -> todayEpochDay
                (todayEpochDay - 1) in activeDays -> todayEpochDay - 1
                else -> return 0 to todaySolved
            }
            var streak = 0
            while (cursor in activeDays) {
                streak++
                cursor--
            }
            return streak to todaySolved
        }
    }
}
