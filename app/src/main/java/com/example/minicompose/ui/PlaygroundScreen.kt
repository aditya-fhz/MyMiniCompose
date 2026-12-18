package com.example.minicompose.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.minicompose.engine.ParseException
import com.example.minicompose.engine.Program
import com.example.minicompose.engine.RenderMiniCompose
import com.example.minicompose.engine.parseMiniCompose
import kotlinx.coroutines.delay

private val StudioCanvasBg = Color(0xFFF3F5F9)
private val StudioHeaderBg = Color(0xFFFFFFFF)
private val StudioBorder = Color(0xFFDCE2EC)
private val LiveGreen = Color(0xFF16A34A)
private val StaleAmber = Color(0xFFD97706)
private val EditorBg = Color(0xFF131720)
private val EditorHeaderBg = Color(0xFF1A202C)
private val EditorGutterBg = Color(0xFF0E1118)
private val EditorTextColor = Color(0xFFE6EDF3)
private val EditorMutedText = Color(0xFF7B879B)
private val EditorAccent = Color(0xFF38BDF8)
private val ErrorSurfaceBg = Color(0xFF451219)
private val ErrorBorder = Color(0xFFDC2626)
private val ErrorText = Color(0xFFFECACA)
private val ErrorBadgeBg = Color(0xFFDC2626)

@Composable
fun PlaygroundScreen(modifier: Modifier = Modifier) {
    var selectedExampleId by rememberSaveable { mutableStateOf(Examples.defaultExample.id) }
    var code by rememberSaveable { mutableStateOf(Examples.defaultExample.code) }

    val initialParse = remember {
        tryParseProgram(code)
    }

    var lastValidProgram by remember { mutableStateOf<Program?>(initialParse.program) }
    var parseError by remember { mutableStateOf<String?>(initialParse.error) }
    var runtimeError by remember { mutableStateOf<String?>(null) }

    val stateStore = remember { mutableMapOf<String, MutableState<Any?>>() }
    var resetVersion by remember { mutableIntStateOf(0) }
    var isParsing by remember { mutableStateOf(false) }
    var skipNextDebounce by remember { mutableStateOf(false) }

    LaunchedEffect(code) {
        if (skipNextDebounce) {
            skipNextDebounce = false
            return@LaunchedEffect
        }
        isParsing = true
        delay(300L)
        val result = tryParseProgram(code)
        if (result.program != null) {
            lastValidProgram = result.program
            parseError = null
            runtimeError = null
        } else {
            parseError = result.error
        }
        isParsing = false
    }

    val activeError = parseError ?: runtimeError

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioCanvasBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        // Top preview pane header
        TopStudioHeader(
            hasParseError = parseError != null,
            isParsing = isParsing,
            modifier = Modifier.fillMaxWidth(),
        )

        // Top half: Live preview pane (weight 1f)
        PreviewPane(
            program = lastValidProgram,
            stateStore = stateStore,
            resetVersion = resetVersion,
            onRuntimeError = { err -> runtimeError = err },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )

        // Controls strip: 3 example chips + Reset state
        ControlsBar(
            examples = Examples.all,
            selectedExampleId = selectedExampleId,
            onSelectExample = { example ->
                selectedExampleId = example.id
                code = example.code
                stateStore.clear()
                resetVersion++
                skipNextDebounce = true
                val parsed = tryParseProgram(example.code)
                if (parsed.program != null) {
                    lastValidProgram = parsed.program
                    parseError = null
                    runtimeError = null
                } else {
                    parseError = parsed.error
                }
            },
            onResetState = {
                stateStore.clear()
                resetVersion++
                runtimeError = null
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // Bottom half: Code editor pane (weight 1f) + red error banner
        EditorPane(
            code = code,
            onCodeChange = { code = it },
            errorMessage = activeError,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
private fun TopStudioHeader(
    hasParseError: Boolean,
    isParsing: Boolean,
    modifier: Modifier = Modifier,
) {
    val statusText = when {
        hasParseError -> stringResource(R.string.status_last_valid)
        isParsing -> stringResource(R.string.status_waiting)
        else -> stringResource(R.string.status_live)
    }
    val statusColor = when {
        hasParseError -> StaleAmber
        isParsing -> EditorAccent
        else -> LiveGreen
    }

    Surface(
        modifier = modifier,
        color = StudioHeaderBg,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "{}",
                            color = EditorAccent,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusColor.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = StudioBorder)
        }
    }
}

@Composable
private fun PreviewPane(
    program: Program?,
    stateStore: MutableMap<String, MutableState<Any?>>,
    resetVersion: Int,
    onRuntimeError: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.testTag("preview_container"),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, StudioBorder),
        shadowElevation = 1.dp,
    ) {
        if (program == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.empty_preview),
                    color = Color(0xFF64748B),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            key(resetVersion) {
                Box(modifier = Modifier.fillMaxSize()) {
                    RenderMiniCompose(
                        program = program,
                        stateStore = stateStore,
                        onRuntimeError = onRuntimeError,
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlsBar(
    examples: List<CodeExample>,
    selectedExampleId: String,
    onSelectExample: (CodeExample) -> Unit,
    onResetState: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resetCd = stringResource(R.string.reset_state_cd)
    Surface(
        modifier = modifier,
        color = StudioHeaderBg,
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = StudioBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    examples.forEach { example ->
                        val selected = example.id == selectedExampleId
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectExample(example) },
                            label = {
                                Text(
                                    text = example.title,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF0F172A),
                                selectedLabelColor = Color.White,
                            ),
                            modifier = Modifier.testTag("example_chip_${example.id}"),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                TextButton(
                    onClick = onResetState,
                    modifier = Modifier
                        .testTag("reset_state_button")
                        .semantics { contentDescription = resetCd },
                ) {
                    Text(
                        text = stringResource(R.string.reset_state),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFDC2626),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorPane(
    code: String,
    onCodeChange: (String) -> Unit,
    errorMessage: String?,
    modifier: Modifier = Modifier,
) {
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val editorCd = stringResource(R.string.editor_cd)
    val lineCount = remember(code) { code.count { it == '\n' } + 1 }
    val lineNumbersText = remember(lineCount) {
        (1..lineCount).joinToString(separator = "\n")
    }

    val editorTextStyle = remember {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = EditorTextColor,
        )
    }

    Column(
        modifier = modifier
            .background(EditorBg),
    ) {
        // Editor top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EditorHeaderBg)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.editor_title),
                color = EditorMutedText,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "$lineCount baris",
                color = EditorMutedText,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        // Scrollable code area (vertical synced with line numbers, horizontal for long lines)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(verticalScroll),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
            ) {
                // Line-number gutter
                Box(
                    modifier = Modifier
                        .background(EditorGutterBg)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = lineNumbersText,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = Color(0xFF4B5563),
                            textAlign = TextAlign.End,
                        ),
                        modifier = Modifier.widthIn(min = 24.dp),
                    )
                }

                // Code editor input
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(horizontalScroll)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    BasicTextField(
                        value = code,
                        onValueChange = onCodeChange,
                        textStyle = editorTextStyle,
                        cursorBrush = SolidColor(EditorAccent),
                        modifier = Modifier
                            .widthIn(min = 320.dp)
                            .testTag("code_editor_input")
                            .semantics { contentDescription = editorCd },
                    )
                }
            }
        }

        // Red error area at bottom of editor
        AnimatedVisibility(
            visible = errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            if (errorMessage != null) {
                ErrorBanner(
                    message = errorMessage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("error_banner"),
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(max = 100.dp)
            .background(ErrorSurfaceBg)
            .border(width = 1.dp, color = ErrorBorder)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(ErrorBadgeBg)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = stringResource(R.string.error_header),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        Text(
            text = message,
            color = ErrorText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
}

private data class ParseResult(
    val program: Program?,
    val error: String?,
)

private fun tryParseProgram(source: String): ParseResult {
    return try {
        val program = parseMiniCompose(source)
        program.findEntryPoint()
        ParseResult(program = program, error = null)
    } catch (e: ParseException) {
        ParseResult(
            program = null,
            error = "Baris ${e.line}, Kolom ${e.column}: ${e.message}",
        )
    } catch (e: Exception) {
        ParseResult(
            program = null,
            error = "Error: ${e.message ?: e::class.simpleName}",
        )
    }
}
