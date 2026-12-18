package com.example.minicompose.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

private const val MAX_RENDER_DEPTH = 32
private const val MAX_LOOP_ITEMS = 200

@Composable
fun RenderMiniCompose(
    program: Program,
    stateStore: MutableMap<String, MutableState<Any?>>,
    onRuntimeError: (String?) -> Unit,
) {
    val interpreter = remember(program, stateStore) {
        Interpreter(
            program = program,
            stateStore = stateStore,
            onRuntimeError = onRuntimeError,
        )
    }

    val entryResult = remember(program) {
        runCatching { program.findEntryPoint() }
    }
    val entryFn = entryResult.getOrNull()
    val entryErr = entryResult.exceptionOrNull()

    if (entryFn == null) {
        val message = entryErr?.message ?: "Fungsi App() atau @Preview tidak ditemukan."
        LaunchedEffect(message) { onRuntimeError(message) }
        return
    }

    val errorHolder = remember { mutableListOf<String>() }
    errorHolder.clear()

    val rootEnv = Environment(null)
    RenderBlock(
        block = entryFn.body,
        env = rootEnv,
        callPath = entryFn.name,
        interpreter = interpreter,
        errors = errorHolder,
        depth = 0,
    )

    val firstError = errorHolder.firstOrNull()
    LaunchedEffect(program, firstError) {
        onRuntimeError(firstError)
    }
}

private inline fun <T> evalSafely(
    errors: MutableList<String>,
    block: () -> T,
): T? {
    return try {
        block()
    } catch (e: RuntimeEvalException) {
        errors.add("Baris ${e.line}, Kolom ${e.column}: ${e.message}")
        null
    } catch (e: Exception) {
        errors.add("Error runtime: ${e.message ?: e::class.simpleName}")
        null
    }
}

@Composable
private fun RenderBlock(
    block: BlockStmt,
    env: Environment,
    callPath: String,
    interpreter: Interpreter,
    errors: MutableList<String>,
    depth: Int,
) {
    if (depth > MAX_RENDER_DEPTH) {
        errors.add("Batas kedalaman komposisi ($MAX_RENDER_DEPTH) terlampaui.")
        return
    }
    for (stmtIndex in block.statements.indices) {
        val stmt = block.statements[stmtIndex]
        RenderStatement(
            stmt = stmt,
            env = env,
            callPath = callPath,
            stmtIndex = stmtIndex,
            interpreter = interpreter,
            errors = errors,
            depth = depth,
        )
    }
}

@Composable
private fun RenderStatement(
    stmt: Stmt,
    env: Environment,
    callPath: String,
    stmtIndex: Int,
    interpreter: Interpreter,
    errors: MutableList<String>,
    depth: Int,
) {
    when (stmt) {
        is VarDeclStmt -> {
            evalSafely(errors) {
                interpreter.declareVariable(stmt, env, callPath)
            }
        }
        is AssignStmt -> {
            evalSafely(errors) {
                interpreter.executeAssign(stmt, env, callPath)
            }
        }
        is ReturnStmt -> Unit
        is BlockStmt -> {
            RenderBlock(stmt, Environment(env), callPath, interpreter, errors, depth + 1)
        }
        is IfStmt -> {
            val cond = evalSafely(errors) {
                Bindings.asBoolean(interpreter.evalExpr(stmt.condition, env, callPath), "if", stmt.condition.pos)
            } ?: return
            if (cond) {
                RenderBlock(stmt.thenBranch, Environment(env), "$callPath/then#$stmtIndex", interpreter, errors, depth + 1)
            } else {
                when (val els = stmt.elseBranch) {
                    is IfStmt -> RenderStatement(els, env, "$callPath/else#$stmtIndex", stmtIndex, interpreter, errors, depth + 1)
                    is BlockStmt -> RenderBlock(els, Environment(env), "$callPath/else#$stmtIndex", interpreter, errors, depth + 1)
                    null -> Unit
                    else -> RenderStatement(els, env, "$callPath/else#$stmtIndex", stmtIndex, interpreter, errors, depth + 1)
                }
            }
        }
        is ForStmt -> {
            val items = evalSafely(errors) {
                val iterable = interpreter.evalExpr(stmt.iterable, env, callPath)
                val list = interpreter.toIterableList(iterable, stmt.iterable.pos)
                if (list.size > MAX_LOOP_ITEMS) {
                    throw RuntimeEvalException(
                        "Loop melebihi batas $MAX_LOOP_ITEMS item.",
                        stmt.pos.line,
                        stmt.pos.column,
                    )
                }
                list
            } ?: return
            for (i in items.indices) {
                key(i) {
                    val loopEnv = Environment(env)
                    loopEnv.defineVal(stmt.varName, items[i])
                    RenderBlock(stmt.body, loopEnv, "$callPath/for#$i", interpreter, errors, depth + 1)
                }
            }
        }
        is ExprStmt -> {
            val expr = stmt.expr
            if (expr is CallExpr && expr.callee is IdentifierExpr) {
                val name = expr.callee.name
                val userFn = interpreter.program.findFunction(name)
                when {
                    Bindings.composableComponents.contains(name) -> {
                        RenderComponent(name, expr, env, callPath, interpreter, errors, depth)
                    }
                    userFn != null && userFn.isComposable -> {
                        val childEnv = Environment(null)
                        val fnCallPath = "$callPath/${userFn.name}#$stmtIndex"
                        val bound = evalSafely(errors) {
                            val args = interpreter.resolveCallArgs(expr, env, callPath)
                            interpreter.bindFunctionParams(userFn, args, childEnv, fnCallPath)
                            true
                        }
                        if (bound == true) {
                            RenderBlock(
                                block = userFn.body,
                                env = childEnv,
                                callPath = fnCallPath,
                                interpreter = interpreter,
                                errors = errors,
                                depth = depth + 1,
                            )
                        }
                    }
                    else -> {
                        evalSafely(errors) { interpreter.evalExpr(expr, env, callPath) }
                    }
                }
            } else {
                evalSafely(errors) { interpreter.evalExpr(expr, env, callPath) }
            }
        }
    }
}

@Composable
private fun RenderClosure(
    closure: Closure?,
    interpreter: Interpreter,
    errors: MutableList<String>,
    depth: Int,
) {
    if (closure == null) return
    val childEnv = Environment(closure.capturedEnv)
    RenderBlock(
        block = closure.lambda.body,
        env = childEnv,
        callPath = "${closure.callPath}/slot",
        interpreter = interpreter,
        errors = errors,
        depth = depth + 1,
    )
}

@Composable
private fun RenderComponent(
    name: String,
    call: CallExpr,
    env: Environment,
    callPath: String,
    interpreter: Interpreter,
    errors: MutableList<String>,
    depth: Int,
) {
    val args = evalSafely(errors) {
        interpreter.resolveCallArgs(call, env, callPath)
    } ?: return
    val pos = call.pos

    when (name) {
        "Text" -> {
            val props = evalSafely(errors) {
                val text = interpreter.formatValue(args.get(0, "text") ?: "")
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val color = args.named["color"]?.let { Bindings.asColor(it, "color", pos) } ?: Color.Unspecified
                val fontSize = args.named["fontSize"]?.let { Bindings.asSp(it, "fontSize", pos) } ?: TextUnit.Unspecified
                val fontWeight = args.named["fontWeight"]?.let { Bindings.asFontWeight(it, "fontWeight", pos) }
                val textAlign = args.named["textAlign"]?.let { Bindings.asTextAlign(it, "textAlign", pos) }
                val maxLines = args.named["maxLines"]?.let { Bindings.asInt(it, "maxLines", pos) } ?: Int.MAX_VALUE
                TextProps(text, modifier, color, fontSize, fontWeight, textAlign, maxLines)
            } ?: return
            Text(
                text = props.text,
                modifier = props.modifier,
                color = props.color,
                fontSize = props.fontSize,
                fontWeight = props.fontWeight,
                textAlign = props.textAlign,
                maxLines = props.maxLines,
            )
        }

        "Button" -> {
            val props = evalSafely(errors) {
                val onClick = (args.named["onClick"] ?: args.positional.getOrNull(0)) as? Closure
                    ?: throw RuntimeEvalException("Button membutuhkan parameter onClick = { ... }.", pos.line, pos.column)
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                val shape = args.named["shape"]?.let { Bindings.asShape(it, "shape", pos) }
                ButtonProps(onClick, modifier, enabled, shape)
            } ?: return
            Button(
                onClick = { interpreter.invokeCallbackSafe(props.onClick) },
                modifier = props.modifier,
                enabled = props.enabled,
                shape = props.shape ?: androidx.compose.material3.ButtonDefaults.shape,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "OutlinedButton" -> {
            val props = evalSafely(errors) {
                val onClick = (args.named["onClick"] ?: args.positional.getOrNull(0)) as? Closure
                    ?: throw RuntimeEvalException("OutlinedButton membutuhkan parameter onClick = { ... }.", pos.line, pos.column)
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                val shape = args.named["shape"]?.let { Bindings.asShape(it, "shape", pos) }
                ButtonProps(onClick, modifier, enabled, shape)
            } ?: return
            OutlinedButton(
                onClick = { interpreter.invokeCallbackSafe(props.onClick) },
                modifier = props.modifier,
                enabled = props.enabled,
                shape = props.shape ?: androidx.compose.material3.ButtonDefaults.outlinedShape,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "TextButton" -> {
            val props = evalSafely(errors) {
                val onClick = (args.named["onClick"] ?: args.positional.getOrNull(0)) as? Closure
                    ?: throw RuntimeEvalException("TextButton membutuhkan parameter onClick = { ... }.", pos.line, pos.column)
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                val shape = args.named["shape"]?.let { Bindings.asShape(it, "shape", pos) }
                ButtonProps(onClick, modifier, enabled, shape)
            } ?: return
            TextButton(
                onClick = { interpreter.invokeCallbackSafe(props.onClick) },
                modifier = props.modifier,
                enabled = props.enabled,
                shape = props.shape ?: androidx.compose.material3.ButtonDefaults.textShape,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "Column" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val verticalArrangement = args.named["verticalArrangement"]?.let {
                    Bindings.toVerticalArrangement(it, pos)
                } ?: Arrangement.Top
                val horizontalAlignment = args.named["horizontalAlignment"]?.let {
                    Bindings.toHorizontalAlignment(it, pos)
                } ?: Alignment.Start
                ColumnProps(modifier, verticalArrangement, horizontalAlignment)
            } ?: return
            Column(
                modifier = props.modifier,
                verticalArrangement = props.verticalArrangement,
                horizontalAlignment = props.horizontalAlignment,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "Row" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val horizontalArrangement = args.named["horizontalArrangement"]?.let {
                    Bindings.toHorizontalArrangement(it, pos)
                } ?: Arrangement.Start
                val verticalAlignment = args.named["verticalAlignment"]?.let {
                    Bindings.toVerticalAlignment(it, pos)
                } ?: Alignment.Top
                RowProps(modifier, horizontalArrangement, verticalAlignment)
            } ?: return
            Row(
                modifier = props.modifier,
                horizontalArrangement = props.horizontalArrangement,
                verticalAlignment = props.verticalAlignment,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "Box" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val contentAlignment = args.named["contentAlignment"]?.let {
                    Bindings.toBoxAlignment(it, pos)
                } ?: Alignment.TopStart
                BoxProps(modifier, contentAlignment)
            } ?: return
            Box(
                modifier = props.modifier,
                contentAlignment = props.contentAlignment,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "Spacer" -> {
            val modifier = evalSafely(errors) {
                Bindings.asModifier(args.get(0, "modifier"), pos)
            } ?: return
            Spacer(modifier = modifier)
        }

        "Card" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val shape = args.named["shape"]?.let { Bindings.asShape(it, "shape", pos) }
                Pair(modifier, shape)
            } ?: return
            Card(
                modifier = props.first,
                shape = props.second ?: androidx.compose.material3.CardDefaults.shape,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "Surface" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val shape = args.named["shape"]?.let { Bindings.asShape(it, "shape", pos) }
                val color = args.named["color"]?.let { Bindings.asColor(it, "color", pos) }
                val contentColor = args.named["contentColor"]?.let { Bindings.asColor(it, "contentColor", pos) }
                SurfaceProps(modifier, shape, color, contentColor)
            } ?: return
            val resolvedColor = props.color ?: MaterialTheme.colorScheme.surface
            val resolvedContentColor = props.contentColor ?: LocalContentColor.current
            Surface(
                modifier = props.modifier,
                shape = props.shape ?: androidx.compose.ui.graphics.RectangleShape,
                color = resolvedColor,
                contentColor = if (props.contentColor != null) resolvedContentColor else MaterialTheme.colorScheme.onSurface,
            ) {
                RenderClosure(args.trailingLambda, interpreter, errors, depth)
            }
        }

        "OutlinedTextField" -> {
            val props = evalSafely(errors) {
                val value = interpreter.formatValue(args.get(0, "value") ?: "")
                val onValueChange = (args.named["onValueChange"] ?: args.positional.getOrNull(1)) as? Closure
                    ?: throw RuntimeEvalException("OutlinedTextField membutuhkan onValueChange = { ... }.", pos.line, pos.column)
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val label = args.named["label"] as? Closure
                val placeholder = args.named["placeholder"] as? Closure
                val singleLine = args.named["singleLine"]?.let { Bindings.asBoolean(it, "singleLine", pos) } ?: false
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                TextFieldProps(value, onValueChange, modifier, label, placeholder, singleLine, enabled)
            } ?: return
            OutlinedTextField(
                value = props.value,
                onValueChange = { interpreter.invokeCallbackSafe(props.onValueChange, listOf(it)) },
                modifier = props.modifier,
                enabled = props.enabled,
                singleLine = props.singleLine,
                label = props.label?.let { lbl ->
                    { RenderClosure(lbl, interpreter, errors, depth) }
                },
                placeholder = props.placeholder?.let { ph ->
                    { RenderClosure(ph, interpreter, errors, depth) }
                },
            )
        }

        "TextField" -> {
            val props = evalSafely(errors) {
                val value = interpreter.formatValue(args.get(0, "value") ?: "")
                val onValueChange = (args.named["onValueChange"] ?: args.positional.getOrNull(1)) as? Closure
                    ?: throw RuntimeEvalException("TextField membutuhkan onValueChange = { ... }.", pos.line, pos.column)
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val label = args.named["label"] as? Closure
                val placeholder = args.named["placeholder"] as? Closure
                val singleLine = args.named["singleLine"]?.let { Bindings.asBoolean(it, "singleLine", pos) } ?: false
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                TextFieldProps(value, onValueChange, modifier, label, placeholder, singleLine, enabled)
            } ?: return
            TextField(
                value = props.value,
                onValueChange = { interpreter.invokeCallbackSafe(props.onValueChange, listOf(it)) },
                modifier = props.modifier,
                enabled = props.enabled,
                singleLine = props.singleLine,
                label = props.label?.let { lbl ->
                    { RenderClosure(lbl, interpreter, errors, depth) }
                },
                placeholder = props.placeholder?.let { ph ->
                    { RenderClosure(ph, interpreter, errors, depth) }
                },
            )
        }

        "Checkbox" -> {
            val props = evalSafely(errors) {
                val checked = Bindings.asBoolean(args.get(0, "checked"), "checked", pos)
                val onCheckedChange = (args.named["onCheckedChange"] ?: args.positional.getOrNull(1)) as? Closure
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                ToggleProps(checked, onCheckedChange, modifier, enabled)
            } ?: return
            Checkbox(
                checked = props.checked,
                onCheckedChange = props.onCheckedChange?.let { cb ->
                    { newVal -> interpreter.invokeCallbackSafe(cb, listOf(newVal)) }
                },
                modifier = props.modifier,
                enabled = props.enabled,
            )
        }

        "Switch" -> {
            val props = evalSafely(errors) {
                val checked = Bindings.asBoolean(args.get(0, "checked"), "checked", pos)
                val onCheckedChange = (args.named["onCheckedChange"] ?: args.positional.getOrNull(1)) as? Closure
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                ToggleProps(checked, onCheckedChange, modifier, enabled)
            } ?: return
            Switch(
                checked = props.checked,
                onCheckedChange = props.onCheckedChange?.let { cb ->
                    { newVal -> interpreter.invokeCallbackSafe(cb, listOf(newVal)) }
                },
                modifier = props.modifier,
                enabled = props.enabled,
            )
        }

        "RadioButton" -> {
            val props = evalSafely(errors) {
                val selected = Bindings.asBoolean(args.get(0, "selected"), "selected", pos)
                val onClick = (args.named["onClick"] ?: args.positional.getOrNull(1)) as? Closure
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                ToggleProps(selected, onClick, modifier, enabled)
            } ?: return
            RadioButton(
                selected = props.checked,
                onClick = props.onCheckedChange?.let { cb ->
                    { interpreter.invokeCallbackSafe(cb) }
                },
                modifier = props.modifier,
                enabled = props.enabled,
            )
        }

        "Slider" -> {
            val props = evalSafely(errors) {
                val value = Bindings.asFloat(args.get(0, "value"), "value", pos)
                val onValueChange = (args.named["onValueChange"] ?: args.positional.getOrNull(1)) as? Closure
                    ?: throw RuntimeEvalException("Slider membutuhkan onValueChange = { ... }.", pos.line, pos.column)
                val valueRange = args.named["valueRange"]?.let {
                    Bindings.asFloatRange(it, "valueRange", pos)
                } ?: 0f..1f
                val modifier = Bindings.asModifier(args.named["modifier"], pos)
                val enabled = args.named["enabled"]?.let { Bindings.asBoolean(it, "enabled", pos) } ?: true
                val steps = args.named["steps"]?.let { Bindings.asInt(it, "steps", pos) } ?: 0
                SliderProps(value.coerceIn(valueRange.start, valueRange.endInclusive), onValueChange, valueRange, modifier, enabled, steps)
            } ?: return
            Slider(
                value = props.value,
                onValueChange = { newVal -> interpreter.invokeCallbackSafe(props.onValueChange, listOf(newVal)) },
                modifier = props.modifier,
                enabled = props.enabled,
                valueRange = props.valueRange,
                steps = props.steps,
            )
        }

        "HorizontalDivider" -> {
            val props = evalSafely(errors) {
                val modifier = Bindings.asModifier(args.named["modifier"] ?: args.positional.getOrNull(0), pos)
                val thickness = args.named["thickness"]?.let { Bindings.asDp(it, "thickness", pos) } ?: 1.dp
                val color = args.named["color"]?.let { Bindings.asColor(it, "color", pos) }
                Triple(modifier, thickness, color)
            } ?: return
            HorizontalDivider(
                modifier = props.first,
                thickness = props.second,
                color = props.third ?: MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

private data class TextProps(
    val text: String,
    val modifier: Modifier,
    val color: Color,
    val fontSize: TextUnit,
    val fontWeight: FontWeight?,
    val textAlign: TextAlign?,
    val maxLines: Int,
)

private data class ButtonProps(
    val onClick: Closure,
    val modifier: Modifier,
    val enabled: Boolean,
    val shape: androidx.compose.ui.graphics.Shape?,
)

private data class ColumnProps(
    val modifier: Modifier,
    val verticalArrangement: Arrangement.Vertical,
    val horizontalAlignment: Alignment.Horizontal,
)

private data class RowProps(
    val modifier: Modifier,
    val horizontalArrangement: Arrangement.Horizontal,
    val verticalAlignment: Alignment.Vertical,
)

private data class BoxProps(
    val modifier: Modifier,
    val contentAlignment: Alignment,
)

private data class SurfaceProps(
    val modifier: Modifier,
    val shape: androidx.compose.ui.graphics.Shape?,
    val color: Color?,
    val contentColor: Color?,
)

private data class TextFieldProps(
    val value: String,
    val onValueChange: Closure,
    val modifier: Modifier,
    val label: Closure?,
    val placeholder: Closure?,
    val singleLine: Boolean,
    val enabled: Boolean,
)

private data class ToggleProps(
    val checked: Boolean,
    val onCheckedChange: Closure?,
    val modifier: Modifier,
    val enabled: Boolean,
)

private data class SliderProps(
    val value: Float,
    val onValueChange: Closure,
    val valueRange: ClosedFloatingPointRange<Float>,
    val modifier: Modifier,
    val enabled: Boolean,
    val steps: Int,
)
