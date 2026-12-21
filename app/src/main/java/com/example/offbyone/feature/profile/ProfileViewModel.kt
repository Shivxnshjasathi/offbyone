package com.example.offbyone.feature.profile

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.database.AttemptLogEntity
import com.example.offbyone.core.database.CatalogDao
import com.example.offbyone.core.database.MockSessionEntity
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.core.ui.theme.ThemeMode
import com.example.offbyone.data.preferences.AppPreferences
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.model.HealthInfo
import com.example.offbyone.domain.model.ProblemStatus
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.SmartAnalysis
import com.example.offbyone.domain.model.UserProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class DifficultyAnalytics(
    val difficulty: String,
    val solvedCount: Int,
    val judgedTotal: Int
)

@Immutable
data class PatternWeakness(
    val pattern: String,
    val acCount: Int,
    val totalAttempts: Int
) {
    val accuracyPercent: Int
        get() = if (totalAttempts == 0) 0 else ((acCount * 100.0) / totalAttempts).toInt()
}

@Immutable
data class ProfileProblemEntry(
    val progress: UserProgress,
    val summary: ProblemSummary?
)

@Immutable
data class ProfileUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val codeFontSizeSp: Int = 14,
    val dailyGoal: Int = 3,
    val activeMockSession: MockSessionEntity? = null,
    val pastMockSessions: List<MockSessionEntity> = emptyList(),
    val todayEpochDay: Long = 0L,
    val dailyActivityCounts: Map<Long, Int> = emptyMap(),
    val totalSolvedCount: Int = 0,
    val solvedApiCount: Int = 0,
    val activeDaysLast365: Int = 0,
    val difficultyRings: List<DifficultyAnalytics> = emptyList(),
    val weakestPatterns: List<PatternWeakness> = emptyList(),
    val smartAnalysis: SmartAnalysis? = null,
    val isSmartLoading: Boolean = false,
    val smartError: String? = null,
    val healthInfo: HealthInfo? = null,
    val bookmarks: List<ProfileProblemEntry> = emptyList(),
    val notes: List<ProfileProblemEntry> = emptyList(),
    val backupMessage: String? = null,
    val backupIsError: Boolean = false
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val catalogRepository: CatalogRepository,
    private val userDataRepository: UserDataRepository,
    private val clock: Clock
) : ViewModel() {

    private val backupStatus = MutableStateFlow<Pair<String?, Boolean>>(null to false)
    private val smartBundle = MutableStateFlow(SmartBundle())

    private var latestSolvedIds: Set<Int> = emptySet()

    private val prefsFlow = combine(
        appPreferences.themeMode,
        appPreferences.codeFontSizeSp,
        appPreferences.dailyGoal
    ) { theme, fontSize, goal ->
        Triple(theme, fontSize, goal)
    }

    private val judgedDifficultyCountsFlow = catalogRepository.observeJudgedDifficultyCounts()

    private val userCollectionsFlow = combine(
        userDataRepository.observeAllProgress(),
        userDataRepository.observeAllAttempts(),
        userDataRepository.observeMockSessions(),
        userDataRepository.observeActiveMockSession(),
        catalogRepository.observeSolvedApiIds()
    ) { progress, attempts, mocks, activeMock, solvedApiIds ->
        UserCollectionsBundle(progress, attempts, mocks, activeMock, solvedApiIds)
    }

    val uiState: StateFlow<ProfileUiState> = combine(
        prefsFlow,
        judgedDifficultyCountsFlow,
        userCollectionsFlow,
        backupStatus,
        smartBundle
    ) { prefs, judgedByDiff, userCol, backupPair, smart ->
        val todayEpochDay = Instant.ofEpochMilli(clock.millis())
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toEpochDay()
        val windowStart = todayEpochDay - 364L

        val activityMap = userCol.attempts
            .filter { it.epochDay in windowStart..todayEpochDay }
            .groupingBy { it.epochDay }
            .eachCount()

        val solvedSlugs = userCol.progress.values
            .filter { it.status == ProblemStatus.SOLVED }
            .map { it.slug }
        val attemptSlugs = userCol.attempts.map { it.slug }
        val metaBySlug = catalogRepository.getProblemMetaBySlugs(solvedSlugs + attemptSlugs)

        val solvedByDiff = solvedSlugs
            .mapNotNull { metaBySlug[it]?.difficulty }
            .groupingBy { it }
            .eachCount()

        val difficultyRings = listOf("Easy", "Medium", "Hard").map { diff ->
            DifficultyAnalytics(
                difficulty = diff,
                solvedCount = solvedByDiff[diff] ?: 0,
                judgedTotal = judgedByDiff[diff] ?: 0
            )
        }

        val weakestPatterns = computeWeakestPatterns(userCol.attempts, metaBySlug)

        val bookmarkedProgress = userCol.progress.values
            .filter { it.isBookmarked }
            .sortedByDescending { it.updatedAt }
        val notedProgress = userCol.progress.values
            .filter { it.notesMd.isNotBlank() }
            .sortedByDescending { it.updatedAt }
        val entrySummaries = catalogRepository
            .getProblemsBySlugs((bookmarkedProgress + notedProgress).map { it.slug })
            .associateBy { it.slug }

        val bookmarks = bookmarkedProgress.map { ProfileProblemEntry(it, entrySummaries[it.slug]) }
        val notes = notedProgress.map { ProfileProblemEntry(it, entrySummaries[it.slug]) }

        ProfileUiState(
            themeMode = prefs.first,
            codeFontSizeSp = prefs.second,
            dailyGoal = prefs.third,
            activeMockSession = userCol.activeMock,
            pastMockSessions = userCol.mocks.filter { it.completedAt != null },
            todayEpochDay = todayEpochDay,
            dailyActivityCounts = activityMap,
            totalSolvedCount = userCol.progress.values.count { it.status == ProblemStatus.SOLVED },
            solvedApiCount = userCol.solvedApiIds.size,
            activeDaysLast365 = activityMap.size,
            difficultyRings = difficultyRings,
            weakestPatterns = weakestPatterns,
            smartAnalysis = smart.analysis,
            isSmartLoading = smart.isLoading,
            smartError = smart.error,
            healthInfo = smart.health,
            bookmarks = bookmarks,
            notes = notes,
            backupMessage = backupPair.first,
            backupIsError = backupPair.second
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ProfileUiState()
        )

    init {
        viewModelScope.launch {
            catalogRepository.fetchApiHealth().onSuccess { health ->
                smartBundle.update { it.copy(health = health) }
            }
        }
        viewModelScope.launch {
            catalogRepository.observeSolvedApiIds()
                .distinctUntilChanged()
                .collect { solvedIds ->
                    latestSolvedIds = solvedIds
                    loadSmartAnalysis(solvedIds)
                }
        }
    }

    fun refreshSmartAnalysis() {
        loadSmartAnalysis(latestSolvedIds)
        viewModelScope.launch {
            catalogRepository.fetchApiHealth().onSuccess { health ->
                smartBundle.update { it.copy(health = health) }
            }
        }
    }

    private fun loadSmartAnalysis(solvedIds: Collection<Int>) {
        viewModelScope.launch {
            smartBundle.update { it.copy(isLoading = true, error = null) }
            catalogRepository.fetchSmartAnalyze(
                solvedApiIds = solvedIds,
                recommendationLimit = 5
            ).onSuccess { analysis ->
                smartBundle.update {
                    it.copy(
                        analysis = analysis,
                        isLoading = false,
                        error = null
                    )
                }
            }.onFailure { err ->
                smartBundle.update {
                    it.copy(
                        isLoading = false,
                        error = err.toUserFriendlyMessage("Couldn't load smart mastery analysis right now.")
                    )
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            appPreferences.setThemeMode(mode)
        }
    }

    fun setCodeFontSize(sizeSp: Int) {
        viewModelScope.launch {
            appPreferences.setCodeFontSizeSp(sizeSp)
        }
    }

    fun setDailyGoal(goal: Int) {
        viewModelScope.launch {
            appPreferences.setDailyGoal(goal)
        }
    }

    suspend fun generateBackupJson(): String = userDataRepository.exportBackupJson(clock.millis())

    fun notifyBackupExported(success: Boolean, errorMessage: String? = null) {
        backupStatus.update {
            if (success) {
                "Backup exported successfully." to false
            } else {
                (errorMessage ?: "Failed to write backup file.") to true
            }
        }
    }

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            val result = userDataRepository.importBackupJson(rawJson)
            result.onSuccess { mergedCount ->
                backupStatus.value = "Backup imported ($mergedCount record(s) merged by newest timestamp)." to false
            }.onFailure { err ->
                backupStatus.value = "Invalid backup file: ${err.message ?: "Parse error"}" to true
            }
        }
    }

    fun dismissBackupBanner() {
        backupStatus.value = null to false
    }

    private fun computeWeakestPatterns(
        attempts: List<AttemptLogEntity>,
        metaBySlug: Map<String, CatalogDao.SlugMetaTuple>
    ): List<PatternWeakness> {
        val grouped = mutableMapOf<String, Pair<Int, Int>>() // pattern -> (acCount, total)
        attempts.forEach { attempt ->
            val pattern = metaBySlug[attempt.slug]?.pattern?.takeIf { it.isNotBlank() } ?: return@forEach
            val prev = grouped[pattern] ?: (0 to 0)
            val isAc = if (attempt.verdict == "AC") 1 else 0
            grouped[pattern] = (prev.first + isAc) to (prev.second + 1)
        }
        return grouped.entries
            .map { (pattern, counts) ->
                PatternWeakness(
                    pattern = pattern,
                    acCount = counts.first,
                    totalAttempts = counts.second
                )
            }
            .sortedWith(compareBy<PatternWeakness> { it.accuracyPercent }.thenByDescending { it.totalAttempts })
            .take(5)
    }

    private data class UserCollectionsBundle(
        val progress: Map<String, UserProgress>,
        val attempts: List<AttemptLogEntity>,
        val mocks: List<MockSessionEntity>,
        val activeMock: MockSessionEntity?,
        val solvedApiIds: Set<Int>
    )

    private data class SmartBundle(
        val analysis: SmartAnalysis? = null,
        val isLoading: Boolean = false,
        val error: String? = null,
        val health: HealthInfo? = null
    )
}
