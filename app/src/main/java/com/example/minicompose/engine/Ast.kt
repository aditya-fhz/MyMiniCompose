package com.example.minicompose.engine

data class SourcePos(val line: Int, val column: Int)

class ParseException(
    override val message: String,
    val line: Int,
    val column: Int,
) : RuntimeException("Baris $line, Kolom $column: $message")

class RuntimeEvalException(
    override val message: String,
    val line: Int,
    val column: Int,
) : RuntimeException("Baris $line, Kolom $column: $message")

data class Program(
    val functions: List<FunctionDecl>,
) {
    fun findEntryPoint(): FunctionDecl {
        val appFn = functions.firstOrNull { it.name == "App" }
        if (appFn != null) return appFn
        val previewFn = functions.firstOrNull { it.isPreview }
        if (previewFn != null) return previewFn
        throw ParseException(
            "Fungsi entry point tidak ditemukan. Tambahkan @Composable fun App() atau fungsi dengan anotasi @Preview.",
            line = 1,
            column = 1,
        )
    }

    fun findFunction(name: String): FunctionDecl? = functions.firstOrNull { it.name == name }
}

data class FunctionDecl(
    val name: String,
    val annotations: List<String>,
    val params: List<ParamDecl>,
    val returnType: String?,
    val body: BlockStmt,
    val pos: SourcePos,
) {
    val isComposable: Boolean get() = annotations.contains("Composable")
    val isPreview: Boolean get() = annotations.contains("Preview")
}

data class ParamDecl(
    val name: String,
    val typeName: String?,
    val defaultValue: Expr?,
    val pos: SourcePos,
)

sealed class Stmt(open val pos: SourcePos)

data class BlockStmt(
    val statements: List<Stmt>,
    override val pos: SourcePos,
) : Stmt(pos)

data class VarDeclStmt(
    val name: String,
    val isMutable: Boolean,
    val isDelegated: Boolean,
    val typeName: String?,
    val initializer: Expr,
    override val pos: SourcePos,
) : Stmt(pos)

enum class AssignOp {
    ASSIGN,
    PLUS_ASSIGN,
    MINUS_ASSIGN,
}

data class AssignStmt(
    val target: Expr,
    val op: AssignOp,
    val value: Expr,
    override val pos: SourcePos,
) : Stmt(pos)

data class IfStmt(
    val condition: Expr,
    val thenBranch: BlockStmt,
    val elseBranch: Stmt?,
    override val pos: SourcePos,
) : Stmt(pos)

data class ForStmt(
    val varName: String,
    val iterable: Expr,
    val body: BlockStmt,
    override val pos: SourcePos,
) : Stmt(pos)

data class ReturnStmt(
    val value: Expr?,
    override val pos: SourcePos,
) : Stmt(pos)

data class ExprStmt(
    val expr: Expr,
    override val pos: SourcePos,
) : Stmt(pos)

sealed class Expr(open val pos: SourcePos)

data class LiteralExpr(
    val value: Any?,
    override val pos: SourcePos,
) : Expr(pos)

sealed class StringPart {
    data class Literal(val text: String) : StringPart()
    data class Expression(val expr: Expr) : StringPart()
}

data class StringTemplateExpr(
    val parts: List<StringPart>,
    override val pos: SourcePos,
) : Expr(pos)

data class IdentifierExpr(
    val name: String,
    override val pos: SourcePos,
) : Expr(pos)

data class MemberAccessExpr(
    val target: Expr,
    val member: String,
    override val pos: SourcePos,
) : Expr(pos)

data class CallArg(
    val name: String?,
    val value: Expr,
    val pos: SourcePos,
)

data class CallExpr(
    val callee: Expr,
    val args: List<CallArg>,
    val trailingLambda: LambdaExpr?,
    override val pos: SourcePos,
) : Expr(pos)

data class LambdaExpr(
    val params: List<String>,
    val body: BlockStmt,
    override val pos: SourcePos,
) : Expr(pos)

data class UnaryExpr(
    val op: String,
    val operand: Expr,
    override val pos: SourcePos,
) : Expr(pos)

data class PostfixExpr(
    val op: String,
    val operand: Expr,
    override val pos: SourcePos,
) : Expr(pos)

data class BinaryExpr(
    val left: Expr,
    val op: String,
    val right: Expr,
    override val pos: SourcePos,
) : Expr(pos)

data class IfExpr(
    val condition: Expr,
    val thenBranch: Expr,
    val elseBranch: Expr,
    override val pos: SourcePos,
) : Expr(pos)

data class IndexExpr(
    val target: Expr,
    val index: Expr,
    override val pos: SourcePos,
) : Expr(pos)
