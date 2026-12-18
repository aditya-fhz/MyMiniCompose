package com.example.minicompose.engine

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class StateCell(
    val key: String,
    val state: MutableState<Any?>,
)

class Closure(
    val lambda: LambdaExpr,
    val capturedEnv: Environment,
    val callPath: String,
)

sealed class Binding {
    data class ValBinding(val value: Any?) : Binding()
    data class VarBinding(var value: Any?) : Binding()
    data class DelegatedBinding(val state: MutableState<Any?>) : Binding()
}

class Environment(val parent: Environment? = null) {
    private val bindings = mutableMapOf<String, Binding>()

    fun defineVal(name: String, value: Any?) {
        bindings[name] = Binding.ValBinding(value)
    }

    fun defineVar(name: String, value: Any?) {
        bindings[name] = Binding.VarBinding(value)
    }

    fun defineDelegated(name: String, state: MutableState<Any?>) {
        bindings[name] = Binding.DelegatedBinding(state)
    }

    fun get(name: String, pos: SourcePos): Any? {
        val binding = bindings[name]
        if (binding != null) {
            return when (binding) {
                is Binding.ValBinding -> binding.value
                is Binding.VarBinding -> binding.value
                is Binding.DelegatedBinding -> binding.state.value
            }
        }
        return parent?.get(name, pos)
            ?: throw RuntimeEvalException("Variabel '$name' tidak ditemukan.", pos.line, pos.column)
    }

    fun set(name: String, value: Any?, pos: SourcePos) {
        val binding = bindings[name]
        if (binding != null) {
            when (binding) {
                is Binding.ValBinding -> throw RuntimeEvalException(
                    "Variabel 'val $name' tidak dapat diubah nilainya.",
                    pos.line,
                    pos.column,
                )
                is Binding.VarBinding -> binding.value = value
                is Binding.DelegatedBinding -> binding.state.value = value
            }
            return
        }
        if (parent != null) {
            parent.set(name, value, pos)
        } else {
            throw RuntimeEvalException("Variabel '$name' tidak ditemukan.", pos.line, pos.column)
        }
    }

    fun hasLocalOrAncestor(name: String): Boolean =
        bindings.containsKey(name) || (parent?.hasLocalOrAncestor(name) == true)
}

private class ReturnSignal(val value: Any?) : RuntimeException(null, null, false, false)

class Interpreter(
    val program: Program,
    val stateStore: MutableMap<String, MutableState<Any?>>,
    val onRuntimeError: (String?) -> Unit,
) {
    private var callDepth = 0
    private val maxCallDepth = 32
    private val maxLoopIterations = 200

    fun declareVariable(
        stmt: VarDeclStmt,
        env: Environment,
        callPath: String,
    ) {
        val initExpr = stmt.initializer
        val isRememberCall = isRememberCallExpr(initExpr)
        if (stmt.isDelegated) {
            val stateKey = "$callPath::${stmt.name}"
            val state = if (isRememberCall) {
                resolveRememberedMutableState(initExpr as CallExpr, stateKey, env, callPath)
            } else {
                val evaluated = evalExpr(initExpr, env, callPath)
                when (evaluated) {
                    is StateCell -> evaluated.state
                    else -> throw RuntimeEvalException(
                        "Delegasi 'by' membutuhkan remember { mutableStateOf(...) }.",
                        stmt.pos.line,
                        stmt.pos.column,
                    )
                }
            }
            env.defineDelegated(stmt.name, state)
        } else {
            val value = if (isRememberCall) {
                val stateKey = "$callPath::${stmt.name}"
                resolveRememberedValue(initExpr as CallExpr, stateKey, env, callPath)
            } else {
                evalExpr(initExpr, env, callPath)
            }
            if (stmt.isMutable) {
                env.defineVar(stmt.name, value)
            } else {
                env.defineVal(stmt.name, value)
            }
        }
    }

    private fun isRememberCallExpr(expr: Expr): Boolean =
        expr is CallExpr && expr.callee is IdentifierExpr && expr.callee.name == "remember"

    private fun resolveRememberedMutableState(
        callExpr: CallExpr,
        stateKey: String,
        env: Environment,
        callPath: String,
    ): MutableState<Any?> {
        val lambda = callExpr.trailingLambda
            ?: throw RuntimeEvalException("remember membutuhkan lambda, contoh: remember { mutableStateOf(0) }.", callExpr.pos.line, callExpr.pos.column)

        val existing = stateStore[stateKey]
        if (existing != null) {
            // Check compatibility against the declared initial expression so type edits don't crash
            val freshInit = evalRememberInitializer(lambda, env, callPath)
            val freshValue = if (freshInit is StateCell) freshInit.state.value else freshInit
            if (areCompatibleStateValues(existing.value, freshValue)) {
                return existing
            }
            existing.value = freshValue
            return existing
        }

        val evaluated = evalRememberInitializer(lambda, env, callPath)
        val newState = when (evaluated) {
            is StateCell -> evaluated.state
            else -> mutableStateOf(evaluated)
        }
        stateStore[stateKey] = newState
        return newState
    }

    private fun resolveRememberedValue(
        callExpr: CallExpr,
        stateKey: String,
        env: Environment,
        callPath: String,
    ): Any? {
        val lambda = callExpr.trailingLambda
            ?: throw RuntimeEvalException("remember membutuhkan lambda.", callExpr.pos.line, callExpr.pos.column)

        val evaluated = evalRememberInitializer(lambda, env, callPath)
        val existing = stateStore[stateKey]
        if (evaluated is StateCell) {
            if (existing != null && areCompatibleStateValues(existing.value, evaluated.state.value)) {
                return StateCell(stateKey, existing)
            }
            if (existing != null) {
                existing.value = evaluated.state.value
                return StateCell(stateKey, existing)
            }
            stateStore[stateKey] = evaluated.state
            return StateCell(stateKey, evaluated.state)
        } else {
            if (existing != null && areCompatibleStateValues(existing.value, evaluated)) {
                return existing.value
            }
            val newState = mutableStateOf(evaluated)
            stateStore[stateKey] = newState
            return evaluated
        }
    }

    private fun evalRememberInitializer(
        lambda: LambdaExpr,
        env: Environment,
        callPath: String,
    ): Any? {
        val child = Environment(env)
        return evalBlock(lambda.body, child, "$callPath/remember")
    }

    private fun areCompatibleStateValues(existing: Any?, fresh: Any?): Boolean {
        if (existing == null || fresh == null) return true
        return when {
            existing is String && fresh is String -> true
            existing is Boolean && fresh is Boolean -> true
            (existing is Int || existing is Long) && (fresh is Int || fresh is Long) -> true
            (existing is Float || existing is Double) && (fresh is Float || fresh is Double) -> true
            existing is Number && fresh is Number -> existing::class == fresh::class
            existing is List<*> && fresh is List<*> -> true
            else -> existing::class == fresh::class
        }
    }

    fun executeActionStatement(stmt: Stmt, env: Environment, callPath: String) {
        when (stmt) {
            is VarDeclStmt -> declareVariable(stmt, env, callPath)
            is AssignStmt -> executeAssign(stmt, env, callPath)
            is IfStmt -> {
                val cond = Bindings.asBoolean(evalExpr(stmt.condition, env, callPath), "if", stmt.condition.pos)
                if (cond) {
                    evalBlock(stmt.thenBranch, Environment(env), callPath)
                } else when (val els = stmt.elseBranch) {
                    is IfStmt -> executeActionStatement(els, env, callPath)
                    is BlockStmt -> evalBlock(els, Environment(env), callPath)
                    null -> Unit
                    else -> executeActionStatement(els, env, callPath)
                }
            }
            is ForStmt -> {
                val iterable = evalExpr(stmt.iterable, env, callPath)
                val items = toIterableList(iterable, stmt.iterable.pos)
                if (items.size > maxLoopIterations) {
                    throw RuntimeEvalException("Loop melebihi batas $maxLoopIterations iterasi.", stmt.pos.line, stmt.pos.column)
                }
                items.forEachIndexed { idx, item ->
                    val loopEnv = Environment(env)
                    loopEnv.defineVal(stmt.varName, item)
                    evalBlock(stmt.body, loopEnv, "$callPath/for#$idx")
                }
            }
            is ReturnStmt -> {
                val value = stmt.value?.let { evalExpr(it, env, callPath) }
                throw ReturnSignal(value)
            }
            is BlockStmt -> evalBlock(stmt, Environment(env), callPath)
            is ExprStmt -> evalExpr(stmt.expr, env, callPath)
        }
    }

    fun executeAssign(stmt: AssignStmt, env: Environment, callPath: String) {
        val newValueRaw = evalExpr(stmt.value, env, callPath)
        when (val target = stmt.target) {
            is IdentifierExpr -> {
                val finalValue = when (stmt.op) {
                    AssignOp.ASSIGN -> newValueRaw
                    AssignOp.PLUS_ASSIGN -> evalBinary("+", env.get(target.name, target.pos), newValueRaw, stmt.pos)
                    AssignOp.MINUS_ASSIGN -> evalBinary("-", env.get(target.name, target.pos), newValueRaw, stmt.pos)
                }
                env.set(target.name, finalValue, target.pos)
            }
            is MemberAccessExpr -> {
                val owner = evalExpr(target.target, env, callPath)
                if (owner is StateCell && target.member == "value") {
                    val finalValue = when (stmt.op) {
                        AssignOp.ASSIGN -> newValueRaw
                        AssignOp.PLUS_ASSIGN -> evalBinary("+", owner.state.value, newValueRaw, stmt.pos)
                        AssignOp.MINUS_ASSIGN -> evalBinary("-", owner.state.value, newValueRaw, stmt.pos)
                    }
                    owner.state.value = finalValue
                } else {
                    throw RuntimeEvalException(
                        "Properti '${target.member}' tidak dapat diubah.",
                        target.pos.line,
                        target.pos.column,
                    )
                }
            }
            else -> throw RuntimeEvalException("Target assignment tidak valid.", stmt.pos.line, stmt.pos.column)
        }
    }

    fun evalBlock(block: BlockStmt, env: Environment, callPath: String): Any? {
        var last: Any? = Unit
        for (stmt in block.statements) {
            last = when (stmt) {
                is ExprStmt -> evalExpr(stmt.expr, env, callPath)
                else -> {
                    executeActionStatement(stmt, env, callPath)
                    Unit
                }
            }
        }
        return last
    }

    fun invokeClosure(closure: Closure, args: List<Any?>): Any? {
        val child = Environment(closure.capturedEnv)
        val params = closure.lambda.params
        if (params.isEmpty() && args.size == 1) {
            child.defineVal("it", args[0])
        } else {
            params.forEachIndexed { idx, name ->
                child.defineVal(name, args.getOrNull(idx))
            }
        }
        return try {
            evalBlock(closure.lambda.body, child, closure.callPath)
        } catch (ret: ReturnSignal) {
            ret.value
        }
    }

    fun invokeCallbackSafe(closure: Closure, args: List<Any?> = emptyList()) {
        try {
            invokeClosure(closure, args)
        } catch (e: RuntimeEvalException) {
            onRuntimeError(e.message?.let { "Baris ${e.line}, Kolom ${e.column}: $it" } ?: e.toString())
        } catch (e: Exception) {
            onRuntimeError("Error runtime: ${e.message ?: e::class.simpleName}")
        }
    }

    fun resolveCallArgs(call: CallExpr, env: Environment, callPath: String): ResolvedArgs {
        val positional = mutableListOf<Any?>()
        val named = mutableMapOf<String, Any?>()
        for (arg in call.args) {
            val value = evalExpr(arg.value, env, callPath)
            if (arg.name != null) {
                named[arg.name] = value
            } else {
                positional.add(value)
            }
        }
        val trailing = call.trailingLambda?.let { Closure(it, env, callPath) }
        return ResolvedArgs(positional, named, trailing)
    }

    fun evalExpr(expr: Expr, env: Environment, callPath: String): Any? = when (expr) {
        is LiteralExpr -> expr.value
        is StringTemplateExpr -> buildString {
            for (part in expr.parts) {
                when (part) {
                    is StringPart.Literal -> append(part.text)
                    is StringPart.Expression -> {
                        val v = evalExpr(part.expr, env, callPath)
                        append(formatValue(v))
                    }
                }
            }
        }
        is IdentifierExpr -> {
            if (env.hasLocalOrAncestor(expr.name)) {
                env.get(expr.name, expr.pos)
            } else {
                Bindings.resolveTopLevelNamespace(expr.name)
                    ?: throw RuntimeEvalException("Simbol '${expr.name}' tidak ditemukan.", expr.pos.line, expr.pos.column)
            }
        }
        is MemberAccessExpr -> evalMemberAccess(expr, env, callPath)
        is CallExpr -> evalCall(expr, env, callPath)
        is LambdaExpr -> Closure(expr, env, callPath)
        is UnaryExpr -> evalUnary(expr, env, callPath)
        is PostfixExpr -> evalPostfix(expr, env, callPath)
        is BinaryExpr -> evalBinaryExpr(expr, env, callPath)
        is IfExpr -> {
            val cond = Bindings.asBoolean(evalExpr(expr.condition, env, callPath), "if", expr.condition.pos)
            if (cond) evalExpr(expr.thenBranch, env, callPath) else evalExpr(expr.elseBranch, env, callPath)
        }
        is IndexExpr -> evalIndex(expr, env, callPath)
    }

    private fun evalMemberAccess(expr: MemberAccessExpr, env: Environment, callPath: String): Any? {
        val target = evalExpr(expr.target, env, callPath)
        return when (target) {
            is ColorNamespace, is FontWeightNamespace, is TextAlignNamespace,
            is AlignmentNamespace, is ArrangementNamespace -> Bindings.resolveMember(target, expr.member, expr.pos)
            is StateCell -> if (expr.member == "value") target.state.value else throw RuntimeEvalException(
                "Properti '${expr.member}' tidak ada pada MutableState.",
                expr.pos.line,
                expr.pos.column,
            )
            is Int -> when (expr.member) {
                "dp" -> target.dp
                "sp" -> target.sp
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk Int.", expr.pos.line, expr.pos.column)
            }
            is Long -> when (expr.member) {
                "dp" -> target.toFloat().dp
                "sp" -> target.toFloat().sp
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk Long.", expr.pos.line, expr.pos.column)
            }
            is Float -> when (expr.member) {
                "dp" -> target.dp
                "sp" -> target.sp
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk Float.", expr.pos.line, expr.pos.column)
            }
            is Double -> when (expr.member) {
                "dp" -> target.toFloat().dp
                "sp" -> target.toFloat().sp
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk Double.", expr.pos.line, expr.pos.column)
            }
            is String -> when (expr.member) {
                "length" -> target.length
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk String.", expr.pos.line, expr.pos.column)
            }
            is List<*> -> when (expr.member) {
                "size" -> target.size
                else -> throw RuntimeEvalException("Properti '.${expr.member}' tidak didukung untuk List.", expr.pos.line, expr.pos.column)
            }
            else -> throw RuntimeEvalException(
                "Tidak dapat mengakses properti '.${expr.member}' pada ${target?.let { it::class.simpleName } ?: "null"}.",
                expr.pos.line,
                expr.pos.column,
            )
        }
    }

    private fun evalCall(call: CallExpr, env: Environment, callPath: String): Any? {
        val callee = call.callee
        if (callee is IdentifierExpr) {
            val name = callee.name
            val resolved = resolveCallArgs(call, env, callPath)
            return when (name) {
                "listOf" -> resolved.positional.toList()
                "mutableStateOf" -> StateCell(callPath, mutableStateOf(resolved.get(0, "value")))
                "remember" -> {
                    val lambda = call.trailingLambda
                        ?: throw RuntimeEvalException("remember membutuhkan lambda.", call.pos.line, call.pos.column)
                    evalRememberInitializer(lambda, env, callPath)
                }
                "Color" -> Bindings.callColorConstructor(resolved, call.pos)
                "RoundedCornerShape" -> Bindings.callRoundedCornerShape(resolved, call.pos)
                else -> {
                    val fn = program.findFunction(name)
                    if (fn != null && !fn.isComposable) {
                        invokeHelperFunction(fn, resolved, call.pos, callPath)
                    } else if (Bindings.composableComponents.contains(name) || (fn != null && fn.isComposable)) {
                        throw RuntimeEvalException(
                            "Komponen @Composable '$name' hanya dapat dipanggil di dalam konteks composable.",
                            call.pos.line,
                            call.pos.column,
                        )
                    } else {
                        throw RuntimeEvalException("Fungsi '$name()' tidak ditemukan.", call.pos.line, call.pos.column)
                    }
                }
            }
        }

        if (callee is MemberAccessExpr) {
            val target = evalExpr(callee.target, env, callPath)
            val resolved = resolveCallArgs(call, env, callPath)
            val method = callee.member

            return when (target) {
                is ModifierRoot -> Bindings.applyModifier(Modifier, method, resolved, call.pos) { invokeCallbackSafe(it) }
                is Modifier -> Bindings.applyModifier(target, method, resolved, call.pos) { invokeCallbackSafe(it) }
                is ArrangementNamespace -> Bindings.callArrangementMethod(method, resolved, call.pos)
                is String -> evalStringMethod(target, method, call.pos)
                is Float -> evalNumberMethod(target, method, call.pos)
                is Double -> evalNumberMethod(target, method, call.pos)
                is Int -> evalNumberMethod(target, method, call.pos)
                is Long -> evalNumberMethod(target, method, call.pos)
                is Boolean -> evalBooleanMethod(target, method, call.pos)
                is List<*> -> evalListMethod(target, method, resolved, call.pos)
                else -> {
                    if (method == "toString") {
                        formatValue(target)
                    } else {
                        throw RuntimeEvalException(
                            "Method '$method()' tidak didukung untuk ${target?.let { it::class.simpleName } ?: "null"}.",
                            call.pos.line,
                            call.pos.column,
                        )
                    }
                }
            }
        }

        throw RuntimeEvalException("Target pemanggilan fungsi tidak valid.", call.pos.line, call.pos.column)
    }

    private fun invokeHelperFunction(
        fn: FunctionDecl,
        args: ResolvedArgs,
        pos: SourcePos,
        callPath: String,
    ): Any? {
        if (callDepth >= maxCallDepth) {
            throw RuntimeEvalException("Batas kedalaman rekursi tercapai saat memanggil '${fn.name}'.", pos.line, pos.column)
        }
        callDepth++
        return try {
            val fnEnv = Environment(null)
            bindFunctionParams(fn, args, fnEnv, "$callPath/${fn.name}")
            try {
                evalBlock(fn.body, fnEnv, "$callPath/${fn.name}")
            } catch (ret: ReturnSignal) {
                ret.value
            }
        } finally {
            callDepth--
        }
    }

    fun bindFunctionParams(
        fn: FunctionDecl,
        args: ResolvedArgs,
        targetEnv: Environment,
        callPath: String,
    ) {
        fn.params.forEachIndexed { idx, param ->
            val provided = if (args.named.containsKey(param.name)) {
                args.named[param.name]
            } else if (idx < args.positional.size) {
                args.positional[idx]
            } else if (idx == fn.params.lastIndex && args.trailingLambda != null) {
                args.trailingLambda
            } else if (param.defaultValue != null) {
                evalExpr(param.defaultValue, targetEnv, callPath)
            } else {
                throw RuntimeEvalException(
                    "Argumen '${param.name}' wajib diisi untuk fungsi '${fn.name}'.",
                    param.pos.line,
                    param.pos.column,
                )
            }
            targetEnv.defineVal(param.name, provided)
        }
    }

    private fun evalStringMethod(target: String, method: String, pos: SourcePos): Any = when (method) {
        "isEmpty" -> target.isEmpty()
        "isNotEmpty" -> target.isNotEmpty()
        "uppercase" -> target.uppercase()
        "lowercase" -> target.lowercase()
        "toString" -> target
        "trim" -> target.trim()
        else -> throw RuntimeEvalException("Method String.$method() tidak didukung.", pos.line, pos.column)
    }

    private fun evalNumberMethod(target: Number, method: String, pos: SourcePos): Any = when (method) {
        "toInt" -> target.toInt()
        "toFloat" -> target.toFloat()
        "toDouble" -> target.toDouble()
        "toLong" -> target.toLong()
        "toString" -> target.toString()
        else -> throw RuntimeEvalException("Method angka '.$method()' tidak didukung.", pos.line, pos.column)
    }

    private fun evalBooleanMethod(target: Boolean, method: String, pos: SourcePos): Any = when (method) {
        "toString" -> target.toString()
        else -> throw RuntimeEvalException("Method Boolean.$method() tidak didukung.", pos.line, pos.column)
    }

    private fun evalListMethod(target: List<*>, method: String, args: ResolvedArgs, pos: SourcePos): Any? = when (method) {
        "isEmpty" -> target.isEmpty()
        "isNotEmpty" -> target.isNotEmpty()
        "toString" -> target.toString()
        "get" -> {
            val idx = Bindings.asInt(args.get(0, "index"), "index", pos)
            if (idx !in target.indices) throw RuntimeEvalException("Indeks $idx di luar batas list (size=${target.size}).", pos.line, pos.column)
            target[idx]
        }
        else -> throw RuntimeEvalException("Method List.$method() tidak didukung.", pos.line, pos.column)
    }

    private fun evalUnary(expr: UnaryExpr, env: Environment, callPath: String): Any? {
        return when (expr.op) {
            "!" -> !Bindings.asBoolean(evalExpr(expr.operand, env, callPath), "!", expr.pos)
            "-" -> {
                when (val v = evalExpr(expr.operand, env, callPath)) {
                    is Int -> -v
                    is Long -> -v
                    is Float -> -v
                    is Double -> -v
                    else -> throw RuntimeEvalException("Operator '-' membutuhkan angka.", expr.pos.line, expr.pos.column)
                }
            }
            "+" -> {
                when (val v = evalExpr(expr.operand, env, callPath)) {
                    is Number -> v
                    else -> throw RuntimeEvalException("Operator '+' membutuhkan angka.", expr.pos.line, expr.pos.column)
                }
            }
            "++", "--" -> evalIncDec(expr.operand, isIncrement = expr.op == "++", isPrefix = true, env, callPath, expr.pos)
            else -> throw RuntimeEvalException("Operator unary '${expr.op}' tidak didukung.", expr.pos.line, expr.pos.column)
        }
    }

    private fun evalPostfix(expr: PostfixExpr, env: Environment, callPath: String): Any? =
        evalIncDec(expr.operand, isIncrement = expr.op == "++", isPrefix = false, env, callPath, expr.pos)

    private fun evalIncDec(
        target: Expr,
        isIncrement: Boolean,
        isPrefix: Boolean,
        env: Environment,
        callPath: String,
        pos: SourcePos,
    ): Any {
        val delta = if (isIncrement) 1 else -1
        return when (target) {
            is IdentifierExpr -> {
                val current = env.get(target.name, target.pos)
                val updated = addDelta(current, delta, pos)
                env.set(target.name, updated, target.pos)
                if (isPrefix) updated else current as Any
            }
            is MemberAccessExpr -> {
                val owner = evalExpr(target.target, env, callPath)
                if (owner is StateCell && target.member == "value") {
                    val current = owner.state.value
                    val updated = addDelta(current, delta, pos)
                    owner.state.value = updated
                    if (isPrefix) updated else current as Any
                } else {
                    throw RuntimeEvalException("Target ++/-- tidak valid.", pos.line, pos.column)
                }
            }
            else -> throw RuntimeEvalException("Operator ++/-- hanya berlaku untuk variabel.", pos.line, pos.column)
        }
    }

    private fun addDelta(value: Any?, delta: Int, pos: SourcePos): Any = when (value) {
        is Int -> value + delta
        is Long -> value + delta.toLong()
        is Float -> value + delta.toFloat()
        is Double -> value + delta.toDouble()
        else -> throw RuntimeEvalException("Operator ++/-- membutuhkan variabel angka.", pos.line, pos.column)
    }

    private fun evalBinaryExpr(expr: BinaryExpr, env: Environment, callPath: String): Any? {
        if (expr.op == "&&") {
            val left = Bindings.asBoolean(evalExpr(expr.left, env, callPath), "&&", expr.left.pos)
            return if (!left) false else Bindings.asBoolean(evalExpr(expr.right, env, callPath), "&&", expr.right.pos)
        }
        if (expr.op == "||") {
            val left = Bindings.asBoolean(evalExpr(expr.left, env, callPath), "||", expr.left.pos)
            return if (left) true else Bindings.asBoolean(evalExpr(expr.right, env, callPath), "||", expr.right.pos)
        }
        val left = evalExpr(expr.left, env, callPath)
        val right = evalExpr(expr.right, env, callPath)
        return evalBinary(expr.op, left, right, expr.pos)
    }

    private fun evalBinary(op: String, left: Any?, right: Any?, pos: SourcePos): Any {
        return when (op) {
            "+" -> {
                if (left is String || right is String) {
                    formatValue(left) + formatValue(right)
                } else {
                    numericOp(left, right, pos,
                        intOp = { a, b -> a + b },
                        longOp = { a, b -> a + b },
                        floatOp = { a, b -> a + b },
                        doubleOp = { a, b -> a + b },
                    )
                }
            }
            "-" -> numericOp(left, right, pos,
                intOp = { a, b -> a - b },
                longOp = { a, b -> a - b },
                floatOp = { a, b -> a - b },
                doubleOp = { a, b -> a - b },
            )
            "*" -> numericOp(left, right, pos,
                intOp = { a, b -> a * b },
                longOp = { a, b -> a * b },
                floatOp = { a, b -> a * b },
                doubleOp = { a, b -> a * b },
            )
            "/" -> numericOp(left, right, pos,
                intOp = { a, b -> if (b == 0) throw RuntimeEvalException("Pembagian dengan nol.", pos.line, pos.column) else a / b },
                longOp = { a, b -> if (b == 0L) throw RuntimeEvalException("Pembagian dengan nol.", pos.line, pos.column) else a / b },
                floatOp = { a, b -> if (b == 0f) throw RuntimeEvalException("Pembagian dengan nol.", pos.line, pos.column) else a / b },
                doubleOp = { a, b -> if (b == 0.0) throw RuntimeEvalException("Pembagian dengan nol.", pos.line, pos.column) else a / b },
            )
            "%" -> numericOp(left, right, pos,
                intOp = { a, b -> if (b == 0) throw RuntimeEvalException("Modulo dengan nol.", pos.line, pos.column) else a % b },
                longOp = { a, b -> if (b == 0L) throw RuntimeEvalException("Modulo dengan nol.", pos.line, pos.column) else a % b },
                floatOp = { a, b -> a % b },
                doubleOp = { a, b -> a % b },
            )
            "==" -> valuesEqual(left, right)
            "!=" -> !valuesEqual(left, right)
            "<" -> compareValues(left, right, pos) < 0
            "<=" -> compareValues(left, right, pos) <= 0
            ">" -> compareValues(left, right, pos) > 0
            ">=" -> compareValues(left, right, pos) >= 0
            ".." -> {
                if (left is Float || right is Float || left is Double || right is Double) {
                    val start = Bindings.asFloat(left, "rangeStart", pos)
                    val end = Bindings.asFloat(right, "rangeEnd", pos)
                    start..end
                } else {
                    val start = Bindings.asInt(left, "rangeStart", pos)
                    val end = Bindings.asInt(right, "rangeEnd", pos)
                    start..end
                }
            }
            else -> throw RuntimeEvalException("Operator '$op' tidak didukung.", pos.line, pos.column)
        }
    }

    private fun numericOp(
        left: Any?,
        right: Any?,
        pos: SourcePos,
        intOp: (Int, Int) -> Int,
        longOp: (Long, Long) -> Long,
        floatOp: (Float, Float) -> Float,
        doubleOp: (Double, Double) -> Double,
    ): Number {
        if (left !is Number || right !is Number) {
            throw RuntimeEvalException("Operasi aritmatika membutuhkan angka.", pos.line, pos.column)
        }
        return when {
            left is Double || right is Double -> doubleOp(left.toDouble(), right.toDouble())
            left is Float || right is Float -> floatOp(left.toFloat(), right.toFloat())
            left is Long || right is Long -> longOp(left.toLong(), right.toLong())
            else -> intOp(left.toInt(), right.toInt())
        }
    }

    private fun valuesEqual(a: Any?, b: Any?): Boolean {
        if (a is Number && b is Number) return a.toDouble() == b.toDouble()
        return a == b
    }

    private fun compareValues(a: Any?, b: Any?, pos: SourcePos): Int {
        if (a is Number && b is Number) return a.toDouble().compareTo(b.toDouble())
        if (a is String && b is String) return a.compareTo(b)
        throw RuntimeEvalException("Nilai tidak dapat dibandingkan.", pos.line, pos.column)
    }

    private fun evalIndex(expr: IndexExpr, env: Environment, callPath: String): Any? {
        val target = evalExpr(expr.target, env, callPath)
        val idx = Bindings.asInt(evalExpr(expr.index, env, callPath), "index", expr.index.pos)
        return when (target) {
            is List<*> -> {
                if (idx !in target.indices) throw RuntimeEvalException("Indeks $idx di luar batas list.", expr.pos.line, expr.pos.column)
                target[idx]
            }
            is String -> {
                if (idx !in target.indices) throw RuntimeEvalException("Indeks $idx di luar batas string.", expr.pos.line, expr.pos.column)
                target[idx].toString()
            }
            else -> throw RuntimeEvalException("Operator [] hanya mendukung List dan String.", expr.pos.line, expr.pos.column)
        }
    }

    fun toIterableList(value: Any?, pos: SourcePos): List<Any?> = when (value) {
        is List<*> -> value
        is IntRange -> value.toList()
        else -> throw RuntimeEvalException(
            "Loop 'for' membutuhkan List atau IntRange (contoh: listOf(\"A\", \"B\")).",
            pos.line,
            pos.column,
        )
    }

    fun formatValue(value: Any?): String = when (value) {
        null -> "null"
        is StateCell -> formatValue(value.state.value)
        else -> value.toString()
    }
}
