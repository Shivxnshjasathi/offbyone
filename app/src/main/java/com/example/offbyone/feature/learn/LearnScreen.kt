package com.example.offbyone.feature.learn

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.offbyone.core.ui.components.AestheticCard
import com.example.offbyone.core.ui.components.AppIcons
import com.example.offbyone.core.ui.components.AsyncMarkdown
import com.example.offbyone.core.ui.components.DashedHairlineDivider
import com.example.offbyone.core.ui.components.DifficultyBadge
import com.example.offbyone.core.ui.components.GamifiedHeroBannerCard
import com.example.offbyone.core.ui.components.HeuristicDisclaimerRow
import com.example.offbyone.core.ui.components.MonochromePillChip
import com.example.offbyone.core.ui.components.SectionHeaderRow
import com.example.offbyone.core.ui.components.StatusDotPill
import com.example.offbyone.core.ui.components.TactileButton
import com.example.offbyone.core.ui.theme.EditorialOverlineStyle
import com.example.offbyone.core.ui.theme.EditorialStatStyle
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.example.offbyone.domain.model.HardSetProblem
import com.example.offbyone.domain.model.ProblemStatus
import com.example.offbyone.domain.model.ProblemSummary
import com.example.offbyone.domain.model.Roadmap
import com.example.offbyone.domain.model.SyncState
import com.example.offbyone.domain.model.TopicRoadmap

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(
    contentPadding: PaddingValues,
    onOpenProblem: (String, Int?) -> Unit,
    viewModel: LearnViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantics = LocalSemanticColors.current
    val isRefreshing = (state.mode == LearnMode.TOPIC_TRACKS && state.isTopicLoading && state.topicRoadmap != null) ||
        state.syncState is SyncState.Syncing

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
                                text = "Learn",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = if (state.mode == LearnMode.STUDY_PLAN) "ROADMAP" else "TRACKS",
                                    style = MonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (state.mode == LearnMode.STUDY_PLAN) {
                                if (state.selectedAudience == "professional") {
                                    "Pro Interview Sprint · Curated offline plan"
                                } else {
                                    "Student DSA Foundations · Curated offline plan"
                                }
                            } else {
                                "${state.availableTopics.size} pattern mastery tracks"
                            },
                            style = MonoTabularStyle.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "learn_mode_switcher", contentType = "segmented_control") {
                    SegmentedLearnModeControl(
                        mode = state.mode,
                        onSelectMode = viewModel::setMode
                    )
                }

                if (state.mode == LearnMode.STUDY_PLAN) {
                    item(key = "audience_switcher", contentType = "audience_switcher") {
                        SegmentedAudiencePlanSwitch(
                            selectedAudience = state.selectedAudience,
                            onSelectAudience = viewModel::setAudience
                        )
                    }

                    val activeRoadmap = state.activeRoadmap
                    if (activeRoadmap == null) {
                        item(key = "study_plan_empty", contentType = "empty_plan") {
                            AestheticCard {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = if (state.syncState is SyncState.Syncing) {
                                            "Downloading Study Plans…"
                                        } else {
                                            "Sync Offline Catalog for Study Plans"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Student & Pro study plans include 16 curated modules with concept cards and offline problem batches.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TactileButton(onClick = viewModel::refresh) {
                                        Icon(AppIcons.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Sync Study Plans", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "study_plan_hero", contentType = "study_plan_hero") {
                            StudyPlanHeroCard(
                                roadmap = activeRoadmap,
                                solvedCount = state.studyPlanSolvedCount,
                                totalCount = state.studyPlanTotalCount
                            )
                        }

                        itemsIndexed(
                            items = state.studyPlanModules,
                            key = { _, ui -> "${activeRoadmap.id}_${ui.module.moduleId}" },
                            contentType = { _, _ -> "study_plan_module" }
                        ) { idx, moduleUi ->
                            val isExpanded = state.expandedModuleId == moduleUi.module.moduleId
                            val showConcept = state.expandedConceptModuleId == moduleUi.module.moduleId
                            StudyPlanModuleCard(
                                index = idx + 1,
                                roadmapId = activeRoadmap.id,
                                moduleUi = moduleUi,
                                isExpanded = isExpanded,
                                showConcept = showConcept,
                                problemsBySlug = state.problemsBySlug,
                                progressBySlug = state.progressBySlug,
                                cachedSlugs = state.cachedSlugs,
                                onToggleExpand = {
                                    viewModel.toggleModule(activeRoadmap.id, moduleUi.module)
                                },
                                onToggleConcept = {
                                    viewModel.toggleConceptCard(moduleUi.module.moduleId)
                                },
                                onOpenProblem = { slug, apiId ->
                                    onOpenProblem(slug, apiId)
                                },
                                onLoadMore = {
                                    viewModel.loadMoreModuleProblems(activeRoadmap.id, moduleUi.module.moduleId)
                                },
                                onDownloadOffline = {
                                    viewModel.downloadModuleOffline(activeRoadmap.id, moduleUi.module.moduleId)
                                }
                            )
                        }
                    }
                } else {
                    // Topic Tracks Mode (Dynamic 4-Stage Mastery per Pattern + Offline Fallback)
                    if (state.availableTopics.isNotEmpty()) {
                        item(key = "pattern_strip", contentType = "pattern_strip") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(end = 4.dp)
                            ) {
                                items(
                                    items = state.availableTopics,
                                    key = { it.id },
                                    contentType = { "topic_chip" }
                                ) { topic ->
                                    MonochromePillChip(
                                        selected = topic.id == state.selectedTopicId,
                                        label = topic.label,
                                        onClick = { viewModel.selectTopic(topic.id) }
                                    )
                                }
                            }
                        }
                    } else if (state.manifestError != null) {
                        item(key = "manifest_err", contentType = "inline_error") {
                            AestheticCard(borderColor = semantics.mediumDot.copy(alpha = 0.45f)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Topics offline · ${state.manifestError}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantics.mediumText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = viewModel::refresh) {
                                        Text("Retry", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    when {
                        state.isTopicLoading && state.topicRoadmap == null -> {
                            item(key = "topic_loading", contentType = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }

                        state.isOfflineTopicFallback && state.topicRoadmap == null -> {
                            item(key = "offline_topic_banner", contentType = "offline_banner") {
                                AestheticCard(borderColor = semantics.mediumDot.copy(alpha = 0.45f)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Showing cached offline problems · ${state.topicError ?: "No internet connection"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantics.mediumText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = viewModel::refresh) {
                                            Text("Retry", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = state.offlineFallbackProblems,
                                key = { _, p -> "offline_topic_${p.slug}" },
                                contentType = { _, _ -> "problem_row" }
                            ) { idx, problem ->
                                val isSolved = state.progressBySlug[problem.slug]?.status == ProblemStatus.SOLVED ||
                                    (problem.effectiveApiId != null && problem.effectiveApiId in state.solvedApiIds)
                                RoadmapProblemIdRow(
                                    orderIndex = idx + 1,
                                    apiId = problem.effectiveApiId ?: problem.id,
                                    summary = problem,
                                    isSolved = isSolved,
                                    cachedSlugs = state.cachedSlugs,
                                    onClick = { onOpenProblem(problem.slug, problem.effectiveApiId) }
                                )
                            }
                        }

                        state.topicError != null && state.topicRoadmap == null -> {
                            item(key = "topic_error", contentType = "error_card") {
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
                                            text = "Unable to load topic track",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = state.topicError ?: "Check your connection or use Study Plan offline.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(
                                                onClick = { viewModel.setMode(LearnMode.STUDY_PLAN) },
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Text("Open Study Plan")
                                            }
                                            TactileButton(onClick = viewModel::refresh) {
                                                Icon(AppIcons.Refresh, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text("Retry", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        state.topicRoadmap != null -> {
                            val roadmap = state.topicRoadmap!!

                            item(key = "topic_hero", contentType = "topic_hero") {
                                TopicRoadmapHeroCard(roadmap = roadmap)
                            }

                            item(key = "stage_core_header", contentType = "stage_header") {
                                SectionHeaderRow(
                                    title = "1. ${roadmap.learnCore.title}",
                                    trailing = "${roadmap.learnCore.completed}/${roadmap.learnCore.total} solved"
                                )
                            }

                            if (roadmap.learnCore.guidanceMd.isNotBlank() || roadmap.learnCore.keyTemplatesMd.isNotBlank()) {
                                item(key = "core_guidance", contentType = "guidance") {
                                    AestheticCard {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable(onClick = viewModel::toggleGuidance),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = AppIcons.MenuBook,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "Core Concept & Templates",
                                                        style = MaterialTheme.typography.titleSmall
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (state.showGuidance) {
                                                        AppIcons.ExpandLess
                                                    } else {
                                                        AppIcons.ExpandMore
                                                    },
                                                    contentDescription = if (state.showGuidance) "Collapse guidance" else "Expand guidance",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            AnimatedVisibility(visible = state.showGuidance) {
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                    if (roadmap.learnCore.guidanceMd.isNotBlank()) {
                                                        AsyncMarkdown(content = roadmap.learnCore.guidanceMd)
                                                    }
                                                    if (roadmap.learnCore.keyTemplatesMd.isNotBlank()) {
                                                        AsyncMarkdown(content = roadmap.learnCore.keyTemplatesMd)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = roadmap.learnCore.problemIds,
                                key = { idx, id -> "core_${roadmap.topicId}_${idx}_$id" },
                                contentType = { _, _ -> "problem_row" }
                            ) { idx, apiId ->
                                RoadmapProblemIdRow(
                                    orderIndex = idx + 1,
                                    apiId = apiId,
                                    summary = state.problemsByApiId[apiId],
                                    isSolved = apiId in state.solvedApiIds,
                                    cachedSlugs = state.cachedSlugs,
                                    onClick = {
                                        val summary = state.problemsByApiId[apiId]
                                        onOpenProblem(summary?.slug.orEmpty(), apiId)
                                    }
                                )
                            }

                            item(key = "stage_medium_header", contentType = "stage_header") {
                                SectionHeaderRow(
                                    title = "2. ${roadmap.practiceMedium.title}",
                                    trailing = "${roadmap.practiceMedium.completed}/${roadmap.practiceMedium.total} solved"
                                )
                            }

                            if (state.practiceMediumIds.isEmpty()) {
                                item(key = "medium_empty", contentType = "empty_stage") {
                                    AestheticCard {
                                        Text(
                                            text = "No medium practice problems listed for this topic.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = state.practiceMediumIds,
                                    key = { idx, id -> "med_${roadmap.topicId}_${idx}_$id" },
                                    contentType = { _, _ -> "problem_row" }
                                ) { idx, apiId ->
                                    RoadmapProblemIdRow(
                                        orderIndex = idx + 1,
                                        apiId = apiId,
                                        summary = state.problemsByApiId[apiId],
                                        isSolved = apiId in state.solvedApiIds,
                                        cachedSlugs = state.cachedSlugs,
                                        onClick = {
                                            val summary = state.problemsByApiId[apiId]
                                            onOpenProblem(summary?.slug.orEmpty(), apiId)
                                        }
                                    )
                                }
                            }

                            if (state.mediumLoadError != null) {
                                item(key = "med_load_error", contentType = "inline_error") {
                                    AestheticCard(borderColor = semantics.hardDot.copy(alpha = 0.45f)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = state.mediumLoadError ?: "Failed to load more",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantics.hardText,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = viewModel::loadMorePracticeMedium) {
                                                Text("Retry", color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.practiceMediumNextOffset != null) {
                                item(key = "med_load_more", contentType = "load_more") {
                                    OutlinedButton(
                                        onClick = viewModel::loadMorePracticeMedium,
                                        enabled = !state.isLoadingMoreMedium,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        if (state.isLoadingMoreMedium) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Loading more Medium…")
                                        } else {
                                            Text("Load More Medium (${state.practiceMediumIds.size}/${roadmap.practiceMedium.total})")
                                        }
                                    }
                                }
                            }

                            item(key = "stage_hard_header", contentType = "stage_header") {
                                SectionHeaderRow(
                                    title = "3. ${roadmap.hardGauntlet.title}",
                                    trailing = if (roadmap.hardGauntlet.unlocked) {
                                        "${roadmap.hardGauntlet.completed}/${roadmap.hardGauntlet.total} solved"
                                    } else {
                                        "Locked"
                                    }
                                )
                            }

                            if (!roadmap.hardGauntlet.unlocked) {
                                item(key = "hard_locked_card", contentType = "locked_card") {
                                    LockedStageCard(
                                        title = "Complete ${roadmap.learnCore.title} to unlock Hard Gauntlet",
                                        subtitle = "${roadmap.learnCore.completed}/${roadmap.learnCore.total} Core solved · ${roadmap.hardGauntlet.remainingCount} Hard waiting",
                                        errorMessage = state.hardSetError,
                                        isChecking = state.isHardSetLoading,
                                        onCheckGate = { viewModel.checkOrLoadHardSet("hard") }
                                    )
                                }
                            } else {
                                if (state.isHardSetLoading && state.hardSetProblems.isEmpty()) {
                                    item(key = "hard_loading", contentType = "loading") {
                                        LinearProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                items(
                                    items = state.hardSetProblems,
                                    key = { "hard_${roadmap.topicId}_${it.id}" },
                                    contentType = { "hard_problem" }
                                ) { problem ->
                                    HardSetProblemCard(
                                        problem = problem,
                                        isSolved = problem.id in state.solvedApiIds,
                                        onClick = { onOpenProblem(problem.slug, problem.id) }
                                    )
                                }
                                if (state.hardSetPage?.nextOffset != null) {
                                    item(key = "hard_load_more", contentType = "load_more") {
                                        OutlinedButton(
                                            onClick = { viewModel.loadMoreHardSet("hard") },
                                            enabled = !state.isLoadingMoreHard,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                if (state.isLoadingMoreHard) "Loading Hard Gauntlet…"
                                                else "Load More Hard (${state.hardSetProblems.size}/${state.hardSetPage?.totalAvailable ?: roadmap.hardGauntlet.total})"
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "stage_boss_header", contentType = "stage_header") {
                                SectionHeaderRow(
                                    title = "4. ${roadmap.bossMix.title}",
                                    trailing = if (roadmap.bossMix.unlocked) {
                                        "${roadmap.bossMix.completed}/${roadmap.bossMix.total} solved"
                                    } else {
                                        "Locked"
                                    }
                                )
                            }

                            if (!roadmap.bossMix.unlocked) {
                                item(key = "boss_locked_card", contentType = "locked_card") {
                                    val pairText = if (roadmap.bossMix.patterns.isNotEmpty()) {
                                        "Linked patterns: ${roadmap.bossMix.patterns.joinToString(" + ")}"
                                    } else {
                                        "Multi-pattern Hard synthesis"
                                    }
                                    LockedStageCard(
                                        title = "Solve Core + Hard Gauntlet to unlock Boss Mix",
                                        subtitle = "$pairText · ${roadmap.bossMix.remainingCount} Boss problems",
                                        errorMessage = state.bossSetError,
                                        isChecking = state.isBossSetLoading,
                                        onCheckGate = { viewModel.checkOrLoadHardSet("boss") }
                                    )
                                }
                            } else {
                                if (state.bossSetProblems.isNotEmpty()) {
                                    item(key = "boss_heuristic_note", contentType = "disclaimer") {
                                        HeuristicDisclaimerRow(
                                            text = "Twist tags, targets, and frequency are build-time heuristics."
                                        )
                                    }
                                }
                                if (state.isBossSetLoading && state.bossSetProblems.isEmpty()) {
                                    item(key = "boss_loading", contentType = "loading") {
                                        LinearProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                items(
                                    items = state.bossSetProblems,
                                    key = { "boss_${roadmap.topicId}_${it.id}" },
                                    contentType = { "hard_problem" }
                                ) { problem ->
                                    HardSetProblemCard(
                                        problem = problem,
                                        isSolved = problem.id in state.solvedApiIds,
                                        onClick = { onOpenProblem(problem.slug, problem.id) }
                                    )
                                }
                                if (state.bossSetPage?.nextOffset != null) {
                                    item(key = "boss_load_more", contentType = "load_more") {
                                        OutlinedButton(
                                            onClick = { viewModel.loadMoreHardSet("boss") },
                                            enabled = !state.isLoadingMoreBoss,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                if (state.isLoadingMoreBoss) "Loading Boss Mix…"
                                                else "Load More Boss (${state.bossSetProblems.size}/${state.bossSetPage?.totalAvailable ?: roadmap.bossMix.total})"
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
private fun SegmentedLearnModeControl(
    mode: LearnMode,
    onSelectMode: (LearnMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                LearnMode.STUDY_PLAN to "Study Plan",
                LearnMode.TOPIC_TRACKS to "Topic Tracks"
            ).forEach { (itemMode, label) ->
                val selected = mode == itemMode
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectMode(itemMode) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedAudiencePlanSwitch(
    selectedAudience: String,
    onSelectAudience: (String) -> Unit
) {
    val isPro = selectedAudience.equals("professional", ignoreCase = true) ||
        selectedAudience.equals("pro", ignoreCase = true)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            Triple("student", "Student Plan", "DSA Foundations"),
            Triple("professional", "Pro Sprint", "Interview Intensive")
        ).forEach { (audienceKey, title, subtitle) ->
            val selected = if (audienceKey == "professional") isPro else !isPro
            Surface(
                onClick = { onSelectAudience(audienceKey) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    1.dp,
                    if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StudyPlanHeroCard(
    roadmap: Roadmap,
    solvedCount: Int,
    totalCount: Int
) {
    val semantics = LocalSemanticColors.current
    val progress = if (totalCount > 0) (solvedCount.toFloat() / totalCount).coerceIn(0f, 1f) else 0f
    GamifiedHeroBannerCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (roadmap.audience.equals("professional", ignoreCase = true)) {
                        "PRO SPRINT · CURRICULUM"
                    } else {
                        "STUDENT TRACK · CURRICULUM"
                    },
                    style = EditorialOverlineStyle,
                    color = semantics.heroOnSurfaceMuted
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = semantics.heroOnSurface.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, semantics.heroOnSurface.copy(alpha = 0.18f))
                ) {
                    Text(
                        text = "${roadmap.modules.size} MODULES",
                        style = MonoTabularStyle.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = semantics.heroOnSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = roadmap.title,
                style = MaterialTheme.typography.headlineMedium,
                color = semantics.heroOnSurface
            )
            if (roadmap.description.isNotBlank()) {
                Text(
                    text = roadmap.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantics.heroOnSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DashedHairlineDivider(color = semantics.heroOnSurface.copy(alpha = 0.16f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Completion",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantics.heroOnSurfaceMuted
                )
                Text(
                    text = "$solvedCount / $totalCount solved",
                    style = MonoTabularStyle.copy(
                        fontSize = MaterialTheme.typography.labelMedium.fontSize,
                        fontWeight = FontWeight.Bold
                    ),
                    color = semantics.heroOnSurface
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                color = semantics.heroGlow,
                trackColor = semantics.heroOnSurface.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun StudyPlanModuleCard(
    index: Int,
    roadmapId: String,
    moduleUi: StudyPlanModuleUi,
    isExpanded: Boolean,
    showConcept: Boolean,
    problemsBySlug: Map<String, ProblemSummary>,
    progressBySlug: Map<String, com.example.offbyone.domain.model.UserProgress>,
    cachedSlugs: Set<String>,
    onToggleExpand: () -> Unit,
    onToggleConcept: () -> Unit,
    onOpenProblem: (String, Int?) -> Unit,
    onLoadMore: () -> Unit,
    onDownloadOffline: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    val module = moduleUi.module
    val stats = moduleUi.stats
    val isModuleDone = stats.totalCount > 0 && stats.solvedCount == stats.totalCount

    AestheticCard(
        borderColor = if (isModuleDone) semantics.easyDot.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isModuleDone) semantics.easyContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        if (isModuleDone) semantics.easyDot.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isModuleDone) {
                            Icon(
                                imageVector = AppIcons.CheckCircle,
                                contentDescription = "Module completed",
                                tint = semantics.easyText,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = index.toString().padStart(2, '0'),
                                style = MonoTabularStyle.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = module.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${stats.solvedCount}/${stats.totalCount} solved · ${stats.cachedCount}/${stats.totalCount} offline",
                        style = MonoTabularStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    imageVector = if (isExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse module" else "Expand module",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isExpanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (stats.isPrefetchingDetails) {
                        LinearProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (module.conceptCardMd.isNotBlank() || module.keyTemplatesMd.isNotBlank()) {
                            OutlinedButton(
                                onClick = onToggleConcept,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Icon(AppIcons.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (showConcept) "Hide Notes" else "Notes & Code", maxLines = 1)
                            }
                        }

                        val dl = moduleUi.downloadProgress
                        OutlinedButton(
                            onClick = onDownloadOffline,
                            enabled = dl?.isRunning != true,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    dl?.isRunning == true -> "${dl.completed}/${dl.total}"
                                    stats.cachedCount == stats.totalCount && stats.totalCount > 0 -> "Saved Offline"
                                    else -> "Save Offline"
                                },
                                maxLines = 1
                            )
                        }
                    }

                    AnimatedVisibility(visible = showConcept) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (module.conceptCardMd.isNotBlank()) {
                                AsyncMarkdown(content = module.conceptCardMd)
                            }
                            if (module.keyTemplatesMd.isNotBlank()) {
                                AsyncMarkdown(content = module.keyTemplatesMd)
                            }
                        }
                    }

                    moduleUi.displaySlugs.forEachIndexed { problemIdx, slug ->
                        val summary = problemsBySlug[slug]
                        val isSolved = progressBySlug[slug]?.status == ProblemStatus.SOLVED
                        val isCached = slug in cachedSlugs
                        Surface(
                            onClick = { onOpenProblem(slug, summary?.effectiveApiId) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (isSolved) semantics.easyDot.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${problemIdx + 1}.",
                                    style = MonoTabularStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = if (isSolved) semantics.easyText else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = summary?.title ?: slug,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        summary?.let {
                                            Text(
                                                text = it.difficulty,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when (it.difficulty.lowercase()) {
                                                    "easy" -> semantics.easyText
                                                    "medium" -> semantics.mediumText
                                                    "hard" -> semantics.hardText
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        if (isCached) {
                                            Text(
                                                text = "· Offline",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantics.easyText
                                            )
                                        }
                                    }
                                }
                                if (isSolved) {
                                    Icon(
                                        imageVector = AppIcons.CheckCircle,
                                        contentDescription = "Solved",
                                        tint = semantics.easyText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    stats.loadMoreError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantics.hardText
                        )
                    }

                    if (stats.hasMoreProblems) {
                        TactileButton(
                            onClick = onLoadMore,
                            enabled = stats.canLoadMore && !stats.isLoadingMore
                        ) {
                            Text(
                                text = when {
                                    stats.isLoadingMore -> "Loading 8 more…"
                                    stats.canLoadMore -> "Load ${stats.batchSize} More"
                                    else -> "Solve all ${stats.totalCount} to unlock next ${stats.batchSize}"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else if (stats.isExhausted) {
                        Text(
                            text = "All ${stats.totalProblemCount} problems in $roadmapId · ${module.title} unlocked.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicRoadmapHeroCard(roadmap: TopicRoadmap) {
    val semantics = LocalSemanticColors.current
    val targetFraction = (roadmap.masteryPercent / 100f).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "topicMastery"
    )
    GamifiedHeroBannerCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "PATTERN MASTERY TRACK",
                        style = EditorialOverlineStyle,
                        color = semantics.heroOnSurfaceMuted
                    )
                    Text(
                        text = roadmap.topicLabel,
                        style = MaterialTheme.typography.headlineMedium,
                        color = semantics.heroOnSurface
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${roadmap.masteryPercent}%",
                    style = EditorialStatStyle.copy(fontSize = 30.sp),
                    color = semantics.heroGlow
                )
            }
            Text(
                text = if (roadmap.coreComplete) {
                    "Core Complete · ${roadmap.hardRemaining} Hard remaining"
                } else {
                    "Core ${roadmap.learnCore.completed}/${roadmap.learnCore.total} · ${roadmap.hardRemaining} Hard remaining"
                },
                style = MaterialTheme.typography.labelMedium,
                color = semantics.heroOnSurfaceMuted
            )
            LinearProgressIndicator(
                progress = { animatedFraction },
                color = semantics.heroGlow,
                trackColor = semantics.heroOnSurface.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun RoadmapProblemIdRow(
    orderIndex: Int,
    apiId: Int,
    summary: ProblemSummary?,
    isSolved: Boolean,
    cachedSlugs: Set<String>,
    onClick: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    val shape = RoundedCornerShape(14.dp)
    val isCached = summary != null && summary.slug in cachedSlugs

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSolved) semantics.easyDot.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSolved) {
                Icon(
                    imageVector = AppIcons.CheckCircle,
                    contentDescription = "Solved",
                    tint = semantics.easyText,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Text(
                    text = "$orderIndex",
                    style = MonoTabularStyle.copy(
                        fontSize = MaterialTheme.typography.labelMedium.fontSize,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = summary?.title ?: "Problem #$apiId",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (summary != null) {
                        DifficultyBadge(difficulty = summary.difficulty)
                        if (!summary.hasPythonJudge) {
                            Text(
                                text = "Practice",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = "ID #$apiId",
                            style = MonoTabularStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isCached) {
                        StatusDotPill(
                            label = "Offline",
                            dotColor = semantics.easyDot,
                            textColor = semantics.easyText,
                            containerColor = semantics.easyContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedStageCard(
    title: String,
    subtitle: String,
    errorMessage: String?,
    isChecking: Boolean,
    onCheckGate: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    AestheticCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppIcons.Lock,
                    contentDescription = "Locked stage",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantics.mediumContainer,
                    border = BorderStroke(1.dp, semantics.mediumDot.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantics.mediumText,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            OutlinedButton(
                onClick = onCheckGate,
                enabled = !isChecking,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(if (isChecking) "Checking unlock…" else "Verify Unlock Gate")
            }
        }
    }
}

@Composable
private fun HardSetProblemCard(
    problem: HardSetProblem,
    isSolved: Boolean,
    onClick: () -> Unit
) {
    val semantics = LocalSemanticColors.current
    AestheticCard(
        onClick = onClick,
        borderColor = if (isSolved) semantics.easyDot.copy(alpha = 0.4f) else semantics.hardDot.copy(alpha = 0.3f)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isSolved) AppIcons.CheckCircle else AppIcons.Whatshot,
                        contentDescription = null,
                        tint = if (isSolved) semantics.easyText else semantics.hardText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = problem.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                DifficultyBadge(difficulty = problem.difficulty)
            }

            problem.whyRecommended?.takeIf { it.isNotBlank() }?.let { why ->
                Text(
                    text = why,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val metaParts = buildList {
                problem.tier?.takeIf { it.isNotBlank() }?.let { add(it) }
                problem.timeTargetMinutes?.let { add("~${it}m est.") }
                if (problem.patternTwist.isNotEmpty()) add(problem.patternTwist.joinToString(", "))
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MonoTabularStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
