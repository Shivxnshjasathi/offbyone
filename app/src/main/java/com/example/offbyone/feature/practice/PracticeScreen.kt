package com.example.offbyone.feature.practice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.offbyone.core.ui.components.AestheticCard
import com.example.offbyone.core.ui.components.BentoActionTile
import com.example.offbyone.core.ui.components.DifficultyBadge
import com.example.offbyone.core.ui.components.HeuristicDisclaimerRow
import com.example.offbyone.core.ui.components.MonochromePillChip
import com.example.offbyone.core.ui.components.TactileButton
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import com.example.offbyone.domain.model.ProblemStatus
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.UserProgress
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeScreen(
    contentPadding: PaddingValues,
    onOpenProblem: (String, Int?) -> Unit,
    onOpenPatternSprint: () -> Unit,
    onOpenParsons: () -> Unit,
    viewModel: PracticeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantics = LocalSemanticColors.current
    val isRefreshing = state.syncState is SyncState.Syncing || (state.isLoading && state.hasLoadedOnce)
    var topicMenuExpanded by remember { mutableStateOf(false) }
    var patternMenuExpanded by remember { mutableStateOf(false) }

    val selectedTopicLabel = state.availableTopics
        .firstOrNull { it.slug == state.filter.topic }?.name ?: state.filter.topic
    val selectedPatternLabel = state.availablePatterns
        .firstOrNull { it.id == state.filter.pattern }?.label ?: state.filter.pattern

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Practice",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "LEDGER",
                                    style = MonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val totalCount = state.apiManifest?.totalProblems ?: state.manifest?.totalProblems
                        if (totalCount != null && totalCount > 0) {
                            Text(
                                text = "$totalCount catalog problems · local Python judge",
                                style = MonoTabularStyle.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::retry,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            val activeProblems = state.randomBatch?.problems ?: state.problems

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick-launch Bento Drill Cards
                item(key = "drills_row", contentType = "drills_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoActionTile(
                            title = "Pattern Sprint",
                            subtitle = "Timed · Pattern ID",
                            icon = AppIcons.Bolt,
                            accentColor = semantics.streakText,
                            accentContainer = semantics.streakContainer,
                            indexLabel = "[S]",
                            onClick = onOpenPatternSprint,
                            modifier = Modifier.weight(1f)
                        )
                        BentoActionTile(
                            title = "Parsons Puzzle",
                            subtitle = "Order & indent",
                            icon = AppIcons.Extension,
                            accentColor = semantics.easyText,
                            accentContainer = semantics.easyContainer,
                            indexLabel = "[P]",
                            onClick = onOpenParsons,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Search Bar
                item(key = "search_bar", contentType = "search_bar") {
                    OutlinedTextField(
                        value = state.filter.query,
                        onValueChange = {
                            viewModel.clearRandomBatch()
                            viewModel.onQueryChanged(it)
                        },
                        placeholder = {
                            Text(
                                text = "> search title, slug, or tag…",
                                style = MonoTabularStyle.copy(fontSize = 13.sp)
                            )
                        },
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.filter.query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onQueryChanged("") }) {
                                    Icon(AppIcons.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = semantics.hairlineStrong
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Filter Chips
                item(key = "filter_chips", contentType = "filter_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MonochromePillChip(
                            selected = state.randomBatch != null,
                            label = if (state.isRandomLoading) "Shuffling…" else "Random 10",
                            leadingIcon = AppIcons.Casino,
                            onClick = {
                                if (state.randomBatch != null) {
                                    viewModel.clearRandomBatch()
                                } else {
                                    viewModel.drawRandomBatch(10)
                                }
                            }
                        )

                        Box {
                            MonochromePillChip(
                                selected = state.filter.topic != null,
                                label = selectedTopicLabel ?: "Topic",
                                leadingIcon = AppIcons.Category,
                                onClick = { topicMenuExpanded = true }
                            )
                            DropdownMenu(
                                expanded = topicMenuExpanded,
                                onDismissRequest = { topicMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All topics") },
                                    onClick = {
                                        viewModel.clearRandomBatch()
                                        viewModel.setTopic(null)
                                        topicMenuExpanded = false
                                    }
                                )
                                state.availableTopics.take(40).forEach { topic ->
                                    DropdownMenuItem(
                                        text = { Text("${topic.name} (${topic.problemCount})") },
                                        onClick = {
                                            viewModel.clearRandomBatch()
                                            viewModel.setTopic(topic.slug)
                                            topicMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Box {
                            MonochromePillChip(
                                selected = state.filter.pattern != null,
                                label = selectedPatternLabel ?: "Pattern",
                                leadingIcon = AppIcons.FilterList,
                                onClick = { patternMenuExpanded = true }
                            )
                            DropdownMenu(
                                expanded = patternMenuExpanded,
                                onDismissRequest = { patternMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All patterns") },
                                    onClick = {
                                        viewModel.setPattern(null)
                                        patternMenuExpanded = false
                                        if (state.randomBatch != null) {
                                            viewModel.drawRandomBatch(10)
                                        }
                                    }
                                )
                                state.availablePatterns.forEach { pat ->
                                    DropdownMenuItem(
                                        text = { Text("${pat.label} (${pat.problemCount})") },
                                        onClick = {
                                            viewModel.setPattern(pat.id)
                                            patternMenuExpanded = false
                                            if (state.randomBatch != null) {
                                                viewModel.drawRandomBatch(10)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        listOf("Easy", "Medium", "Hard").forEach { diff ->
                            MonochromePillChip(
                                selected = state.filter.difficulty == diff,
                                label = diff,
                                onClick = {
                                    viewModel.setDifficulty(diff)
                                    if (state.randomBatch != null) {
                                        viewModel.drawRandomBatch(10)
                                    }
                                }
                            )
                        }

                        MonochromePillChip(
                            selected = state.filter.excludeSolved,
                            label = "Unsolved Only",
                            onClick = {
                                viewModel.clearRandomBatch()
                                viewModel.toggleExcludeSolved()
                            }
                        )

                        MonochromePillChip(
                            selected = state.filter.judgeOnly && state.randomBatch == null,
                            label = "Python Judge",
                            leadingIcon = AppIcons.Code,
                            onClick = {
                                viewModel.clearRandomBatch()
                                viewModel.toggleJudgeOnly()
                            }
                        )

                        MonochromePillChip(
                            selected = state.filter.bookmarkedOnly,
                            label = "Bookmarked",
                            onClick = {
                                viewModel.clearRandomBatch()
                                viewModel.toggleBookmarkedOnly()
                            }
                        )

                        if (state.filter.hasExtraFilters || state.randomBatch != null) {
                            TextButton(
                                onClick = {
                                    viewModel.clearRandomBatch()
                                    viewModel.clearFilters()
                                }
                            ) {
                                Text("Reset", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                if (state.isRandomLoading) {
                    item(key = "random_loading", contentType = "loading_bar") {
                        LinearProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                state.randomError?.let { err ->
                    item(key = "random_error", contentType = "error_banner") {
                        AestheticCard(borderColor = semantics.hardDot.copy(alpha = 0.45f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantics.hardText,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.drawRandomBatch(10) }) {
                                    Text("Retry", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                // Random Batch Summary Banner
                state.randomBatch?.let { batch ->
                    item(key = "random_banner", contentType = "status_banner") {
                        AestheticCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (batch.isOfflineFallback) {
                                            "Offline Random Set · ${batch.problems.size} picked"
                                        } else {
                                            "Random Set · ${batch.problems.size} of ${batch.totalAvailable}"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (state.filter.difficulty == null) {
                                            "Track: ${state.selectedAudience}"
                                        } else {
                                            "Difficulty: ${state.filter.difficulty}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { viewModel.drawRandomBatch(10) }) {
                                        Text("Shuffle", color = MaterialTheme.colorScheme.primary)
                                    }
                                    TextButton(onClick = viewModel::clearRandomBatch) {
                                        Text("Exit", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                // Count + Heuristic Note bar
                if (state.randomBatch == null && state.hasLoadedOnce && state.errorMessage == null) {
                    item(key = "count_bar", contentType = "count_bar") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Loaded ${state.problems.size} of ${state.totalAvailable}",
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.bodySmall.fontSize
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (state.nextCursor != null) {
                                    Text(
                                        text = "More pages available",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            HeuristicDisclaimerRow(
                                text = "Scores, est. time, and interview frequency are build-time heuristics."
                            )
                        }
                    }
                }

                // Explicit error banner when reloading with existing items
                if (state.errorMessage != null && activeProblems.isNotEmpty() && state.randomBatch == null) {
                    item(key = "inline_error", contentType = "error_banner") {
                        AestheticCard(borderColor = semantics.hardDot.copy(alpha = 0.45f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.errorMessage ?: "Unable to load problems right now.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantics.hardText,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = viewModel::retry) {
                                    Text("Retry", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                when {
                    state.isLoading && activeProblems.isEmpty() -> {
                        item(key = "loading", contentType = "loading_state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.outlineVariant
                                    )
                                    Text(
                                        text = "Fetching problems…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    state.errorMessage != null && activeProblems.isEmpty() -> {
                        item(key = "api_error", contentType = "error_state") {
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
                                        text = "Unable to load catalog",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = state.errorMessage ?: "Check your connection and try again.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TactileButton(onClick = viewModel::retry) {
                                        Icon(AppIcons.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Retry", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }

                    activeProblems.isEmpty() -> {
                        item(key = "empty_filter", contentType = "empty_state") {
                            AestheticCard {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "No matching problems",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "No problems match your search and active filters.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.clearRandomBatch()
                                            viewModel.clearFilters()
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Reset Filters")
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        items(
                            items = activeProblems,
                            key = { "${it.id}_${it.slug}" },
                            contentType = { "problem_row" }
                        ) { problem ->
                            ProblemListCard(
                                problem = problem,
                                progress = state.progressBySlug[problem.slug],
                                onOpen = { onOpenProblem(problem.slug, problem.effectiveApiId) },
                                onToggleBookmark = {
                                    viewModel.toggleBookmark(problem.slug, problem.effectiveApiId)
                                }
                            )
                        }

                        if (state.randomBatch == null) {
                            if (state.loadMoreError != null) {
                                item(key = "load_more_error", contentType = "error_banner") {
                                    AestheticCard(
                                        borderColor = semantics.hardDot.copy(alpha = 0.45f),
                                        containerColor = semantics.hardContainer
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = state.loadMoreError ?: "Failed to load next page",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantics.hardText,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = viewModel::loadNextPage) {
                                                Text("Retry", color = semantics.hardText)
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.nextCursor != null) {
                                item(key = "pagination_footer", contentType = "pagination_footer") {
                                    TactileButton(
                                        onClick = viewModel::loadNextPage,
                                        enabled = !state.isLoadingMore
                                    ) {
                                        if (state.isLoadingMore) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Loading next page…",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        } else {
                                            Icon(
                                                imageVector = AppIcons.ExpandMore,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Load More (${state.totalAvailable - state.problems.size} remaining)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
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
    }
}

@Composable
private fun ProblemListCard(
    problem: ProblemSummary,
    progress: UserProgress?,
    onOpen: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val status = progress?.status ?: ProblemStatus.UNSEEN
    val isBookmarked = progress?.isBookmarked == true
    val displayNumber = problem.effectiveApiId ?: problem.id
    val needsReviewWarning = problem.verificationStatus.equals("unverified", ignoreCase = true) ||
        problem.dataQualityStatus.equals("needs-review", ignoreCase = true) ||
        problem.dataQualityStatus.equals("unverified", ignoreCase = true) ||
        problem.qualityFlags.isNotEmpty()

    val subtitle = remember(problem) {
        buildList {
            if (problem.pattern.isNotBlank()) add(problem.pattern)
            add(if (problem.hasPythonJudge) "Py Judge" else "Practice")
            problem.estimatedMinutes?.let { add("~${it}m est.") }
            problem.acceptanceRate?.let { add(String.format(Locale.US, "%.0f%%", it)) }
            if (needsReviewWarning) add("Needs review")
        }.joinToString(" · ")
    }

    val diffStripeColor = when (problem.difficulty.lowercase()) {
        "easy" -> semantics.easyDot
        "medium" -> semantics.mediumDot
        "hard" -> semantics.hardDot
        else -> MaterialTheme.colorScheme.primary
    }

    AestheticCard(
        onClick = onOpen,
        borderColor = if (status == ProblemStatus.SOLVED) {
            semantics.easyDot.copy(alpha = 0.55f)
        } else {
            semantics.hairlineStrong
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Left difficulty signal bar
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(diffStripeColor)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 66.dp)
                    .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (status) {
                    ProblemStatus.SOLVED -> Icon(
                        AppIcons.CheckCircle,
                        contentDescription = "Solved",
                        tint = semantics.easyText,
                        modifier = Modifier.size(18.dp)
                    )

                    ProblemStatus.ATTEMPTED -> Icon(
                        AppIcons.RadioButtonChecked,
                        contentDescription = "Attempted",
                        tint = semantics.mediumText,
                        modifier = Modifier.size(18.dp)
                    )

                    ProblemStatus.UNSEEN -> Unit
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "#$displayNumber",
                                style = MonoTabularStyle.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = problem.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DifficultyBadge(difficulty = problem.difficulty)
                        Text(
                            text = subtitle,
                            style = MonoTabularStyle.copy(fontSize = 10.5.sp),
                            color = if (needsReviewWarning) semantics.mediumText else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleBookmark()
                    }
                ) {
                    Icon(
                        imageVector = if (isBookmarked) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                        contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark problem",
                        tint = if (isBookmarked) semantics.streakAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
