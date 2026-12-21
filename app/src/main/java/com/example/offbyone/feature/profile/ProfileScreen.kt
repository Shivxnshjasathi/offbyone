package com.example.offbyone.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import com.example.offbyone.core.ui.components.AppIcons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.offbyone.core.ui.components.AestheticCard
import com.example.offbyone.core.ui.components.DifficultyBadge
import com.example.offbyone.core.ui.components.GamifiedHeroBannerCard
import com.example.offbyone.core.ui.components.HeuristicDisclaimerRow
import com.example.offbyone.core.ui.components.MonochromeSegmentedControl
import com.example.offbyone.core.ui.components.SectionHeaderRow
import com.example.offbyone.core.ui.components.TactileButton
import com.example.offbyone.core.ui.theme.EditorialOverlineStyle
import com.example.offbyone.core.ui.theme.EditorialStatStyle
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import com.example.offbyone.core.ui.theme.ThemeMode
import com.example.offbyone.domain.model.SmartAnalysis
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    contentPadding: PaddingValues,
    onStartMock: (String) -> Unit,
    onOpenMockSession: (Long) -> Unit,
    onOpenProblem: (String, Int?) -> Unit,
    onOpenPatternSprint: (String?) -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantics = LocalSemanticColors.current

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = viewModel.generateBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream")
                }
            }.onSuccess {
                viewModel.notifyBackupExported(success = true)
            }.onFailure { err ->
                viewModel.notifyBackupExported(success = false, errorMessage = err.message)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("Unable to read selected file")
                }
            }.onSuccess { raw ->
                viewModel.importBackupJson(raw)
            }.onFailure { err ->
                viewModel.notifyBackupExported(success = false, errorMessage = err.message)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Profile",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "STATS & MOCKS",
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
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top 3-Stat Bento Overview
            item(key = "stat_bento", contentType = "stat_bento") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatBentoCard(
                        value = "${state.totalSolvedCount}",
                        label = "Solved",
                        accentColor = semantics.mintSuccess,
                        modifier = Modifier.weight(1f)
                    )
                    StatBentoCard(
                        value = "${state.activeDaysLast365}",
                        label = "Active Days",
                        accentColor = semantics.streakAccent,
                        modifier = Modifier.weight(1f)
                    )
                    StatBentoCard(
                        value = "${state.bookmarks.size}",
                        label = "Bookmarks",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Smart Mastery & Readiness (API)
            item(key = "smart_mastery_section", contentType = "smart_mastery") {
                SmartMasterySection(
                    analysis = state.smartAnalysis,
                    solvedApiCount = state.solvedApiCount,
                    healthStatus = state.healthInfo?.let {
                        "${it.status.uppercase()} · v${it.datasetVersion} (${it.totalProblems})"
                    },
                    isLoading = state.isSmartLoading,
                    error = state.smartError,
                    onRefresh = viewModel::refreshSmartAnalysis,
                    onOpenProblem = onOpenProblem,
                    onOpenPatternSprint = onOpenPatternSprint
                )
            }

            // Timed Mocks Section
            item(key = "mocks_section", contentType = "mocks_section") {
                SectionHeaderRow(title = "Timed Interview Mocks", trailing = "Offline", indexLabel = "01")
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.activeMockSession?.let { active ->
                        GamifiedHeroBannerCard(onClick = { onOpenMockSession(active.id) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "ACTIVE MOCK IN PROGRESS",
                                        style = EditorialOverlineStyle,
                                        color = semantics.heroOnSurfaceMuted
                                    )
                                    Text(
                                        text = active.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = semantics.heroOnSurface
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = semantics.heroGlow.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, semantics.heroGlow.copy(alpha = 0.35f)),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AppIcons.PlayArrow,
                                            contentDescription = "Resume mock",
                                            tint = semantics.heroGlow
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MockLaunchCard(
                            title = "2 Medium",
                            subtitle = "45 min · Interview",
                            accentColor = MaterialTheme.colorScheme.primary,
                            accentContainer = MaterialTheme.colorScheme.primaryContainer,
                            onClick = { onStartMock("STANDARD_2M") },
                            modifier = Modifier.weight(1f)
                        )
                        MockLaunchCard(
                            title = "1 Med + 1 Hard",
                            subtitle = "60 min · Stretch",
                            accentColor = semantics.streakAccent,
                            accentContainer = semantics.streakContainer,
                            onClick = { onStartMock("MIXED_MH") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (state.pastMockSessions.isNotEmpty()) {
                item(key = "mock_history_header", contentType = "section_header") {
                    Text(
                        text = "Recent Mock Scorecards",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(
                    items = state.pastMockSessions.take(3),
                    key = { "mock_${it.id}" },
                    contentType = { "mock_history_card" }
                ) { session ->
                    val dateText = Instant.ofEpochMilli(session.startedAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                        .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    AestheticCard(onClick = { onOpenMockSession(session.id) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(session.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = dateText,
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.bodySmall.fontSize
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = semantics.acContainer
                            ) {
                                Text(
                                    text = "${session.solvedCount} solved",
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.labelMedium.fontSize,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = semantics.ac,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Analytics: 365-Day Fresh Mint Heatmap
            item(key = "heatmap", contentType = "heatmap") {
                SectionHeaderRow(title = "365-Day Activity", trailing = "${state.activeDaysLast365}d")
                Spacer(Modifier.height(8.dp))
                ActivityHeatmapCard(
                    todayEpochDay = state.todayEpochDay,
                    dailyCounts = state.dailyActivityCounts,
                    activeDays = state.activeDaysLast365,
                    totalSolved = state.totalSolvedCount
                )
            }

            // Analytics: Difficulty Progress Rings (Semantic DSA colors strictly)
            item(key = "difficulty_rings", contentType = "difficulty_rings") {
                SectionHeaderRow(title = "Difficulty Breakdown")
                Spacer(Modifier.height(8.dp))
                AestheticCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        state.difficultyRings.forEach { ring ->
                            val color = when (ring.difficulty) {
                                "Easy" -> semantics.easyText
                                "Medium" -> semantics.mediumText
                                else -> semantics.hardText
                            }
                            DifficultyRingItem(
                                analytics = ring,
                                ringColor = color
                            )
                        }
                    }
                }
            }

            // Analytics: Weakest Patterns with actionable Practice Sprint pill
            if (state.weakestPatterns.isNotEmpty()) {
                item(key = "weakest_patterns", contentType = "weakest_patterns") {
                    SectionHeaderRow(title = "Focus Areas", trailing = "Accuracy")
                    Spacer(Modifier.height(8.dp))
                    AestheticCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            state.weakestPatterns.forEach { item ->
                                val barColor = when {
                                    item.accuracyPercent >= 70 -> semantics.mintSuccess
                                    item.accuracyPercent >= 40 -> semantics.streakAccent
                                    else -> semantics.hardText
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.pattern,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${item.accuracyPercent}% (${item.acCount}/${item.totalAttempts} AC)",
                                                style = MonoTabularStyle.copy(
                                                    fontSize = MaterialTheme.typography.labelSmall.fontSize
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable { onOpenPatternSprint(null) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Bolt,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Practice",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { (item.accuracyPercent / 100f).coerceIn(0f, 1f) },
                                        color = barColor,
                                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bookmarks
            item(key = "bookmarks", contentType = "bookmarks_section") {
                SectionHeaderRow(title = "Bookmarks (${state.bookmarks.size})")
                Spacer(Modifier.height(8.dp))
                if (state.bookmarks.isEmpty()) {
                    EmptyCollectionNote("Bookmark problems in Practice or Workspace for quick offline access.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.bookmarks.take(8).forEach { entry ->
                            AestheticCard(
                                onClick = {
                                    onOpenProblem(
                                        entry.progress.slug,
                                        entry.progress.apiId ?: entry.summary?.effectiveApiId
                                    )
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            AppIcons.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = entry.summary?.title ?: entry.progress.slug,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    entry.summary?.let { DifficultyBadge(difficulty = it.difficulty) }
                                }
                            }
                        }
                    }
                }
            }

            // Personal Notes
            item(key = "notes", contentType = "notes_section") {
                SectionHeaderRow(title = "Saved Notes (${state.notes.size})")
                Spacer(Modifier.height(8.dp))
                if (state.notes.isEmpty()) {
                    EmptyCollectionNote("Write personal approach notes on any problem in the Workspace tab.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.notes.take(8).forEach { entry ->
                            AestheticCard(
                                onClick = {
                                    onOpenProblem(
                                        entry.progress.slug,
                                        entry.progress.apiId ?: entry.summary?.effectiveApiId
                                    )
                                }
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            AppIcons.EditNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = entry.summary?.title ?: entry.progress.slug,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                    Text(
                                        text = entry.progress.notesMd,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Preferences (Theme, Font Size, Daily Goal)
            item(key = "preferences", contentType = "preferences_section") {
                SectionHeaderRow(title = "Appearance & Study")
                Spacer(Modifier.height(8.dp))
                AestheticCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Theme", style = MaterialTheme.typography.titleSmall)
                            val modes = listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM)
                            MonochromeSegmentedControl(
                                options = listOf("Dark", "Light", "System"),
                                selectedIndex = modes.indexOf(state.themeMode).coerceAtLeast(0),
                                onSelect = { idx -> viewModel.setThemeMode(modes[idx]) }
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Code Font Size", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${state.codeFontSizeSp} sp",
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.labelLarge.fontSize,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = state.codeFontSizeSp.toFloat(),
                                onValueChange = { viewModel.setCodeFontSize(it.roundToInt()) },
                                valueRange = 11f..22f,
                                steps = 10,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = semantics.codeSurface,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "def solve(nums: list[int]) -> int:",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = state.codeFontSizeSp.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    modifier = Modifier.size(34.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = semantics.streakContainer
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AppIcons.LocalFireDepartment,
                                            contentDescription = null,
                                            tint = semantics.streakAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text("Daily Solve Goal", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${state.dailyGoal} problem(s) per day",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.setDailyGoal(state.dailyGoal - 1) },
                                    enabled = state.dailyGoal > 1
                                ) {
                                    Icon(AppIcons.Remove, contentDescription = "Decrease daily goal")
                                }
                                Text(
                                    text = "${state.dailyGoal}",
                                    style = MonoTabularStyle.copy(
                                        fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = { viewModel.setDailyGoal(state.dailyGoal + 1) },
                                    enabled = state.dailyGoal < 20
                                ) {
                                    Icon(AppIcons.Add, contentDescription = "Increase daily goal")
                                }
                            }
                        }
                    }
                }
            }

            // Backup & Restore (SAF JSON)
            item(key = "backup", contentType = "backup_section") {
                SectionHeaderRow(title = "Offline Backup & Restore")
                Spacer(Modifier.height(8.dp))
                AestheticCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Export progress, FSRS intervals, notes, drafts, attempts, and mock history to a local JSON file. Imports merge by newest timestamp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        state.backupMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = viewModel::dismissBackupBanner) {
                                        Text("OK", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 49.dp)
                            ) {
                                Icon(AppIcons.Upload, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Import")
                            }
                            TactileButton(
                                onClick = { exportLauncher.launch("offbyone-backup.json") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(AppIcons.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Export", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBentoCard(
    value: String,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    AestheticCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = EditorialOverlineStyle.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = EditorialStatStyle.copy(fontSize = 30.sp),
                color = accentColor
            )
        }
    }
}

@Composable
private fun MockLaunchCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    accentContainer: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AestheticCard(
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.size(30.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = accentContainer,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Timer,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(text = title, style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActivityHeatmapCard(
    todayEpochDay: Long,
    dailyCounts: Map<Long, Int>,
    activeDays: Int,
    totalSolved: Int
) {
    val ramp = LocalSemanticColors.current.heatmapRamp

    AestheticCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$activeDays active day(s) in last 365d",
                    style = MonoTabularStyle.copy(
                        fontSize = MaterialTheme.typography.bodySmall.fontSize
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$totalSolved solved",
                    style = MonoTabularStyle.copy(
                        fontSize = MaterialTheme.typography.labelLarge.fontSize,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = LocalSemanticColors.current.mintSuccess
                )
            }

            // 53 columns x 7 rows = 371 slots covering the last 365 days
            val totalCols = 53
            val rows = 7
            val cellSizeDp = 10.dp
            val gapDp = 3.dp
            val canvasWidthDp = cellSizeDp * totalCols + gapDp * (totalCols - 1)
            val canvasHeightDp = cellSizeDp * rows + gapDp * (rows - 1)

            // Precompute color bucket indices once per data change (avoiding map lookups during Canvas draw)
            val cellColorBuckets = remember(todayEpochDay, dailyCounts) {
                val totalSlots = totalCols * rows
                val startEpoch = todayEpochDay - (totalSlots - 1)
                IntArray(totalSlots) { slot ->
                    val day = startEpoch + slot
                    if (day > todayEpochDay || day < todayEpochDay - 364) {
                        -1
                    } else {
                        val count = dailyCounts[day] ?: 0
                        when {
                            count <= 0 -> 0
                            count == 1 -> 1
                            count == 2 -> 2
                            count == 3 -> 3
                            else -> 4
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .width(canvasWidthDp)
                        .height(canvasHeightDp)
                        .drawWithCache {
                            val cellPx = cellSizeDp.toPx()
                            val gapPx = gapDp.toPx()
                            val stepPx = cellPx + gapPx
                            val cellSize = Size(cellPx, cellPx)
                            val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                            val outOfWindowColor = ramp[0].copy(alpha = 0.4f)

                            onDrawBehind {
                                for (col in 0 until totalCols) {
                                    val x = col * stepPx
                                    for (row in 0 until rows) {
                                        val bucket = cellColorBuckets[col * rows + row]
                                        val color = if (bucket < 0) outOfWindowColor else ramp[bucket]
                                        drawRoundRect(
                                            color = color,
                                            topLeft = Offset(x, row * stepPx),
                                            size = cellSize,
                                            cornerRadius = radius
                                        )
                                    }
                                }
                            }
                        }
                )
            }

            // Fresh Mint Intensity Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Less",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    ramp.forEach { swatchColor ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(swatchColor)
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "More",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DifficultyRingItem(
    analytics: DifficultyAnalytics,
    ringColor: Color
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val denom = analytics.judgedTotal.coerceAtLeast(analytics.solvedCount).coerceAtLeast(1)
    val targetFraction = (analytics.solvedCount.toFloat() / denom).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "diffRing_${analytics.difficulty}"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(68.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 6.5.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedFraction,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = "${analytics.solvedCount}",
                style = MonoTabularStyle.copy(
                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = analytics.difficulty,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ringColor
        )
        Text(
            text = "${analytics.solvedCount}/${analytics.judgedTotal} judged",
            style = MonoTabularStyle.copy(
                fontSize = MaterialTheme.typography.labelSmall.fontSize
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyCollectionNote(message: String) {
    AestheticCard {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartMasterySection(
    analysis: SmartAnalysis?,
    solvedApiCount: Int,
    healthStatus: String?,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onOpenProblem: (String, Int?) -> Unit,
    onOpenPatternSprint: (String?) -> Unit
) {
    val semantics = LocalSemanticColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AppIcons.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Smart Mastery & Readiness",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            TextButton(
                onClick = onRefresh,
                enabled = !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = "Refresh smart analysis",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text("Refresh")
            }
        }

        if (error != null) {
            AestheticCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.ErrorOutline,
                            contentDescription = null,
                            tint = semantics.hardText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Smart Analysis Error",
                            style = MaterialTheme.typography.titleSmall,
                            color = semantics.hardText
                        )
                    }
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onRefresh) {
                        Text("Retry")
                    }
                }
            }
        }

        if (analysis != null) {
            var showBreakdown by remember { mutableStateOf(false) }
            AestheticCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Readiness Tier",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = analysis.currentReadinessTier,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${analysis.solvedCount} API solved",
                                style = MonoTabularStyle.copy(
                                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = semantics.mintSuccess
                            )
                            Text(
                                text = healthStatus ?: "$solvedApiCount synced locally",
                                style = MonoTabularStyle.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    TextButton(
                        onClick = { showBreakdown = !showBreakdown },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = if (showBreakdown) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (showBreakdown) "Hide Mastery Breakdown" else "Show Mastery Breakdown",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    if (showBreakdown) {

                    if (analysis.topicMastery.isNotEmpty()) {
                        Text(
                            text = "Topic Mastery",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            analysis.topicMastery.take(5).forEach { topic ->
                                MasteryProgressRow(
                                    label = topic.topic,
                                    solved = topic.solved,
                                    total = topic.total,
                                    percent = topic.masteryPercent
                                )
                            }
                        }
                    }

                    if (analysis.patternMastery.isNotEmpty()) {
                        Text(
                            text = "Pattern Mastery",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            analysis.patternMastery.take(5).forEach { pattern ->
                                MasteryProgressRow(
                                    label = pattern.label,
                                    solved = pattern.solved,
                                    total = pattern.total,
                                    percent = pattern.masteryPercent
                                )
                            }
                        }
                    }

                    if (analysis.weakestPatterns.isNotEmpty()) {
                        Text(
                            text = "Weakest Patterns (Smart API)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            analysis.weakestPatterns.take(4).forEach { weak ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = weak.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${weak.masteryPercent}% · ${weak.solved}/${weak.total} solved",
                                                    style = MonoTabularStyle.copy(
                                                        fontSize = MaterialTheme.typography.labelSmall.fontSize
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable { onOpenPatternSprint(weak.id) }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = AppIcons.Bolt,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = "Practice",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        }
                                        if (weak.skippedTiers.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                weak.skippedTiers.forEach { tier ->
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = semantics.mediumContainer,
                                                        border = BorderStroke(1.dp, semantics.mediumDot.copy(alpha = 0.35f))
                                                    ) {
                                                        Text(
                                                            text = "Skipped: $tier",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = semantics.mediumText,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

                    if (analysis.topRecommendations.isNotEmpty()) {
                        Text(
                            text = "Recommended Next",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            analysis.topRecommendations.forEach { rec ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onOpenProblem(rec.slug, rec.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                DifficultyBadge(difficulty = rec.difficulty)
                                                Text(
                                                    text = rec.primaryPattern,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = rec.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = rec.whyRecommended,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = AppIcons.ArrowForward,
                                            contentDescription = "Open recommendation",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                    HeuristicDisclaimerRow(
                        text = "Readiness tier, mastery percentages, and recommendations are heuristic estimates computed from your local solved progress."
                    )
                }
            }
        } else if (error == null && !isLoading) {
            EmptyCollectionNote("Smart readiness analysis has not been loaded yet. Tap Refresh to analyze.")
        }
    }
}

@Composable
private fun MasteryProgressRow(
    label: String,
    solved: Int,
    total: Int,
    percent: Int
) {
    val semantics = LocalSemanticColors.current
    val barColor = when {
        percent >= 70 -> semantics.mintSuccess
        percent >= 35 -> semantics.streakAccent
        else -> MaterialTheme.colorScheme.primary
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$percent% ($solved/$total)",
                style = MonoTabularStyle.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { (percent / 100f).coerceIn(0f, 1f) },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
        )
    }
}
