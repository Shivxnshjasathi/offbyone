package com.example.offbyone.feature.drills

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import com.example.offbyone.core.ui.components.AppIcons
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.offbyone.core.ui.components.AestheticCard
import com.example.offbyone.core.ui.components.AsyncMarkdown
import com.example.offbyone.core.ui.components.DifficultyBadge
import com.example.offbyone.core.ui.components.MonochromePillChip
import com.example.offbyone.core.ui.components.TactileButton
import com.example.offbyone.core.ui.theme.LocalCodeFontSize
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PatternSprintScreen(
    drillId: String?,
    topic: String? = null,
    onBack: () -> Unit,
    onOpenProblem: (String, Int?) -> Unit,
    viewModel: PatternSprintViewModel = hiltViewModel(
        key = "sprint_${drillId ?: "default"}_${topic ?: "all"}",
        creationCallback = { factory: PatternSprintViewModel.Factory ->
            factory.create(initialDrillId = drillId, initialTopic = topic)
        }
    )
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    var topicMenuExpanded by remember { mutableStateOf(false) }

    val timerFraction by animateFloatAsState(
        targetValue = (state.secondsRemaining / 60f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350),
        label = "sprintTimer"
    )
    val selectedTopicLabel = state.availableTopics
        .firstOrNull { it.id == state.selectedTopic }?.label ?: state.selectedTopic

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Pattern Sprint", style = MaterialTheme.typography.headlineSmall)
                        if (state.items.isNotEmpty()) {
                            Text(
                                text = "Item ${state.currentIndex + 1} of ${state.items.size} · seed ${state.seed}",
                                style = MonoTabularStyle.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                actions = {
                    if (state.currentItem != null) {
                        val urgent = state.secondsRemaining <= 10 && !state.isSubmitted
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (urgent) semantics.waContainer else semantics.streakContainer,
                            border = BorderStroke(
                                1.5.dp,
                                if (urgent) semantics.wa.copy(alpha = 0.5f) else semantics.streakAccent.copy(alpha = 0.5f)
                            ),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Timer,
                                    contentDescription = "Remaining time",
                                    modifier = Modifier.size(15.dp),
                                    tint = if (urgent) semantics.wa else semantics.streakText
                                )
                                Text(
                                    text = "${state.secondsRemaining}s",
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.labelLarge.fontSize,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (urgent) semantics.wa else semantics.streakText
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            if (state.currentItem != null) {
                LinearProgressIndicator(
                    progress = { timerFraction },
                    color = if (state.secondsRemaining <= 10 && !state.isSubmitted) {
                        semantics.wa
                    } else {
                        semantics.streakAccent
                    },
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Filter Row (Topic, Difficulty, New Seed)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        MonochromePillChip(
                            selected = state.selectedTopic != null,
                            label = selectedTopicLabel ?: "All Topics",
                            leadingIcon = AppIcons.FilterList,
                            onClick = { topicMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = topicMenuExpanded,
                            onDismissRequest = { topicMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All topics") },
                                onClick = {
                                    viewModel.setTopic(null)
                                    topicMenuExpanded = false
                                }
                            )
                            state.availableTopics.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.label) },
                                    onClick = {
                                        viewModel.setTopic(t.id)
                                        topicMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    listOf("Easy", "Medium", "Hard").forEach { diff ->
                        MonochromePillChip(
                            selected = state.selectedDifficulty == diff,
                            label = diff,
                            onClick = { viewModel.setDifficulty(diff) }
                        )
                    }

                    MonochromePillChip(
                        selected = false,
                        label = "New Seed",
                        leadingIcon = AppIcons.Casino,
                        onClick = viewModel::newSeedBatch
                    )
                }

                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onSurface,
                                trackColor = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }

                    state.errorMessage != null || state.currentItem == null -> {
                        AestheticCard(borderColor = semantics.hardDot.copy(alpha = 0.45f)) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.CloudOff,
                                    contentDescription = null,
                                    tint = semantics.hardText,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Pattern Sprint unavailable",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = state.errorMessage ?: "No drills returned for these filters.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TactileButton(onClick = { viewModel.loadBatch() }) {
                                    Icon(AppIcons.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Retry", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    else -> {
                        val item = state.currentItem!!

                        // Drill quick switcher
                        if (state.items.size > 1) {
                            val chipListState = rememberLazyListState()
                            LaunchedEffect(state.currentIndex) {
                                if (state.currentIndex in state.items.indices) {
                                    chipListState.animateScrollToItem(state.currentIndex)
                                }
                            }
                            LazyRow(
                                state = chipListState,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(
                                    items = state.items,
                                    key = { idx, p -> "${idx}_${p.id}" },
                                    contentType = { _, _ -> "sprint_chip" }
                                ) { idx, _ ->
                                    MonochromePillChip(
                                        selected = idx == state.currentIndex,
                                        label = "#${idx + 1}",
                                        onClick = { viewModel.selectDrill(idx) }
                                    )
                                }
                            }
                        }

                        // Title + Difficulty
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            DifficultyBadge(difficulty = item.difficulty)
                        }

                        // Problem Statement fetched from /api/problems/{id}
                        AestheticCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Problem Statement",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                when {
                                    state.isFetchingStatement -> {
                                        LinearProgressIndicator(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "Loading problem statement…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    !state.problemStatementMd.isNullOrBlank() -> {
                                        AsyncMarkdown(content = state.problemStatementMd.orEmpty())
                                    }

                                    else -> {
                                        Text(
                                            text = state.statementOfflineError
                                                ?: "Problem statement unavailable.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        TextButton(onClick = viewModel::retryFetchStatement) {
                                            Icon(AppIcons.Refresh, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retry Statement")
                                        }
                                    }
                                }

                                state.constraintsMd?.let { constraints ->
                                    Text(
                                        text = "Constraints",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    AsyncMarkdown(content = constraints)
                                }
                            }
                        }

                        Text(
                            text = "Which algorithm pattern fits best?",
                            style = MaterialTheme.typography.titleSmall
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item.options.forEach { opt ->
                                SprintOptionChip(
                                    label = opt.label,
                                    selected = state.selectedPatternId == opt.id,
                                    revealed = state.isSubmitted,
                                    isCorrectOption = state.isSubmitted && opt.id == state.revealedCorrectPatternId,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectPattern(opt.id)
                                    }
                                )
                            }
                        }

                        if (!state.isSubmitted) {
                            TactileButton(
                                onClick = { viewModel.submit(timedOut = false) },
                                enabled = state.selectedPatternId != null
                            ) {
                                Text("Check Answer", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            AestheticCard(
                                borderColor = if (state.isCorrect) semantics.ac else semantics.wa
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            state.timedOut -> "Time's up · ${if (state.isCorrect) "Correct" else "Incorrect"}"
                                            state.isCorrect -> "Correct Pattern!"
                                            else -> "Not quite"
                                        },
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (state.isCorrect) semantics.ac else semantics.wa
                                    )
                                    Text(
                                        text = "Expected pattern: ${state.revealedCorrectPatternLabel.orEmpty()}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenProblem(state.problemSlug, item.id) },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(AppIcons.Code, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Solve in IDE")
                                }
                                if (state.items.size > 1) {
                                    TactileButton(
                                        onClick = viewModel::nextDrill,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Next Drill", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SprintOptionChip(
    label: String,
    selected: Boolean,
    revealed: Boolean,
    isCorrectOption: Boolean,
    onClick: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    val borderColor = when {
        revealed && isCorrectOption -> semantics.ac.copy(alpha = 0.55f)
        revealed && selected && !isCorrectOption -> semantics.wa.copy(alpha = 0.55f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = when {
        revealed && isCorrectOption -> semantics.acContainer
        revealed && selected && !isCorrectOption -> semantics.waContainer
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val textColor = when {
        revealed && isCorrectOption -> semantics.ac
        revealed && selected && !isCorrectOption -> semantics.wa
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        enabled = !revealed,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParsonsScreen(
    drillId: String?,
    topic: String? = null,
    onBack: () -> Unit,
    onOpenProblem: (String, Int?) -> Unit,
    viewModel: ParsonsViewModel = hiltViewModel(
        key = "parsons_${drillId ?: "default"}_${topic ?: "all"}",
        creationCallback = { factory: ParsonsViewModel.Factory ->
            factory.create(initialDrillId = drillId, initialTopic = topic)
        }
    )
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantics = LocalSemanticColors.current
    val codeFontSizeSp = LocalCodeFontSize.current
    val haptics = LocalHapticFeedback.current
    var topicMenuExpanded by remember { mutableStateOf(false) }

    val selectedTopicLabel = state.availableTopics
        .firstOrNull { it.id == state.selectedTopic }?.label ?: state.selectedTopic

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Parsons Puzzle", style = MaterialTheme.typography.titleLarge)
                        state.currentDrill?.let {
                            Text(
                                text = "${it.title} · ${it.language.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::resetCurrentDrill) {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = "Shuffle and reset blocks"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        val listState = rememberLazyListState()
        val itemHeights = remember(state.currentDrill?.id) { mutableStateMapOf<String, Int>() }
        var draggedId by remember(state.currentDrill?.id) { mutableStateOf<String?>(null) }
        var dragOffsetY by remember(state.currentDrill?.id) { mutableFloatStateOf(0f) }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "topic_filter", contentType = "filter_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        MonochromePillChip(
                            selected = state.selectedTopic != null,
                            label = selectedTopicLabel ?: "All Topics",
                            leadingIcon = AppIcons.FilterList,
                            onClick = { topicMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = topicMenuExpanded,
                            onDismissRequest = { topicMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All topics") },
                                onClick = {
                                    viewModel.setTopic(null)
                                    topicMenuExpanded = false
                                }
                            )
                            state.availableTopics.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.label) },
                                    onClick = {
                                        viewModel.setTopic(t.id)
                                        topicMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (state.isOfflineFallback) {
                        MonochromePillChip(
                            selected = true,
                            label = "Local Practice",
                            leadingIcon = AppIcons.Refresh,
                            onClick = viewModel::loadDrills
                        )
                    }
                }
            }

            if (!state.apiStatusBanner.isNullOrBlank()) {
                item(key = "status_banner", contentType = "status_banner") {
                    AestheticCard(borderColor = semantics.mediumDot.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.apiStatusBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantics.mediumText,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = viewModel::loadDrills) {
                                Text("Retry API")
                            }
                        }
                    }
                }
            }

            when {
                state.isLoading -> {
                    item(key = "loading", contentType = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onSurface,
                                trackColor = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }

                state.errorMessage != null || state.currentDrill == null -> {
                    item(key = "error", contentType = "error") {
                        AestheticCard(borderColor = semantics.hardDot.copy(alpha = 0.45f)) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.CloudOff,
                                    contentDescription = null,
                                    tint = semantics.hardText,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Parsons Puzzles unavailable",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = state.errorMessage ?: "No Parsons puzzles returned.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TactileButton(onClick = viewModel::loadDrills) {
                                    Icon(AppIcons.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Retry", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                else -> {
                    val drill = state.currentDrill!!

                    if (state.drills.size > 1) {
                        item(key = "puzzle_picker", contentType = "puzzle_picker") {
                            val chipListState = rememberLazyListState()
                            LaunchedEffect(state.currentIndex) {
                                if (state.currentIndex in state.drills.indices) {
                                    chipListState.animateScrollToItem(state.currentIndex)
                                }
                            }
                            LazyRow(
                                state = chipListState,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(
                                    items = state.drills,
                                    key = { idx, item -> "${idx}_${item.id}" },
                                    contentType = { _, _ -> "parsons_chip" }
                                ) { idx, _ ->
                                    MonochromePillChip(
                                        selected = idx == state.currentIndex,
                                        label = "Puzzle #${idx + 1}",
                                        onClick = { viewModel.selectDrill(idx) }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "puzzle_meta", contentType = "puzzle_meta") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DifficultyBadge(difficulty = drill.difficulty)
                                Text(
                                    text = if (state.selectedBlockId != null) {
                                        "Tap target block to move · or drag handle"
                                    } else {
                                        "Tap to swap, drag handle, or use arrows"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.selectedBlockId != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            if (drill.promptSummaryMd.isNotBlank()) {
                                AsyncMarkdown(content = drill.promptSummaryMd)
                            }
                        }
                    }

                    itemsIndexed(
                        items = state.blocks,
                        key = { _, block -> "${drill.id}_${block.id}" },
                        contentType = { _, _ -> "parsons_block" }
                    ) { idx, block ->
                        val isDragged = draggedId == block.id
                        val isSelected = state.selectedBlockId == block.id
                        val isWrong = state.checkResult?.wrongBlockIds?.contains(block.id) == true
                        val isCheckedSuccess = state.checkResult?.isAllCorrect == true
                        val currentBlocks by rememberUpdatedState(state.blocks)
                        var currentItemIndex by remember { mutableIntStateOf(idx) }
                        currentItemIndex = idx

                        val borderColor = when {
                            isDragged -> MaterialTheme.colorScheme.primary
                            isSelected -> MaterialTheme.colorScheme.primary
                            isCheckedSuccess -> semantics.ac.copy(alpha = 0.7f)
                            isWrong -> semantics.wa.copy(alpha = 0.7f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }

                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onTapBlock(block.id)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                isDragged -> MaterialTheme.colorScheme.surfaceContainerHigh
                                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(if (isDragged || isSelected) 2.dp else 1.dp, borderColor),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .zIndex(if (isDragged) 10f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragged) dragOffsetY else 0f
                                }
                                .onSizeChanged { size ->
                                    itemHeights[block.id] = size.height
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .pointerInput(drill.id, block.id) {
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            draggedId = block.id
                                                            dragOffsetY = 0f
                                                        },
                                                        onDragEnd = {
                                                            draggedId = null
                                                            dragOffsetY = 0f
                                                        },
                                                        onDragCancel = {
                                                            draggedId = null
                                                            dragOffsetY = 0f
                                                        },
                                                        onVerticalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragOffsetY += dragAmount
                                                            val list = currentBlocks
                                                            val curIdx = list.indexOfFirst { it.id == block.id }
                                                            if (curIdx != -1) {
                                                                val ownH = (itemHeights[block.id] ?: 140).toFloat()
                                                                val threshold = ownH * 0.55f
                                                                if (dragOffsetY > threshold && curIdx < list.lastIndex) {
                                                                    val nextH = (itemHeights[list[curIdx + 1].id] ?: 140).toFloat()
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    viewModel.moveBlock(curIdx, curIdx + 1)
                                                                    dragOffsetY -= nextH
                                                                } else if (dragOffsetY < -threshold && curIdx > 0) {
                                                                    val prevH = (itemHeights[list[curIdx - 1].id] ?: 140).toFloat()
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    viewModel.moveBlock(curIdx, curIdx - 1)
                                                                    dragOffsetY += prevH
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.DragIndicator,
                                                contentDescription = "Drag to reorder block",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Text(
                                            text = if (isSelected) {
                                                "SELECTED · INDENT ${block.userIndentLevel}"
                                            } else {
                                                "INDENT ${block.userIndentLevel} (${block.userIndentLevel * 4}sp)"
                                            },
                                            style = MonoTabularStyle.copy(
                                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.adjustIndent(block.id, -1)
                                            },
                                            enabled = block.userIndentLevel > 0
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.FormatIndentDecrease,
                                                contentDescription = "Decrease indent"
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.adjustIndent(block.id, +1)
                                            },
                                            enabled = block.userIndentLevel < 6
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.FormatIndentIncrease,
                                                contentDescription = "Increase indent"
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.moveBlock(currentItemIndex, currentItemIndex - 1)
                                            },
                                            enabled = currentItemIndex > 0
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.ArrowUpward,
                                                contentDescription = "Move block up"
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.moveBlock(currentItemIndex, currentItemIndex + 1)
                                            },
                                            enabled = currentItemIndex < state.blocks.lastIndex
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.ArrowDownward,
                                                contentDescription = "Move block down"
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = semantics.codeSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (block.userIndentLevel > 0) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .padding(end = 12.dp)
                                            ) {
                                                repeat(block.userIndentLevel) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(2.dp)
                                                            .fillMaxHeight()
                                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = block.code,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = TextUnit(
                                                codeFontSizeSp.toFloat(),
                                                TextUnitType.Sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    state.checkResult?.let { res ->
                        item(key = "check_result", contentType = "check_result") {
                            AestheticCard(
                                borderColor = if (res.isAllCorrect) semantics.ac else if (res.orderChecked) semantics.wa else MaterialTheme.colorScheme.primary
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = when {
                                            res.isAllCorrect -> "Solved · ${res.totalBlocks}/${res.totalBlocks} blocks"
                                            !res.orderChecked -> "Indentation Checked (Order hidden until Reveal)"
                                            else -> "Not quite yet"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (res.isAllCorrect) semantics.ac else if (res.orderChecked) semantics.wa else MaterialTheme.colorScheme.onSurface
                                    )
                                    val orderStatusText = when (res.orderCorrect) {
                                        true -> "Order: Correct"
                                        false -> "Order: Needs reordering"
                                        null -> "Order: Tap Verify & Reveal to check order"
                                    }
                                    Text(
                                        text = "$orderStatusText · Indentation: ${res.indentCorrectCount}/${res.totalBlocks}",
                                        style = MonoTabularStyle.copy(
                                            fontSize = MaterialTheme.typography.bodySmall.fontSize
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    state.revealError?.let { err ->
                        item(key = "reveal_error", contentType = "reveal_error") {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantics.hardText
                            )
                        }
                    }

                    item(key = "action_buttons", contentType = "actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::checkIndentation,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(AppIcons.CheckCircle, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Check Indent", maxLines = 1)
                                }
                                TactileButton(
                                    onClick = viewModel::revealAndVerifySolution,
                                    enabled = !state.isRevealing,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.Visibility, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            state.isRevealing -> "Checking…"
                                            state.showSolution -> "Hide Answer"
                                            else -> "Verify & Reveal"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (drill.problemId > 0) {
                                OutlinedButton(
                                    onClick = { onOpenProblem("", drill.problemId) },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(AppIcons.Code, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Write From Scratch in Workspace")
                                }
                            }
                        }
                    }

                    if (state.showSolution && state.revealedCorrectOrder != null) {
                        item(key = "revealed_solution", contentType = "solution") {
                            val blocksById = drill.blocks.associateBy { it.id }
                            val order = state.revealedCorrectOrder.orEmpty()
                            val orderedText = order.mapNotNull { id ->
                                blocksById[id]?.let { b -> formatParsonsBlock(b.code, b.indentLevel) }
                            }.joinToString("\n")
                            AestheticCard(containerColor = semantics.codeSurface) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (state.isOfflineFallback) {
                                            "Verified Solution (Local Practice)"
                                        } else {
                                            "Verified Solution (reveal=true)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = orderedText,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
