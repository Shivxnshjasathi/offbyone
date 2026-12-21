package com.example.offbyone.feature.workspace

import android.content.Context
import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.offbyone.core.ui.components.AppIcons
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.CodeEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eclipse.tm4e.core.registry.IThemeSource

private object SoraTextMateBootstrap {
    @Volatile
    private var initialized = false
    private val initMutex = Mutex()

    private const val THEME_DARK = "darcula"
    private const val THEME_LIGHT = "quietlight"

    fun isInitialized(): Boolean = initialized

    suspend fun ensureInitialized(context: Context, isDark: Boolean) {
        initMutex.withLock {
            withContext(Dispatchers.IO) {
                if (!initialized) {
                    FileProviderRegistry.getInstance()
                        .addFileProvider(AssetsFileResolver(context.applicationContext.assets))

                    val themeRegistry = ThemeRegistry.getInstance()
                    loadTheme(themeRegistry, "textmate/themes/darcula.json", THEME_DARK, isDark = true)
                    loadTheme(themeRegistry, "textmate/themes/quietlight.json", THEME_LIGHT, isDark = false)

                    GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
                    initialized = true
                }
                ThemeRegistry.getInstance().setTheme(if (isDark) THEME_DARK else THEME_LIGHT)
            }
        }
    }

    private fun loadTheme(
        registry: ThemeRegistry,
        assetPath: String,
        name: String,
        isDark: Boolean
    ) {
        val stream = FileProviderRegistry.getInstance().tryGetInputStream(assetPath) ?: return
        val source = IThemeSource.fromInputStream(stream, assetPath, null)
        val model = ThemeModel(source, name).apply {
            this.isDark = isDark
        }
        registry.loadTheme(model, false)
    }
}

@Stable
class SoraEditorController {
    internal var editorRef: CodeEditor? = null
    internal var suppressListener: Boolean = false

    fun insertSymbol(symbol: String) {
        val editor = editorRef ?: return
        val insertion = if (symbol == "Tab") "    " else symbol
        editor.insertText(insertion, insertion.length)
        editor.requestFocus()
    }

    fun undo() {
        val editor = editorRef ?: return
        if (editor.canUndo()) {
            editor.undo()
        }
    }

    fun redo() {
        val editor = editorRef ?: return
        if (editor.canRedo()) {
            editor.redo()
        }
    }
}

@Composable
fun rememberSoraEditorController(): SoraEditorController = remember { SoraEditorController() }

@Composable
fun SoraPythonEditor(
    code: String,
    onCodeChanged: (String) -> Unit,
    isDarkTheme: Boolean,
    fontSizeSp: Int,
    controller: SoraEditorController,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantics = LocalSemanticColors.current
    val latestOnCodeChanged by rememberUpdatedState(onCodeChanged)
    var editorInstance by remember { mutableStateOf<CodeEditor?>(null) }
    var textMateReady by remember { mutableStateOf(SoraTextMateBootstrap.isInitialized()) }

    LaunchedEffect(context, isDarkTheme) {
        SoraTextMateBootstrap.ensureInitialized(context, isDarkTheme)
        textMateReady = true
        editorInstance?.colorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())
    }

    LaunchedEffect(fontSizeSp, editorInstance) {
        editorInstance?.setTextSize(fontSizeSp.toFloat())
    }

    LaunchedEffect(code, editorInstance) {
        val editor = editorInstance ?: return@LaunchedEffect
        val currentText = editor.text.toString()
        if (currentText != code) {
            controller.suppressListener = true
            try {
                editor.setText(code)
            } finally {
                controller.suppressListener = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.editorRef = null
            editorInstance?.release()
            editorInstance = null
        }
    }

    if (!textMateReady) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(semantics.codeSurface),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        return
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            CodeEditor(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                typefaceText = Typeface.MONOSPACE
                typefaceLineNumber = Typeface.MONOSPACE
                setTextSize(fontSizeSp.toFloat())
                isLineNumberEnabled = true
                isWordwrap = false
                tabWidth = 4
                colorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())
                setEditorLanguage(TextMateLanguage.create("source.python", false))
                controller.suppressListener = true
                try {
                    setText(code)
                } finally {
                    controller.suppressListener = false
                }
                subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                    if (!controller.suppressListener) {
                        latestOnCodeChanged(text.toString())
                    }
                }
                controller.editorRef = this
                editorInstance = this
            }
        }
    )
}

private val PYTHON_SYMBOLS = listOf(
    "Tab", "(", ")", "[", "]", "{", "}", ":", "=", "_", "<", ">", "#"
)

@Composable
fun PythonSymbolAccessoryBar(
    controller: SoraEditorController,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        controller.undo()
                    }
                ) {
                    Icon(
                        imageVector = AppIcons.Undo,
                        contentDescription = "Undo edit",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        controller.redo()
                    }
                ) {
                    Icon(
                        imageVector = AppIcons.Redo,
                        contentDescription = "Redo edit",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PYTHON_SYMBOLS.forEach { symbol ->
                        val isTab = symbol == "Tab"
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                controller.insertSymbol(symbol)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isTab) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isTab) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = if (isTab) "TAB" else symbol,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isTab) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
