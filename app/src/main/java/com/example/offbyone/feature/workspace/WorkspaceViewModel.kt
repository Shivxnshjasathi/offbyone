package com.example.offbyone.feature.workspace

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.database.AttemptLogEntity
import com.example.offbyone.core.fsrs.FsrsCardState
import com.example.offbyone.core.fsrs.FsrsRating
import com.example.offbyone.core.fsrs.FsrsScheduler
import com.example.offbyone.core.judge.JudgeCaseInput
import com.example.offbyone.core.judge.JudgeResult
import com.example.offbyone.core.judge.PythonJudgeClient
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.data.preferences.AppPreferences
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.data.repository.UserDataRepository
import com.example.offbyone.domain.model.ProblemDetail
import com.example.offbyone.domain.model.ProblemStatus
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.UserProgress
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class WorkspaceUiState(
    val slug: String = "",
    val apiId: Int? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val detail: ProblemDetail? = null,
    val similarProblems: List<ProblemSummary> = emptyList(),
    val warmupProblem: ProblemSummary? = null,
    val nextHarderProblems: List<ProblemSummary> = emptyList(),
    val showSmartHint: Boolean = false,
    val progress: UserProgress = UserProgress(slug = ""),
    val code: String = "",
    val hasLoadedInitialCode: Boolean = false,
    val notesInput: String = "",
    val hasEditedNotes: Boolean = false,
    val notesSavedBanner: Boolean = false,
    val customInputJson: String = "",
    val useCustomInput: Boolean = false,
    val isRunnerWarming: Boolean = false,
    val isRunnerReady: Boolean = false,
    val isExecuting: Boolean = false,
    val executionProgressText: String = "",
    val judgeResult: JudgeResult? = null,
    val lastRunWasSubmit: Boolean = false,
    val revealedHiddenCases: Set<Int> = emptySet(),
    val revealedHintsCount: Int = 0,
    val showEditorial: Boolean = false,
    val isMockMode: Boolean = false,
    val mockRemainingSeconds: Long? = null,
    val mockExpired: Boolean = false,
    val fsrsPreviewDays: Map<FsrsRating, Int> = emptyMap(),
    val fsrsRatedLabel: String? = null,
    val recentAttempts: List<AttemptLogEntity> = emptyList(),
    val outputSwitchTick: Int = 0,
    val isDraftSaved: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = WorkspaceViewModel.Factory::class)
class WorkspaceViewModel @AssistedInject constructor(
    @Assisted("slug") private val initialSlug: String,
    @Assisted("apiId") private val initialApiId: Int?,
    @Assisted("mockSessionId") private val mockSessionId: Long?,
    private val catalogRepository: CatalogRepository,
    private val userDataRepository: UserDataRepository,
    private val appPreferences: AppPreferences,
    private val judgeClient: PythonJudgeClient,
    private val fsrsScheduler: FsrsScheduler
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("slug") slug: String,
            @Assisted("apiId") apiId: Int? = null,
            @Assisted("mockSessionId") mockSessionId: Long? = null
        ): WorkspaceViewModel
    }

    private val activeSlug = MutableStateFlow(initialSlug)

    private val _uiState = MutableStateFlow(
        WorkspaceUiState(
            slug = initialSlug,
            apiId = initialApiId,
            isMockMode = mockSessionId != null
        )
    )
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private var draftSaveJob: Job? = null
    private var executionJob: Job? = null
    private var smartContextResolveJob: Job? = null

    init {
        if (initialSlug.isNotBlank()) {
            viewModelScope.launch {
                appPreferences.setLastOpenedSlug(initialSlug)
            }
        }
        observeUserProgress()
        observeAttempts()
        observeProblemDetailFlow()
        loadProblemAndDraft()
        warmupRunner()
        if (mockSessionId != null) {
            observeMockTimer(mockSessionId)
        }
    }

    private fun currentSlug(): String = activeSlug.value.ifBlank { _uiState.value.detail?.slug.orEmpty() }

    private fun currentApiId(): Int? =
        _uiState.value.detail?.effectiveApiId ?: _uiState.value.apiId ?: initialApiId

    private fun warmupRunner() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRunnerWarming = true) }
            val ready = judgeClient.warmup()
            _uiState.update { it.copy(isRunnerWarming = false, isRunnerReady = ready) }
        }
    }

    private fun observeUserProgress() {
        viewModelScope.launch {
            activeSlug
                .filter { it.isNotBlank() }
                .flatMapLatest { slug -> userDataRepository.observeProgress(slug) }
                .collectLatest { progress ->
                    val cardState = FsrsCardState(
                        stability = progress.fsrsStability,
                        difficulty = progress.fsrsDifficulty,
                        reps = progress.fsrsReps,
                        lapses = progress.fsrsLapses,
                        lastReviewedAtMillis = progress.lastReviewedAt
                    )
                    val previews = fsrsScheduler.previewIntervals(cardState)
                    _uiState.update { state ->
                        state.copy(
                            progress = progress,
                            notesInput = if (state.hasEditedNotes) state.notesInput else progress.notesMd,
                            fsrsPreviewDays = previews
                        )
                    }
                }
        }
    }

    private fun observeAttempts() {
        viewModelScope.launch {
            activeSlug
                .filter { it.isNotBlank() }
                .flatMapLatest { slug -> userDataRepository.observeAttemptsForSlug(slug) }
                .collectLatest { attempts ->
                    _uiState.update { it.copy(recentAttempts = attempts) }
                }
        }
    }

    private fun observeProblemDetailFlow() {
        viewModelScope.launch {
            activeSlug
                .filter { it.isNotBlank() }
                .flatMapLatest { slug -> catalogRepository.observeProblemDetail(slug) }
                .collectLatest { detail ->
                    if (detail != null) {
                        val similar = catalogRepository.getProblemsBySlugs(detail.similarSlugs)
                        val defaultCustom = detail.exampleTestCases.firstOrNull()?.stdin ?: "{}"
                        _uiState.update { state ->
                            val initialCode = if (state.hasLoadedInitialCode) {
                                state.code
                            } else {
                                detail.starterPython ?: DEFAULT_SCRATCHPAD_CODE
                            }
                            state.copy(
                                slug = detail.slug,
                                apiId = detail.effectiveApiId ?: state.apiId,
                                isLoading = false,
                                errorMessage = null,
                                detail = detail,
                                similarProblems = similar,
                                customInputJson = state.customInputJson.ifBlank { defaultCustom },
                                code = initialCode
                            )
                        }
                        resolveSmartContextProblems(detail)
                    }
                }
        }
    }

    fun loadProblemAndDraft() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.detail == null, errorMessage = null) }
            val startingSlug = currentSlug()
            if (startingSlug.isNotBlank()) {
                val savedDraft = userDataRepository.getDraft(startingSlug, "python")
                if (savedDraft != null) {
                    _uiState.update {
                        it.copy(
                            code = savedDraft,
                            hasLoadedInitialCode = true,
                            isDraftSaved = true
                        )
                    }
                }
            }

            val result = catalogRepository.getOrFetchProblemDetail(
                slug = startingSlug,
                apiId = currentApiId()
            )
            result.onSuccess { detail ->
                if (detail.slug.isNotBlank() && activeSlug.value != detail.slug) {
                    activeSlug.value = detail.slug
                    appPreferences.setLastOpenedSlug(detail.slug)
                    val savedDraft = userDataRepository.getDraft(detail.slug, "python")
                    if (savedDraft != null) {
                        _uiState.update {
                            it.copy(
                                code = savedDraft,
                                hasLoadedInitialCode = true,
                                isDraftSaved = true
                            )
                        }
                    }
                }
                detail.effectiveApiId?.let { resolvedId ->
                    userDataRepository.linkApiIdIfMissing(detail.slug, resolvedId)
                }

                val similar = catalogRepository.getProblemsBySlugs(detail.similarSlugs)
                val defaultCustom = detail.exampleTestCases.firstOrNull()?.stdin ?: "{}"
                _uiState.update { state ->
                    val codeToShow = if (state.hasLoadedInitialCode) {
                        state.code
                    } else {
                        detail.starterPython ?: DEFAULT_SCRATCHPAD_CODE
                    }
                    state.copy(
                        slug = detail.slug,
                        apiId = detail.effectiveApiId ?: state.apiId,
                        isLoading = false,
                        errorMessage = null,
                        detail = detail,
                        similarProblems = similar,
                        customInputJson = state.customInputJson.ifBlank { defaultCustom },
                        code = codeToShow,
                        hasLoadedInitialCode = true
                    )
                }
                resolveSmartContextProblems(detail)
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        errorMessage = if (state.detail == null) {
                            err.toUserFriendlyMessage("Couldn't load this problem right now.")
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    private fun resolveSmartContextProblems(detail: ProblemDetail) {
        val sc = detail.smartContext ?: return
        val ids = buildList {
            sc.warmupId?.let { add(it) }
            addAll(sc.nextHarderIds)
        }.distinct()
        if (ids.isEmpty()) return

        smartContextResolveJob?.cancel()
        smartContextResolveJob = viewModelScope.launch {
            val resolved = catalogRepository.resolveProblemsByApiIds(ids)
            _uiState.update { state ->
                state.copy(
                    warmupProblem = sc.warmupId?.let { resolved[it] },
                    nextHarderProblems = sc.nextHarderIds.mapNotNull { resolved[it] }
                )
            }
        }
    }

    private fun observeMockTimer(sessionId: Long) {
        viewModelScope.launch {
            userDataRepository.observeMockSession(sessionId).collectLatest { session ->
                if (session == null) return@collectLatest
                val endTimeMs = session.startedAt + session.durationMinutes * 60_000L
                while (true) {
                    val remainingSec = ((endTimeMs - System.currentTimeMillis()) / 1000L)
                        .coerceAtLeast(0L)
                    val expired = session.completedAt != null || remainingSec == 0L
                    _uiState.update {
                        it.copy(
                            mockRemainingSeconds = remainingSec,
                            mockExpired = expired
                        )
                    }
                    if (expired) break
                    delay(1_000L)
                }
            }
        }
    }

    fun onCodeChanged(newCode: String) {
        val slug = currentSlug()
        _uiState.update {
            it.copy(
                code = newCode,
                hasLoadedInitialCode = true,
                isDraftSaved = false
            )
        }
        if (slug.isBlank()) return
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(500L)
            userDataRepository.saveDraft(slug, newCode, "python")
            _uiState.update { it.copy(isDraftSaved = true) }
        }
    }

    fun saveDraftNow() {
        draftSaveJob?.cancel()
        val state = _uiState.value
        val slug = currentSlug()
        if (!state.hasLoadedInitialCode || slug.isBlank()) return
        viewModelScope.launch {
            userDataRepository.saveDraft(slug, state.code, "python")
            _uiState.update { it.copy(isDraftSaved = true) }
        }
    }

    fun resetToStarter() {
        val starter = _uiState.value.detail?.starterPython ?: DEFAULT_SCRATCHPAD_CODE
        val slug = currentSlug()
        draftSaveJob?.cancel()
        _uiState.update {
            it.copy(
                code = starter,
                hasLoadedInitialCode = true,
                isDraftSaved = true
            )
        }
        if (slug.isNotBlank()) {
            viewModelScope.launch {
                userDataRepository.saveDraft(slug, starter, "python")
            }
        }
    }

    fun toggleBookmark() {
        val slug = currentSlug()
        if (slug.isBlank()) return
        viewModelScope.launch {
            userDataRepository.toggleBookmark(slug, apiId = currentApiId())
        }
    }

    fun onNotesChanged(text: String) {
        _uiState.update {
            it.copy(
                notesInput = text,
                hasEditedNotes = true,
                notesSavedBanner = false
            )
        }
    }

    fun saveNotes() {
        val slug = currentSlug()
        if (slug.isBlank()) return
        val text = _uiState.value.notesInput
        viewModelScope.launch {
            userDataRepository.saveNotes(slug, text, apiId = currentApiId())
            _uiState.update {
                it.copy(
                    hasEditedNotes = false,
                    notesSavedBanner = true
                )
            }
        }
    }

    fun onCustomInputChanged(text: String) {
        _uiState.update { it.copy(customInputJson = text) }
    }

    fun onUseCustomInputChanged(enabled: Boolean) {
        _uiState.update { it.copy(useCustomInput = enabled) }
    }

    fun revealNextHint() {
        val state = _uiState.value
        if (state.isMockMode) return
        val total = state.detail?.hints?.size ?: 0
        if (state.revealedHintsCount < total) {
            _uiState.update { it.copy(revealedHintsCount = it.revealedHintsCount + 1) }
        }
    }

    fun toggleSmartHint() {
        if (_uiState.value.isMockMode) return
        _uiState.update { it.copy(showSmartHint = !it.showSmartHint) }
    }

    fun toggleEditorial() {
        if (_uiState.value.isMockMode) return
        _uiState.update { it.copy(showEditorial = !it.showEditorial) }
    }

    fun toggleRevealHiddenCase(index: Int) {
        _uiState.update { state ->
            val updated = state.revealedHiddenCases.toMutableSet()
            if (!updated.add(index)) updated.remove(index)
            state.copy(revealedHiddenCases = updated)
        }
    }

    fun runCode() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (state.isExecuting) return
        val slug = currentSlug().ifBlank { detail.slug }

        val runCustom = !detail.hasPythonJudge || state.useCustomInput
        val cases = if (runCustom) {
            val stdinText = state.customInputJson.ifBlank { "{}" }
            listOf(JudgeCaseInput(stdin = stdinText, expectedStdout = "", hidden = false))
        } else {
            detail.exampleTestCases.map { tc ->
                JudgeCaseInput(stdin = tc.stdin, expectedStdout = tc.expectedStdout, hidden = false)
            }
        }

        if (cases.isEmpty()) {
            _uiState.update {
                it.copy(
                    judgeResult = JudgeResult(
                        verdict = "RUN",
                        passed = 0,
                        total = 0,
                        error = "No example test cases available. Enable Custom JSON input to test."
                    ),
                    lastRunWasSubmit = false,
                    outputSwitchTick = it.outputSwitchTick + 1
                )
            }
            return
        }

        saveDraftNow()
        executionJob?.cancel()
        executionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    executionProgressText = "Preparing Python runner…",
                    revealedHiddenCases = emptySet(),
                    lastRunWasSubmit = false,
                    outputSwitchTick = it.outputSwitchTick + 1
                )
            }

            val result = judgeClient.execute(
                code = state.code,
                cases = cases,
                isCustom = runCustom,
                mode = "solution",
                onCaseProgress = { idx, total ->
                    _uiState.update {
                        it.copy(executionProgressText = "Running case ${idx + 1} / $total…")
                    }
                }
            )

            if (!runCustom && detail.hasPythonJudge && slug.isNotBlank()) {
                userDataRepository.recordAttempt(
                    slug = slug,
                    mode = "run",
                    verdict = result.verdict,
                    passed = result.passed,
                    total = result.total,
                    runtimeMs = result.runtimeMs,
                    apiId = detail.effectiveApiId ?: currentApiId()
                )
            }

            _uiState.update {
                it.copy(
                    isExecuting = false,
                    executionProgressText = "",
                    isRunnerReady = result.verdict != "TLE" && result.verdict != "RE",
                    judgeResult = result
                )
            }
        }
    }

    fun submitCode() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (!detail.hasPythonJudge || state.isExecuting) return
        val slug = currentSlug().ifBlank { detail.slug }

        val cases = buildList {
            detail.exampleTestCases.forEach { tc ->
                add(JudgeCaseInput(stdin = tc.stdin, expectedStdout = tc.expectedStdout, hidden = false))
            }
            detail.hiddenTestCases.forEach { tc ->
                add(JudgeCaseInput(stdin = tc.stdin, expectedStdout = tc.expectedStdout, hidden = true))
            }
        }

        if (cases.isEmpty()) return

        saveDraftNow()
        executionJob?.cancel()
        executionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    executionProgressText = "Running full judge suite…",
                    revealedHiddenCases = emptySet(),
                    lastRunWasSubmit = true,
                    fsrsRatedLabel = null,
                    outputSwitchTick = it.outputSwitchTick + 1
                )
            }

            val result = judgeClient.execute(
                code = state.code,
                cases = cases,
                isCustom = false,
                mode = "solution",
                onCaseProgress = { idx, total ->
                    _uiState.update {
                        it.copy(executionProgressText = "Judging case ${idx + 1} / $total…")
                    }
                }
            )

            val mode = if (mockSessionId != null) "mock" else "submit"
            userDataRepository.recordAttempt(
                slug = slug,
                mode = mode,
                verdict = result.verdict,
                passed = result.passed,
                total = result.total,
                runtimeMs = result.runtimeMs,
                apiId = detail.effectiveApiId ?: currentApiId()
            )
            if (mockSessionId != null && result.verdict == "AC") {
                userDataRepository.refreshMockSolvedCount(mockSessionId)
            }

            _uiState.update {
                it.copy(
                    isExecuting = false,
                    executionProgressText = "",
                    isRunnerReady = result.verdict != "TLE" && result.verdict != "RE",
                    judgeResult = result
                )
            }
        }
    }

    fun markPracticeSolved() {
        val slug = currentSlug()
        if (slug.isBlank()) return
        viewModelScope.launch {
            userDataRepository.recordAttempt(
                slug = slug,
                mode = "practice_mark",
                verdict = "AC",
                passed = 0,
                total = 0,
                runtimeMs = 0L,
                apiId = currentApiId()
            )
            _uiState.update {
                it.copy(
                    lastRunWasSubmit = true,
                    outputSwitchTick = it.outputSwitchTick + 1
                )
            }
        }
    }

    fun toggleMarkSolvedLocally() {
        val slug = currentSlug()
        if (slug.isBlank()) return
        val currentlySolved = _uiState.value.progress.status == ProblemStatus.SOLVED
        val resolvedApiId = currentApiId()
        viewModelScope.launch {
            if (currentlySolved) {
                userDataRepository.setProblemSolved(
                    slug = slug,
                    solved = false,
                    apiId = resolvedApiId
                )
            } else {
                userDataRepository.recordAttempt(
                    slug = slug,
                    mode = "practice_mark",
                    verdict = "AC",
                    passed = 0,
                    total = 0,
                    runtimeMs = 0L,
                    apiId = resolvedApiId
                )
            }
        }
    }

    fun rateFsrs(rating: FsrsRating) {
        val slug = currentSlug()
        if (slug.isBlank()) return
        val progress = _uiState.value.progress
        val cardState = FsrsCardState(
            stability = progress.fsrsStability,
            difficulty = progress.fsrsDifficulty,
            reps = progress.fsrsReps,
            lapses = progress.fsrsLapses,
            lastReviewedAtMillis = progress.lastReviewedAt
        )
        val schedule = fsrsScheduler.schedule(cardState, rating)
        viewModelScope.launch {
            userDataRepository.updateFsrsSchedule(
                slug = slug,
                stability = schedule.stability,
                difficulty = schedule.difficulty,
                reps = schedule.reps,
                lapses = schedule.lapses,
                reviewedAt = schedule.reviewedAtMillis,
                nextReviewAt = schedule.nextReviewAtMillis
            )
            _uiState.update {
                it.copy(
                    fsrsRatedLabel = "Scheduled for ${formatIntervalDays(schedule.intervalDays)} (${rating.label})"
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        draftSaveJob?.cancel()
        val state = _uiState.value
        val slug = currentSlug()
        if (state.hasLoadedInitialCode && slug.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                userDataRepository.saveDraft(slug, state.code, "python")
            }
        }
    }

    companion object {
        private const val DEFAULT_SCRATCHPAD_CODE = """class Solution:
    def solve(self):
        pass
"""

        fun formatIntervalDays(days: Int): String = when {
            days <= 1 -> "1 day"
            days < 30 -> "$days days"
            days < 365 -> (days / 30.0).let { if (it < 2) "1 mo" else "${it.toInt()} mos" }
            else -> String.format(Locale.US, "%.1f yr", days / 365.0)
        }
    }
}
