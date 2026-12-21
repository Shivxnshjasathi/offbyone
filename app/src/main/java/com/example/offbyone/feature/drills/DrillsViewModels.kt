package com.example.offbyone.feature.drills

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.offbyone.core.network.toUserFriendlyMessage
import com.example.offbyone.data.repository.CatalogRepository
import com.example.offbyone.domain.model.DynamicParsonsItem
import com.example.offbyone.domain.model.DynamicPatternSprintItem
import com.example.offbyone.domain.model.PatternOption
import com.example.offbyone.domain.model.PatternTaxonomyItem
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val COMPLEXITY_POOL = listOf(
    "O(1)",
    "O(log n)",
    "O(n)",
    "O(n log n)",
    "O(n^2)",
    "O(2^n)",
    "O(V + E)"
)

fun buildComplexityOptions(correctValue: String, seedKey: String): List<String> {
    val cleanCorrect = correctValue.trim()
    val distractors = COMPLEXITY_POOL
        .filterNot { it.equals(cleanCorrect, ignoreCase = true) }
        .shuffled(Random(seedKey.hashCode().toLong()))
        .take(3)
    val all = (listOf(cleanCorrect) + distractors).distinct()
    return all.sortedBy { opt ->
        val idx = COMPLEXITY_POOL.indexOfFirst { it.equals(opt, ignoreCase = true) }
        if (idx >= 0) idx else Int.MAX_VALUE
    }
}

fun formatParsonsBlock(code: String, indentLevel: Int): String {
    val prefix = "    ".repeat(indentLevel.coerceAtLeast(0))
    return code.split('\n').joinToString("\n") { line ->
        if (line.isEmpty()) line else prefix + line
    }
}

@Immutable
data class PatternSprintPresentation(
    val id: Int,
    val title: String,
    val difficulty: String,
    val options: List<PatternOption>
)

@Immutable
data class PatternSprintUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val availableTopics: List<PatternTaxonomyItem> = emptyList(),
    val selectedTopic: String? = null,
    val selectedDifficulty: String? = null,
    val seed: String = "",
    val totalAvailable: Int = 0,
    val items: List<PatternSprintPresentation> = emptyList(),
    val currentIndex: Int = 0,
    val currentItem: PatternSprintPresentation? = null,
    val problemSlug: String = "",
    val problemStatementMd: String? = null,
    val constraintsMd: String? = null,
    val isFetchingStatement: Boolean = false,
    val statementOfflineError: String? = null,
    val selectedPatternId: String? = null,
    val secondsRemaining: Int = 60,
    val isSubmitted: Boolean = false,
    val timedOut: Boolean = false,
    val revealedCorrectPatternId: String? = null,
    val revealedCorrectPatternLabel: String? = null,
    val isCorrect: Boolean = false
)

@HiltViewModel(assistedFactory = PatternSprintViewModel.Factory::class)
class PatternSprintViewModel @AssistedInject constructor(
    @Assisted("drillId") private val initialDrillId: String?,
    @Assisted("topic") private val initialTopic: String?,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("drillId") initialDrillId: String? = null,
            @Assisted("topic") initialTopic: String? = null
        ): PatternSprintViewModel
    }

    private val _uiState = MutableStateFlow(
        PatternSprintUiState(selectedTopic = initialTopic?.takeIf { it.isNotBlank() })
    )
    val uiState: StateFlow<PatternSprintUiState> = _uiState.asStateFlow()

    // Kept strictly internal until submit() so correct_pattern is never exposed in UI state before submit
    private var rawItems: List<DynamicPatternSprintItem> = emptyList()
    private var timerJob: Job? = null
    private var statementJob: Job? = null
    private var batchJob: Job? = null

    init {
        viewModelScope.launch {
            catalogRepository.fetchApiManifest().onSuccess { manifest ->
                _uiState.update { it.copy(availableTopics = manifest.patternTaxonomy) }
            }
        }
        loadBatch()
    }

    fun setTopic(topicId: String?) {
        val normalized = topicId?.takeIf { it.isNotBlank() }
        val next = if (_uiState.value.selectedTopic == normalized) null else normalized
        _uiState.update { it.copy(selectedTopic = next) }
        loadBatch()
    }

    fun setDifficulty(difficulty: String?) {
        val next = if (_uiState.value.selectedDifficulty == difficulty) null else difficulty
        _uiState.update { it.copy(selectedDifficulty = next) }
        loadBatch()
    }

    fun loadBatch(customSeed: String? = null) {
        batchJob?.cancel()
        timerJob?.cancel()
        statementJob?.cancel()
        batchJob = viewModelScope.launch {
            val state = _uiState.value
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    isSubmitted = false,
                    timedOut = false,
                    selectedPatternId = null,
                    revealedCorrectPatternId = null,
                    revealedCorrectPatternLabel = null,
                    isCorrect = false
                )
            }
            val solvedIds = catalogRepository.observeSolvedApiIds().first()
            val result = catalogRepository.fetchDynamicPatternSprint(
                topic = state.selectedTopic,
                difficulty = state.selectedDifficulty,
                count = 5,
                seed = customSeed,
                solvedApiIds = solvedIds
            )
            result.onSuccess { batch ->
                rawItems = batch.items
                val presentations = batch.items.map { item ->
                    PatternSprintPresentation(
                        id = item.id,
                        title = item.title,
                        difficulty = item.difficulty,
                        options = item.options
                    )
                }
                if (presentations.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "No Pattern Sprint items matched the selected filters.",
                            items = emptyList(),
                            currentItem = null,
                            seed = batch.seed,
                            totalAvailable = batch.totalAvailable
                        )
                    }
                } else {
                    val targetIdx = initialDrillId?.toIntOrNull()?.let { id ->
                        presentations.indexOfFirst { it.id == id }.takeIf { it >= 0 }
                    } ?: 0
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = null,
                            seed = batch.seed,
                            totalAvailable = batch.totalAvailable,
                            items = presentations
                        )
                    }
                    selectItemInternal(presentations, targetIdx)
                }
            }.onFailure { err ->
                rawItems = emptyList()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.toUserFriendlyMessage("Couldn't load Pattern Sprint right now."),
                        items = emptyList(),
                        currentItem = null
                    )
                }
            }
        }
    }

    fun newSeedBatch() {
        val randomSeed = System.currentTimeMillis().toString()
        loadBatch(customSeed = randomSeed)
    }

    fun selectDrill(index: Int) {
        val items = _uiState.value.items
        if (index in items.indices) {
            selectItemInternal(items, index)
        }
    }

    fun nextDrill() {
        val items = _uiState.value.items
        if (items.isEmpty()) return
        val next = (_uiState.value.currentIndex + 1) % items.size
        selectItemInternal(items, next)
    }

    fun retryFetchStatement() {
        val id = _uiState.value.currentItem?.id ?: return
        loadProblemStatement(id)
    }

    fun selectPattern(optionId: String) {
        if (_uiState.value.isSubmitted) return
        _uiState.update { it.copy(selectedPatternId = optionId) }
    }

    fun submit(timedOut: Boolean = false) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        val raw = rawItems.getOrNull(state.currentIndex) ?: return
        if (state.isSubmitted) return
        timerJob?.cancel()

        val correctId = raw.correctPattern
        val correctLabel = item.options.firstOrNull { it.id == correctId }?.label ?: correctId
        val isCorrect = state.selectedPatternId == correctId

        _uiState.update {
            it.copy(
                isSubmitted = true,
                timedOut = timedOut,
                revealedCorrectPatternId = correctId,
                revealedCorrectPatternLabel = correctLabel,
                isCorrect = isCorrect
            )
        }
    }

    private fun selectItemInternal(items: List<PatternSprintPresentation>, index: Int) {
        val item = items[index]
        val shuffledOpts = item.options.shuffled(Random(item.id.toLong()))
        val presentation = item.copy(options = shuffledOpts)
        _uiState.update {
            it.copy(
                currentIndex = index,
                currentItem = presentation,
                problemSlug = "",
                problemStatementMd = null,
                constraintsMd = null,
                statementOfflineError = null,
                selectedPatternId = null,
                secondsRemaining = 60,
                isSubmitted = false,
                timedOut = false,
                revealedCorrectPatternId = null,
                revealedCorrectPatternLabel = null,
                isCorrect = false
            )
        }
        loadProblemStatement(item.id)
        startTimer()
    }

    private fun loadProblemStatement(apiId: Int) {
        statementJob?.cancel()
        statementJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFetchingStatement = true,
                    problemStatementMd = null,
                    constraintsMd = null,
                    statementOfflineError = null
                )
            }
            val res = catalogRepository.fetchApiProblemDetail(apiId)
            res.onSuccess { detail ->
                _uiState.update {
                    it.copy(
                        isFetchingStatement = false,
                        problemSlug = detail.slug,
                        problemStatementMd = detail.statementMd,
                        constraintsMd = detail.constraintsMd.takeIf { c -> c.isNotBlank() },
                        statementOfflineError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFetchingStatement = false,
                        statementOfflineError = err.toUserFriendlyMessage("Problem statement unavailable offline.")
                    )
                }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_uiState.value.secondsRemaining > 0 && !_uiState.value.isSubmitted) {
                delay(1_000L)
                val next = _uiState.value.secondsRemaining - 1
                _uiState.update { it.copy(secondsRemaining = next) }
                if (next <= 0 && !_uiState.value.isSubmitted) {
                    submit(timedOut = true)
                }
            }
        }
    }
}

@Immutable
data class EditableParsonsBlock(
    val id: String,
    val code: String,
    val targetIndentLevel: Int,
    val userIndentLevel: Int
)

@Immutable
data class ParsonsCheckResult(
    val isAllCorrect: Boolean,
    val orderChecked: Boolean,
    val orderCorrect: Boolean?,
    val indentCorrectCount: Int,
    val totalBlocks: Int,
    val wrongBlockIds: Set<String>
)

@Immutable
data class ParsonsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val apiStatusBanner: String? = null,
    val isOfflineFallback: Boolean = false,
    val availableTopics: List<PatternTaxonomyItem> = emptyList(),
    val selectedTopic: String? = null,
    val totalAvailable: Int = 0,
    val drills: List<DynamicParsonsItem> = emptyList(),
    val currentIndex: Int = 0,
    val currentDrill: DynamicParsonsItem? = null,
    val blocks: List<EditableParsonsBlock> = emptyList(),
    val selectedBlockId: String? = null,
    val checkResult: ParsonsCheckResult? = null,
    val isRevealing: Boolean = false,
    val revealError: String? = null,
    val revealedCorrectOrder: List<String>? = null,
    val showSolution: Boolean = false
)

@HiltViewModel(assistedFactory = ParsonsViewModel.Factory::class)
class ParsonsViewModel @AssistedInject constructor(
    @Assisted("drillId") private val initialDrillId: String?,
    @Assisted("topic") private val initialTopic: String?,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("drillId") initialDrillId: String? = null,
            @Assisted("topic") initialTopic: String? = null
        ): ParsonsViewModel
    }

    private val _uiState = MutableStateFlow(
        ParsonsUiState(selectedTopic = initialTopic?.takeIf { it.isNotBlank() })
    )
    val uiState: StateFlow<ParsonsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var offlineCorrectOrdersById: Map<String, List<String>> = emptyMap()

    init {
        viewModelScope.launch {
            catalogRepository.fetchApiManifest().onSuccess { manifest ->
                _uiState.update { it.copy(availableTopics = manifest.patternTaxonomy) }
            }.onFailure {
                val localTopics = OFFLINE_PARSONS_TOPICS
                _uiState.update { state ->
                    if (state.availableTopics.isEmpty()) state.copy(availableTopics = localTopics) else state
                }
            }
        }
        loadDrills()
    }

    fun setTopic(topicId: String?) {
        val normalized = topicId?.takeIf { it.isNotBlank() }
        val next = if (_uiState.value.selectedTopic == normalized) null else normalized
        _uiState.update { it.copy(selectedTopic = next) }
        loadDrills()
    }

    fun loadDrills() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val topic = _uiState.value.selectedTopic
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    apiStatusBanner = null,
                    isOfflineFallback = false,
                    selectedBlockId = null,
                    revealError = null,
                    revealedCorrectOrder = null,
                    showSolution = false,
                    checkResult = null
                )
            }
            // Default load strictly keeps reveal=false and count in 1..5 per backend API constraint
            val result = catalogRepository.fetchDynamicParsons(
                topic = topic,
                count = PARSONS_MAX_API_COUNT,
                reveal = false
            )
            result.onSuccess { batch ->
                if (batch.items.isNotEmpty()) {
                    offlineCorrectOrdersById = emptyMap()
                    val idx = initialDrillId?.let { id ->
                        batch.items.indexOfFirst { it.id == id }
                    }?.takeIf { it >= 0 } ?: 0
                    _uiState.update {
                        it.copy(
                            totalAvailable = batch.totalAvailable,
                            isOfflineFallback = false,
                            apiStatusBanner = null
                        )
                    }
                    loadDrill(batch.items, idx)
                } else {
                    loadOfflineFallback(
                        topic = topic,
                        banner = if (topic != null) {
                            "No remote puzzles for this topic yet · showing local practice puzzles"
                        } else {
                            "Remote queue empty · showing local practice puzzles"
                        }
                    )
                }
            }.onFailure { err ->
                val friendlyErr = err.toUserFriendlyMessage("Couldn't load remote puzzles right now.")
                loadOfflineFallback(
                    topic = topic,
                    banner = "Offline practice mode · $friendlyErr",
                    hardFailureMessage = friendlyErr
                )
            }
        }
    }

    private suspend fun loadOfflineFallback(
        topic: String?,
        banner: String,
        hardFailureMessage: String? = null
    ) {
        val roomDrills = runCatching { catalogRepository.observeParsonsDrills().first() }
            .getOrDefault(emptyList())
            .map { drill ->
                DynamicParsonsItem(
                    id = drill.id,
                    problemId = 0,
                    title = drill.title,
                    difficulty = drill.difficulty,
                    pattern = drill.pattern,
                    language = drill.language,
                    promptSummaryMd = drill.promptSummaryMd,
                    blocks = drill.blocks,
                    correctOrder = drill.correctOrder
                )
            }

        val combined = (roomDrills + OFFLINE_PARSONS_BANK)
            .distinctBy { it.id }
            .filter { item ->
                topic == null ||
                    item.pattern.equals(topic, ignoreCase = true) ||
                    item.pattern.replace("-", " ").equals(topic.replace("-", " "), ignoreCase = true)
            }

        if (combined.isEmpty()) {
            offlineCorrectOrdersById = emptyMap()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = hardFailureMessage ?: "No Parsons puzzles available for this filter.",
                    apiStatusBanner = null,
                    isOfflineFallback = false,
                    drills = emptyList(),
                    currentDrill = null,
                    blocks = emptyList(),
                    selectedBlockId = null
                )
            }
            return
        }

        offlineCorrectOrdersById = combined.mapNotNull { item ->
            item.correctOrder?.let { order -> item.id to order }
        }.toMap()

        // Strip correctOrder until user explicitly requests reveal
        val masked = combined.map { it.copy(correctOrder = null) }
        val idx = initialDrillId?.let { id ->
            masked.indexOfFirst { it.id == id }
        }?.takeIf { it >= 0 } ?: 0
        _uiState.update {
            it.copy(
                totalAvailable = masked.size,
                isOfflineFallback = true,
                apiStatusBanner = banner
            )
        }
        loadDrill(masked, idx)
    }

    fun selectDrill(index: Int) {
        val drills = _uiState.value.drills
        if (index in drills.indices) {
            loadDrill(drills, index)
        }
    }

    fun resetCurrentDrill() {
        val drills = _uiState.value.drills
        val idx = _uiState.value.currentIndex
        if (idx in drills.indices) {
            loadDrill(drills, idx, salt = System.currentTimeMillis())
        }
    }

    fun onTapBlock(blockId: String) {
        val state = _uiState.value
        val selected = state.selectedBlockId
        if (selected == null) {
            _uiState.update { it.copy(selectedBlockId = blockId) }
        } else if (selected == blockId) {
            _uiState.update { it.copy(selectedBlockId = null) }
        } else {
            val fromIdx = state.blocks.indexOfFirst { it.id == selected }
            val toIdx = state.blocks.indexOfFirst { it.id == blockId }
            if (fromIdx != -1 && toIdx != -1) {
                val mutable = state.blocks.toMutableList()
                val moved = mutable.removeAt(fromIdx)
                mutable.add(toIdx, moved)
                _uiState.update {
                    it.copy(
                        blocks = mutable,
                        selectedBlockId = null,
                        checkResult = null
                    )
                }
            } else {
                _uiState.update { it.copy(selectedBlockId = null) }
            }
        }
    }

    fun moveBlock(fromIndex: Int, toIndex: Int) {
        val list = _uiState.value.blocks
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val mutable = list.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        _uiState.update {
            it.copy(
                blocks = mutable,
                selectedBlockId = null,
                checkResult = null
            )
        }
    }

    fun adjustIndent(blockId: String, delta: Int) {
        _uiState.update { state ->
            val updated = state.blocks.map { block ->
                if (block.id == blockId) {
                    block.copy(userIndentLevel = (block.userIndentLevel + delta).coerceIn(0, 6))
                } else {
                    block
                }
            }
            state.copy(
                blocks = updated,
                checkResult = null
            )
        }
    }

    /**
     * Checks indentation locally without requesting `reveal=true`.
     * If the user has already explicitly revealed `correctOrder`, checks order too.
     */
    fun checkIndentation() {
        val state = _uiState.value
        val drill = state.currentDrill ?: return
        val order = state.revealedCorrectOrder ?: drill.correctOrder
        evaluateBlocks(state.blocks, order)
    }

    /**
     * Explicitly passes `reveal=true` only on user request, verifies both block order and indentation,
     * and toggles/displays the revealed solution.
     */
    fun revealAndVerifySolution() {
        val state = _uiState.value
        val drill = state.currentDrill ?: return
        val cachedOrder = state.revealedCorrectOrder ?: drill.correctOrder
        if (cachedOrder != null) {
            val nextShow = !state.showSolution
            _uiState.update { it.copy(showSolution = nextShow) }
            evaluateBlocks(state.blocks, cachedOrder)
            return
        }
        val offlineOrder = if (state.isOfflineFallback) offlineCorrectOrdersById[drill.id] else null
        if (offlineOrder != null) {
            _uiState.update {
                it.copy(
                    revealedCorrectOrder = offlineOrder,
                    showSolution = true,
                    revealError = null
                )
            }
            evaluateBlocks(state.blocks, offlineOrder)
            return
        }
        if (state.isRevealing) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRevealing = true, revealError = null) }
            val result = catalogRepository.fetchDynamicParsons(
                topic = state.selectedTopic,
                count = PARSONS_MAX_API_COUNT,
                reveal = true
            )
            result.onSuccess { batch ->
                val matched = batch.items.firstOrNull { it.id == drill.id }
                val order = matched?.correctOrder
                if (order == null) {
                    _uiState.update {
                        it.copy(
                            isRevealing = false,
                            revealError = "Solution order isn't available for this puzzle yet."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isRevealing = false,
                            revealError = null,
                            revealedCorrectOrder = order,
                            showSolution = true
                        )
                    }
                    evaluateBlocks(_uiState.value.blocks, order)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRevealing = false,
                        revealError = err.toUserFriendlyMessage("Couldn't verify the solution right now.")
                    )
                }
            }
        }
    }

    private fun evaluateBlocks(
        blocks: List<EditableParsonsBlock>,
        correctOrder: List<String>?
    ) {
        val wrongIds = mutableSetOf<String>()
        var indentOk = 0
        val orderMatches = if (correctOrder != null) {
            blocks.map { it.id } == correctOrder
        } else {
            null
        }

        blocks.forEachIndexed { idx, block ->
            val indentMatches = block.userIndentLevel == block.targetIndentLevel
            if (indentMatches) indentOk++
            val posMatches = correctOrder == null || block.id == correctOrder.getOrNull(idx)
            if (!indentMatches || !posMatches) {
                wrongIds.add(block.id)
            }
        }

        _uiState.update {
            it.copy(
                checkResult = ParsonsCheckResult(
                    isAllCorrect = (orderMatches == true) && indentOk == blocks.size,
                    orderChecked = correctOrder != null,
                    orderCorrect = orderMatches,
                    indentCorrectCount = indentOk,
                    totalBlocks = blocks.size,
                    wrongBlockIds = wrongIds
                )
            )
        }
    }

    private fun loadDrill(
        drills: List<DynamicParsonsItem>,
        index: Int,
        salt: Long = 0L
    ) {
        val drill = drills[index]
        val rng = Random(drill.id.hashCode().toLong() + salt)
        var shuffled = drill.blocks.shuffled(rng)
        // Avoid trivial initial identity order if possible
        if (drill.blocks.size > 1 && shuffled.map { it.id } == drill.blocks.map { it.id }) {
            shuffled = shuffled.drop(1) + shuffled.first()
        }
        val editable = shuffled.map { b ->
            EditableParsonsBlock(
                id = b.id,
                code = b.code,
                targetIndentLevel = b.indentLevel,
                userIndentLevel = 0
            )
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = null,
                drills = drills,
                currentIndex = index,
                currentDrill = drill,
                blocks = editable,
                selectedBlockId = null,
                checkResult = null,
                isRevealing = false,
                revealError = null,
                revealedCorrectOrder = drill.correctOrder,
                showSolution = false
            )
        }
    }

    companion object {
        const val PARSONS_MAX_API_COUNT = 5

        private val OFFLINE_PARSONS_TOPICS = listOf(
            PatternTaxonomyItem("arrays-hashing", "Arrays & Hashing", 0, "heuristic", 0, emptyMap()),
            PatternTaxonomyItem("two-pointers", "Two Pointers", 0, "heuristic", 0, emptyMap()),
            PatternTaxonomyItem("sliding-window", "Sliding Window", 0, "heuristic", 0, emptyMap()),
            PatternTaxonomyItem("stack", "Stack", 0, "heuristic", 0, emptyMap()),
            PatternTaxonomyItem("binary-search", "Binary Search", 0, "heuristic", 0, emptyMap()),
            PatternTaxonomyItem("dynamic-programming", "Dynamic Programming", 0, "heuristic", 0, emptyMap())
        )

        private val OFFLINE_PARSONS_BANK = listOf(
            DynamicParsonsItem(
                id = "local-par-two-sum",
                problemId = 0,
                title = "Two Sum (Hash Map)",
                difficulty = "Easy",
                pattern = "arrays-hashing",
                language = "python",
                promptSummaryMd = "Return indices of two numbers in `nums` that add up to `target` in `O(n)` time.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("ts1", "seen = {}", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("ts2", "for i, num in enumerate(nums):", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("ts3", "need = target - num", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("ts4", "if need in seen:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("ts5", "return [seen[need], i]", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("ts6", "seen[num] = i", 1)
                ),
                correctOrder = listOf("ts1", "ts2", "ts3", "ts4", "ts5", "ts6")
            ),
            DynamicParsonsItem(
                id = "local-par-valid-palindrome",
                problemId = 0,
                title = "Container With Most Water",
                difficulty = "Medium",
                pattern = "two-pointers",
                language = "python",
                promptSummaryMd = "Shrink the narrower wall inward to maximize `min(height[l], height[r]) * (r - l)`.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("tp1", "l, r, best = 0, len(height) - 1, 0", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("tp2", "while l < r:", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("tp3", "best = max(best, min(height[l], height[r]) * (r - l))", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("tp4", "if height[l] < height[r]:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("tp5", "l += 1", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("tp6", "else:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("tp7", "r -= 1", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("tp8", "return best", 0)
                ),
                correctOrder = listOf("tp1", "tp2", "tp3", "tp4", "tp5", "tp6", "tp7", "tp8")
            ),
            DynamicParsonsItem(
                id = "local-par-binary-search",
                problemId = 0,
                title = "Classic Binary Search",
                difficulty = "Easy",
                pattern = "binary-search",
                language = "python",
                promptSummaryMd = "Find `target` in sorted array `nums` using closed bounds `[lo, hi]`.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("bs1", "lo, hi = 0, len(nums) - 1", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("bs2", "while lo <= hi:", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("bs3", "mid = (lo + hi) // 2", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("bs4", "if nums[mid] == target:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("bs5", "return mid", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("bs6", "elif nums[mid] < target:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("bs7", "lo = mid + 1", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("bs8", "else:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("bs9", "hi = mid - 1", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("bs10", "return -1", 0)
                ),
                correctOrder = listOf("bs1", "bs2", "bs3", "bs4", "bs5", "bs6", "bs7", "bs8", "bs9", "bs10")
            ),
            DynamicParsonsItem(
                id = "local-par-valid-parens",
                problemId = 0,
                title = "Valid Parentheses (Stack)",
                difficulty = "Easy",
                pattern = "stack",
                language = "python",
                promptSummaryMd = "Match closing brackets against the top of a stack.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("st1", "pairs = {')': '(', ']': '[', '}': '{'}", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("st2", "stack = []", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("st3", "for ch in s:", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("st4", "if ch in pairs:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("st5", "if not stack or stack.pop() != pairs[ch]: return False", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("st6", "else:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("st7", "stack.append(ch)", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("st8", "return not stack", 0)
                ),
                correctOrder = listOf("st1", "st2", "st3", "st4", "st5", "st6", "st7", "st8")
            ),
            DynamicParsonsItem(
                id = "local-par-sliding-window",
                problemId = 0,
                title = "Longest Substring Without Repeats",
                difficulty = "Medium",
                pattern = "sliding-window",
                language = "python",
                promptSummaryMd = "Expand `r`, shrink `l` while duplicate characters remain in `window`.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("sw1", "window, l, best = set(), 0, 0", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("sw2", "for r, ch in enumerate(s):", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("sw3", "while ch in window:", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("sw4", "window.remove(s[l]); l += 1", 2),
                    com.example.offbyone.domain.model.ParsonsBlock("sw5", "window.add(ch)", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("sw6", "best = max(best, r - l + 1)", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("sw7", "return best", 0)
                ),
                correctOrder = listOf("sw1", "sw2", "sw3", "sw4", "sw5", "sw6", "sw7")
            ),
            DynamicParsonsItem(
                id = "local-par-house-robber",
                problemId = 0,
                title = "House Robber (1D DP)",
                difficulty = "Medium",
                pattern = "dynamic-programming",
                language = "python",
                promptSummaryMd = "Maintain `rob1, rob2` representing the max loot up to `i - 2` and `i - 1`.",
                blocks = listOf(
                    com.example.offbyone.domain.model.ParsonsBlock("dp1", "rob1, rob2 = 0, 0", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("dp2", "for n in nums:", 0),
                    com.example.offbyone.domain.model.ParsonsBlock("dp3", "rob1, rob2 = rob2, max(n + rob1, rob2)", 1),
                    com.example.offbyone.domain.model.ParsonsBlock("dp4", "return rob2", 0)
                ),
                correctOrder = listOf("dp1", "dp2", "dp3", "dp4")
            )
        )
    }
}
