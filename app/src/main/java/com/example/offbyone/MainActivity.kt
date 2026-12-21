package com.example.offbyone

import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.example.offbyone.core.ui.components.DotGridBackground
import com.example.offbyone.core.ui.navigation.AppNavigator
import com.example.offbyone.core.ui.navigation.HomeRoute
import com.example.offbyone.core.ui.navigation.LearnRoute
import com.example.offbyone.core.ui.navigation.MockSessionRoute
import com.example.offbyone.core.ui.navigation.ParsonsRoute
import com.example.offbyone.core.ui.navigation.PatternSprintRoute
import com.example.offbyone.core.ui.navigation.PracticeRoute
import com.example.offbyone.core.ui.navigation.ProfileRoute
import com.example.offbyone.core.ui.navigation.TOP_LEVEL_DESTINATIONS
import com.example.offbyone.core.ui.navigation.TopLevelDestination
import com.example.offbyone.core.ui.navigation.WorkspaceRoute
import com.example.offbyone.core.ui.navigation.rememberAppNavigationState
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import com.example.offbyone.core.ui.theme.OffByOneTheme
import com.example.offbyone.core.ui.theme.ThemeMode
import com.example.offbyone.feature.drills.ParsonsScreen
import com.example.offbyone.feature.drills.PatternSprintScreen
import com.example.offbyone.feature.home.HomeScreen
import com.example.offbyone.feature.learn.LearnScreen
import com.example.offbyone.feature.mock.MockSessionScreen
import com.example.offbyone.feature.practice.PracticeScreen
import com.example.offbyone.feature.profile.ProfileScreen
import com.example.offbyone.feature.workspace.WorkspaceScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            val mainViewModel: AppMainViewModel = hiltViewModel()
            val rootState by mainViewModel.uiState.collectAsStateWithLifecycle()
            OffByOneAppRoot(
                themeMode = rootState.themeMode,
                codeFontSizeSp = rootState.codeFontSizeSp
            )
        }
    }
}

@Composable
fun OffByOneAppRoot(
    themeMode: ThemeMode = ThemeMode.DARK,
    codeFontSizeSp: Int = 14
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    OffByOneTheme(
        themeMode = themeMode,
        codeFontSizeSp = codeFontSizeSp
    ) {
        val navigationState = rememberAppNavigationState(startRoute = HomeRoute)
        val navigator = remember(navigationState) { AppNavigator(navigationState) }

        DotGridBackground {
            Scaffold(
                contentWindowInsets = WindowInsets(0.dp),
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                bottomBar = {
                    if (navigationState.isTopLevelCurrent) {
                        WorkbenchDockNavBar(
                            destinations = TOP_LEVEL_DESTINATIONS,
                            currentRoute = navigationState.topLevelRoute,
                            onSelect = { destination ->
                                navigator.navigateToTopLevel(destination.route)
                            }
                        )
                    }
                }
            ) { innerPadding ->
            val entryProvider = entryProvider<NavKey> {
                entry<HomeRoute> {
                    HomeScreen(
                        contentPadding = innerPadding,
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        },
                        onOpenLearn = { navigator.navigateToTopLevel(LearnRoute) },
                        onOpenPatternSprint = { navigator.navigate(PatternSprintRoute()) },
                        onOpenParsons = { navigator.navigate(ParsonsRoute()) },
                        onStartMock = { navigator.navigate(MockSessionRoute(mode = "STANDARD_2M")) }
                    )
                }
                entry<LearnRoute> {
                    LearnScreen(
                        contentPadding = innerPadding,
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        }
                    )
                }
                entry<PracticeRoute> {
                    PracticeScreen(
                        contentPadding = innerPadding,
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        },
                        onOpenPatternSprint = { navigator.navigate(PatternSprintRoute()) },
                        onOpenParsons = { navigator.navigate(ParsonsRoute()) }
                    )
                }
                entry<ProfileRoute> {
                    ProfileScreen(
                        contentPadding = innerPadding,
                        onStartMock = { mode -> navigator.navigate(MockSessionRoute(mode = mode)) },
                        onOpenMockSession = { id -> navigator.navigate(MockSessionRoute(sessionId = id)) },
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        },
                        onOpenPatternSprint = { topic ->
                            navigator.navigate(PatternSprintRoute(topic = topic))
                        }
                    )
                }
                entry<WorkspaceRoute> { route ->
                    WorkspaceScreen(
                        slug = route.slug,
                        apiId = route.apiId,
                        mockSessionId = route.mockSessionId,
                        onBack = { navigator.goBack() },
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        }
                    )
                }
                entry<PatternSprintRoute> { route ->
                    PatternSprintScreen(
                        drillId = route.drillId,
                        topic = route.topic,
                        onBack = { navigator.goBack() },
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        }
                    )
                }
                entry<ParsonsRoute> { route ->
                    ParsonsScreen(
                        drillId = route.drillId,
                        topic = route.topic,
                        onBack = { navigator.goBack() },
                        onOpenProblem = { slug, apiId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, apiId = apiId))
                        }
                    )
                }
                entry<MockSessionRoute> { route ->
                    MockSessionScreen(
                        sessionId = route.sessionId,
                        mode = route.mode,
                        onBack = { navigator.goBack() },
                        onOpenProblem = { slug, sessionId ->
                            navigator.navigate(WorkspaceRoute(slug = slug, mockSessionId = sessionId))
                        }
                    )
                }
            }

            NavDisplay(
                entries = navigationState.toDecoratedEntries(entryProvider),
                onBack = { navigator.goBack() }
            )
            }
        }
    }
}

@Composable
private fun WorkbenchDockNavBar(
    destinations: List<TopLevelDestination>,
    currentRoute: NavKey,
    onSelect: (TopLevelDestination) -> Unit
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val cappedLabelSp = (9.5f * fontScale.coerceAtMost(1.08f) / fontScale).sp

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Bold structural top ink divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (semantics.isDark) 1.25.dp else 1.5.dp)
                    .background(if (semantics.isDark) MaterialTheme.colorScheme.outlineVariant else semantics.hairlineStrong)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { destination ->
                    val isSelected = currentRoute == destination.route
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (isPressed) 0.94f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
                        label = "navItemScale"
                    )
                    val tileBg by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 150),
                        label = "navTileBg"
                    )
                    val tileBorder by animateColorAsState(
                        targetValue = if (isSelected) {
                            if (semantics.isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else semantics.hairlineStrong
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 150),
                        label = "navTileBorder"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            if (semantics.isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(durationMillis = 150),
                        label = "navContentColor"
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { selected = isSelected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Tab
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(destination)
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = tileBg,
                        border = BorderStroke(1.25.dp, tileBorder),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Top active LED accent bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (isSelected) 0.55f else 0f)
                                    .height(2.5.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSelected) destination.selectedIcon else destination.icon,
                                    contentDescription = destination.contentDescription,
                                    tint = contentColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = destination.label.uppercase(),
                                    style = MonoTabularStyle.copy(
                                        fontSize = cappedLabelSp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        letterSpacing = 0.5.sp
                                    ),
                                    color = contentColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
