package com.example.minicompose.engine

class Parser(private val tokens: List<Token>) {
    private var pos = 0

    fun parseProgram(): Program {
        val functions = mutableListOf<FunctionDecl>()
        skipSeparators()
        while (!isAtEnd()) {
            when (peek().type) {
                TokenType.PACKAGE, TokenType.IMPORT -> {
                    skipHeaderLine()
                }
                TokenType.AT, TokenType.FUN, TokenType.PRIVATE -> {
                    functions.add(parseFunctionDecl())
                }
                else -> {
                    val tok = peek()
                    throw ParseException(
                        "Diharapkan deklarasi fungsi, package, atau import, tetapi ditemukan '${tok.lexeme.ifEmpty { tok.type.name }}'.",
                        tok.pos.line,
                        tok.pos.column,
                    )
                }
            }
            skipSeparators()
        }
        return Program(functions)
    }

    private fun skipHeaderLine() {
        advance() // consume 'package' or 'import'
        while (!isAtEnd()) {
            val type = peek().type
            if (type == TokenType.NEWLINE || type == TokenType.SEMI) {
                advance()
                break
            }
            advance()
        }
    }

    private fun parseFunctionDecl(): FunctionDecl {
        val annotations = mutableListOf<String>()
        while (check(TokenType.AT)) {
            advance() // @
            val nameTok = expect(TokenType.IDENT, "Diharapkan nama anotasi setelah '@'.")
            annotations.add(nameTok.lexeme)
            if (check(TokenType.LPAREN)) {
                skipBalancedParens()
            }
            skipNewlines()
        }

        if (check(TokenType.PRIVATE)) {
            advance()
        }

        val funTok = expect(TokenType.FUN, "Diharapkan kata kunci 'fun'.")
        val nameTok = expect(TokenType.IDENT, "Diharapkan nama fungsi setelah 'fun'.")
        expect(TokenType.LPAREN, "Diharapkan '(' setelah nama fungsi '${nameTok.lexeme}'.")
        val params = parseParamList()
        expect(TokenType.RPAREN, "Diharapkan ')' untuk menutup parameter fungsi '${nameTok.lexeme}'.")

        skipNewlines()
        var returnType: String? = null
        if (match(TokenType.COLON)) {
            skipNewlines()
            returnType = parseTypeName()
        }

        skipNewlines()
        val body = when {
            check(TokenType.LBRACE) -> parseBlock()
            match(TokenType.EQ) -> {
                skipNewlines()
                val expr = parseExpression()
                BlockStmt(listOf(ReturnStmt(expr, expr.pos)), expr.pos)
            }
            else -> {
                val tok = peek()
                throw ParseException(
                    "Diharapkan '{' atau '=' untuk badan fungsi '${nameTok.lexeme}'.",
                    tok.pos.line,
                    tok.pos.column,
                )
            }
        }

        return FunctionDecl(
            name = nameTok.lexeme,
            annotations = annotations,
            params = params,
            returnType = returnType,
            body = body,
            pos = funTok.pos,
        )
    }

    private fun parseParamList(): List<ParamDecl> {
        val params = mutableListOf<ParamDecl>()
        skipNewlines()
        if (check(TokenType.RPAREN)) return params

        while (true) {
            skipNewlines()
            val nameTok = expect(TokenType.IDENT, "Diharapkan nama parameter.")
            var typeName: String? = null
            skipNewlines()
            if (match(TokenType.COLON)) {
                skipNewlines()
                typeName = parseTypeName()
            }
            var defaultValue: Expr? = null
            skipNewlines()
            if (match(TokenType.EQ)) {
                skipNewlines()
                defaultValue = parseExpression()
            }
            params.add(ParamDecl(nameTok.lexeme, typeName, defaultValue, nameTok.pos))
            skipNewlines()
            if (!match(TokenType.COMMA)) break
            skipNewlines()
            if (check(TokenType.RPAREN)) break // trailing comma
        }
        return params
    }

    private fun parseTypeName(): String {
        val sb = StringBuilder()
        if (check(TokenType.LPAREN)) {
            // Function type like () -> Unit or (String) -> Unit
            sb.append(advance().lexeme)
            var depth = 1
            while (!isAtEnd() && depth > 0) {
                val tok = advance()
                if (tok.type == TokenType.LPAREN) depth++
                if (tok.type == TokenType.RPAREN) depth--
                sb.append(tok.lexeme)
            }
            if (match(TokenType.ARROW)) {
                sb.append("->")
                sb.append(parseTypeName())
            }
            if (match(TokenType.QUESTION)) {
                sb.append("?")
            }
            return sb.toString()
        }

        val first = expect(TokenType.IDENT, "Diharapkan nama tipe.")
        sb.append(first.lexeme)
        while (match(TokenType.DOT)) {
            sb.append('.')
            sb.append(expect(TokenType.IDENT, "Diharapkan nama tipe setelah '.'.").lexeme)
        }
        if (match(TokenType.LT)) {
            sb.append('<')
            var depth = 1
            while (!isAtEnd() && depth > 0) {
                val tok = advance()
                if (tok.type == TokenType.LT) depth++
                if (tok.type == TokenType.GT) depth--
                sb.append(tok.lexeme)
            }
        }
        if (match(TokenType.QUESTION)) {
            sb.append('?')
        }
        return sb.toString()
    }

    private fun parseBlock(): BlockStmt {
        val openTok = expect(TokenType.LBRACE, "Diharapkan '{'.")
        val statements = mutableListOf<Stmt>()
        skipSeparators()
        while (!check(TokenType.RBRACE) && !isAtEnd()) {
            statements.add(parseStatement())
            skipSeparators()
        }
        expect(TokenType.RBRACE, "Diharapkan '}' untuk menutup blok.")
        return BlockStmt(statements, openTok.pos)
    }

    private fun parseStatement(): Stmt {
        return when (peek().type) {
            TokenType.VAL -> parseVarDecl(isMutable = false)
            TokenType.VAR -> parseVarDecl(isMutable = true)
            TokenType.IF -> parseIfStmt()
            TokenType.FOR -> parseForStmt()
            TokenType.RETURN -> parseReturnStmt()
            else -> {
                val expr = parseExpression()
                when (peek().type) {
                    TokenType.EQ -> {
                        val eqTok = advance()
                        skipNewlines()
                        validateAssignable(expr, eqTok.pos)
                        AssignStmt(expr, AssignOp.ASSIGN, parseExpression(), eqTok.pos)
                    }
                    TokenType.PLUS_EQ -> {
                        val opTok = advance()
                        skipNewlines()
                        validateAssignable(expr, opTok.pos)
                        AssignStmt(expr, AssignOp.PLUS_ASSIGN, parseExpression(), opTok.pos)
                    }
                    TokenType.MINUS_EQ -> {
                        val opTok = advance()
                        skipNewlines()
                        validateAssignable(expr, opTok.pos)
                        AssignStmt(expr, AssignOp.MINUS_ASSIGN, parseExpression(), opTok.pos)
                    }
                    else -> ExprStmt(expr, expr.pos)
                }
            }
        }
    }

    private fun validateAssignable(target: Expr, opPos: SourcePos) {
        if (target !is IdentifierExpr && target !is MemberAccessExpr) {
            throw ParseException(
                "Target assignment tidak valid. Hanya variabel atau properti (seperti state.value) yang dapat diubah.",
                opPos.line,
                opPos.column,
            )
        }
    }

    private fun parseVarDecl(isMutable: Boolean): VarDeclStmt {
        val kwTok = advance() // val / var
        val nameTok = expect(TokenType.IDENT, "Diharapkan nama variabel setelah '${kwTok.lexeme}'.")
        var typeName: String? = null
        if (match(TokenType.COLON)) {
            skipNewlines()
            typeName = parseTypeName()
        }
        val isDelegated = when {
            match(TokenType.BY) -> true
            match(TokenType.EQ) -> false
            else -> {
                val tok = peek()
                throw ParseException(
                    "Diharapkan '=' atau 'by' pada deklarasi variabel '${nameTok.lexeme}'.",
                    tok.pos.line,
                    tok.pos.column,
                )
            }
        }
        skipNewlines()
        val init = parseExpression()
        return VarDeclStmt(
            name = nameTok.lexeme,
            isMutable = isMutable,
            isDelegated = isDelegated,
            typeName = typeName,
            initializer = init,
            pos = kwTok.pos,
        )
    }

    private fun parseIfStmt(): IfStmt {
        val ifTok = expect(TokenType.IF, "Diharapkan 'if'.")
        expect(TokenType.LPAREN, "Diharapkan '(' setelah 'if'.")
        skipNewlines()
        val condition = parseExpression()
        skipNewlines()
        expect(TokenType.RPAREN, "Diharapkan ')' setelah kondisi if.")
        skipNewlines()

        val thenBranch = if (check(TokenType.LBRACE)) {
            parseBlock()
        } else {
            val single = parseStatement()
            BlockStmt(listOf(single), single.pos)
        }

        val elseBranch = parseOptionalElse()
        return IfStmt(condition, thenBranch, elseBranch, ifTok.pos)
    }

    private fun parseOptionalElse(): Stmt? {
        val saved = pos
        skipNewlines()
        if (!match(TokenType.ELSE)) {
            pos = saved
            return null
        }
        skipNewlines()
        return when {
            check(TokenType.IF) -> parseIfStmt()
            check(TokenType.LBRACE) -> parseBlock()
            else -> {
                val single = parseStatement()
                BlockStmt(listOf(single), single.pos)
            }
        }
    }

    private fun parseForStmt(): ForStmt {
        val forTok = expect(TokenType.FOR, "Diharapkan 'for'.")
        expect(TokenType.LPAREN, "Diharapkan '(' setelah 'for'.")
        skipNewlines()
        val varTok = expect(TokenType.IDENT, "Diharapkan nama variabel iterasi.")
        skipNewlines()
        expect(TokenType.IN, "Diharapkan kata kunci 'in' pada loop for.")
        skipNewlines()
        val iterable = parseExpression()
        skipNewlines()
        expect(TokenType.RPAREN, "Diharapkan ')' setelah header loop for.")
        skipNewlines()
        val body = if (check(TokenType.LBRACE)) {
            parseBlock()
        } else {
            val single = parseStatement()
            BlockStmt(listOf(single), single.pos)
        }
        return ForStmt(varTok.lexeme, iterable, body, forTok.pos)
    }

    private fun parseReturnStmt(): ReturnStmt {
        val retTok = expect(TokenType.RETURN, "Diharapkan 'return'.")
        if (isAtEnd() || check(TokenType.NEWLINE) || check(TokenType.SEMI) || check(TokenType.RBRACE)) {
            return ReturnStmt(null, retTok.pos)
        }
        return ReturnStmt(parseExpression(), retTok.pos)
    }

    private fun parseExpression(): Expr = parseLogicalOr()

    private fun parseLogicalOr(): Expr {
        var expr = parseLogicalAnd()
        while (check(TokenType.PIPE_PIPE)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseLogicalAnd(), op.pos)
        }
        return expr
    }

    private fun parseLogicalAnd(): Expr {
        var expr = parseEquality()
        while (check(TokenType.AMP_AMP)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseEquality(), op.pos)
        }
        return expr
    }

    private fun parseEquality(): Expr {
        var expr = parseComparison()
        while (check(TokenType.EQ_EQ) || check(TokenType.BANG_EQ)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseComparison(), op.pos)
        }
        return expr
    }

    private fun parseComparison(): Expr {
        var expr = parseRange()
        while (check(TokenType.LT) || check(TokenType.LT_EQ) || check(TokenType.GT) || check(TokenType.GT_EQ)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseRange(), op.pos)
        }
        return expr
    }

    private fun parseRange(): Expr {
        var expr = parseAdditive()
        while (check(TokenType.DOTDOT)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseAdditive(), op.pos)
        }
        return expr
    }

    private fun parseAdditive(): Expr {
        var expr = parseMultiplicative()
        while (check(TokenType.PLUS) || check(TokenType.MINUS)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseMultiplicative(), op.pos)
        }
        return expr
    }

    private fun parseMultiplicative(): Expr {
        var expr = parseUnary()
        while (check(TokenType.STAR) || check(TokenType.SLASH) || check(TokenType.PERCENT)) {
            val op = advance()
            skipNewlines()
            expr = BinaryExpr(expr, op.lexeme, parseUnary(), op.pos)
        }
        return expr
    }

    private fun parseUnary(): Expr {
        if (check(TokenType.BANG) || check(TokenType.MINUS) || check(TokenType.PLUS) ||
            check(TokenType.PLUS_PLUS) || check(TokenType.MINUS_MINUS)
        ) {
            val op = advance()
            return UnaryExpr(op.lexeme, parseUnary(), op.pos)
        }
        return parsePostfix()
    }

    private fun parsePostfix(): Expr {
        var expr = parsePrimary()
        while (true) {
            if (peekNextNonNewlineType() == TokenType.DOT) {
                skipNewlines()
                advance() // .
                skipNewlines()
                val member = expect(TokenType.IDENT, "Diharapkan nama properti atau method setelah '.'.")
                expr = MemberAccessExpr(expr, member.lexeme, member.pos)
                continue
            }
            when (peek().type) {
                TokenType.LPAREN -> {
                    val callPos = peek().pos
                    advance() // (
                    val args = parseCallArgs()
                    expect(TokenType.RPAREN, "Diharapkan ')' setelah argumen pemanggilan fungsi.")
                    val trailing = if (check(TokenType.LBRACE)) parseLambda() else null
                    expr = CallExpr(expr, args, trailing, callPos)
                }
                TokenType.LBRACE -> {
                    // Only treat '{' as trailing lambda for callable targets (identifier or member access)
                    if (expr is IdentifierExpr || expr is MemberAccessExpr) {
                        val lambda = parseLambda()
                        expr = CallExpr(expr, emptyList(), lambda, expr.pos)
                    } else {
                        break
                    }
                }
                TokenType.LBRACKET -> {
                    val brPos = advance().pos
                    skipNewlines()
                    val indexExpr = parseExpression()
                    skipNewlines()
                    expect(TokenType.RBRACKET, "Diharapkan ']' setelah indeks.")
                    expr = IndexExpr(expr, indexExpr, brPos)
                }
                TokenType.PLUS_PLUS, TokenType.MINUS_MINUS -> {
                    val op = advance()
                    expr = PostfixExpr(op.lexeme, expr, op.pos)
                }
                else -> break
            }
        }
        return expr
    }

    private fun parseCallArgs(): List<CallArg> {
        val args = mutableListOf<CallArg>()
        skipNewlines()
        if (check(TokenType.RPAREN)) return args

        while (true) {
            skipNewlines()
            var argName: String? = null
            val argPos = peek().pos
            if (check(TokenType.IDENT) && peek(1).type == TokenType.EQ) {
                argName = advance().lexeme
                advance() // =
                skipNewlines()
            }
            val value = parseExpression()
            args.add(CallArg(argName, value, argPos))
            skipNewlines()
            if (!match(TokenType.COMMA)) break
            skipNewlines()
            if (check(TokenType.RPAREN)) break // trailing comma
        }
        return args
    }

    private fun parseLambda(): LambdaExpr {
        val openTok = expect(TokenType.LBRACE, "Diharapkan '{' untuk membuka lambda.")
        skipNewlines()
        val params = mutableListOf<String>()

        // Detect optional parameter list followed by '->'
        val saved = pos
        var hasParams = false
        if (check(TokenType.IDENT)) {
            val candidate = mutableListOf<String>()
            while (check(TokenType.IDENT)) {
                candidate.add(advance().lexeme)
                skipNewlines()
                if (match(TokenType.COMMA)) {
                    skipNewlines()
                } else {
                    break
                }
            }
            if (match(TokenType.ARROW)) {
                params.addAll(candidate)
                hasParams = true
            }
        }
        if (!hasParams) {
            pos = saved
        }

        val statements = mutableListOf<Stmt>()
        skipSeparators()
        while (!check(TokenType.RBRACE) && !isAtEnd()) {
            statements.add(parseStatement())
            skipSeparators()
        }
        expect(TokenType.RBRACE, "Diharapkan '}' untuk menutup lambda.")
        return LambdaExpr(params, BlockStmt(statements, openTok.pos), openTok.pos)
    }

    private fun parsePrimary(): Expr {
        val tok = peek()
        return when (tok.type) {
            TokenType.INT, TokenType.LONG, TokenType.FLOAT, TokenType.DOUBLE,
            TokenType.TRUE, TokenType.FALSE -> {
                advance()
                LiteralExpr(tok.literal, tok.pos)
            }
            TokenType.NULL -> {
                advance()
                LiteralExpr(null, tok.pos)
            }
            TokenType.STRING_START -> parseStringTemplate()
            TokenType.IDENT -> {
                advance()
                IdentifierExpr(tok.lexeme, tok.pos)
            }
            TokenType.LPAREN -> {
                advance()
                skipNewlines()
                val inner = parseExpression()
                skipNewlines()
                expect(TokenType.RPAREN, "Diharapkan ')' untuk menutup ekspresi.")
                inner
            }
            TokenType.LBRACE -> parseLambda()
            TokenType.IF -> parseIfExpr()
            else -> {
                throw ParseException(
                    "Ekspresi tidak valid di dekat '${tok.lexeme.ifEmpty { tok.type.name }}'.",
                    tok.pos.line,
                    tok.pos.column,
                )
            }
        }
    }

    private fun parseIfExpr(): IfExpr {
        val ifTok = expect(TokenType.IF, "Diharapkan 'if'.")
        expect(TokenType.LPAREN, "Diharapkan '(' setelah 'if'.")
        skipNewlines()
        val cond = parseExpression()
        skipNewlines()
        expect(TokenType.RPAREN, "Diharapkan ')' setelah kondisi if.")
        skipNewlines()
        val thenExpr = parseExpression()
        skipNewlines()
        expect(TokenType.ELSE, "Ekspresi 'if' harus memiliki cabang 'else'.")
        skipNewlines()
        val elseExpr = parseExpression()
        return IfExpr(cond, thenExpr, elseExpr, ifTok.pos)
    }

    private fun parseStringTemplate(): StringTemplateExpr {
        val startTok = expect(TokenType.STRING_START, "Diharapkan awal string '\"'.")
        val parts = mutableListOf<StringPart>()
        while (!isAtEnd() && !check(TokenType.STRING_END)) {
            when (peek().type) {
                TokenType.STRING_PART -> {
                    val partTok = advance()
                    parts.add(StringPart.Literal(partTok.lexeme))
                }
                TokenType.TEMPLATE_ID -> {
                    val idTok = advance()
                    parts.add(StringPart.Expression(IdentifierExpr(idTok.lexeme, idTok.pos)))
                }
                TokenType.TEMPLATE_EXPR_START -> {
                    val exprStart = advance()
                    skipNewlines()
                    if (check(TokenType.TEMPLATE_EXPR_END)) {
                        throw ParseException("Ekspresi string template \${} tidak boleh kosong.", exprStart.pos.line, exprStart.pos.column)
                    }
                    val expr = parseExpression()
                    skipNewlines()
                    expect(TokenType.TEMPLATE_EXPR_END, "Diharapkan '}' untuk menutup ekspresi string template.")
                    parts.add(StringPart.Expression(expr))
                }
                else -> {
                    val unexpected = peek()
                    throw ParseException(
                        "Token tidak terduga di dalam string template: '${unexpected.lexeme}'.",
                        unexpected.pos.line,
                        unexpected.pos.column,
                    )
                }
            }
        }
        expect(TokenType.STRING_END, "String tidak ditutup dengan tanda kutip.")
        return StringTemplateExpr(parts, startTok.pos)
    }

    private fun skipBalancedParens() {
        expect(TokenType.LPAREN, "Diharapkan '('.")
        var depth = 1
        while (!isAtEnd() && depth > 0) {
            when (advance().type) {
                TokenType.LPAREN -> depth++
                TokenType.RPAREN -> depth--
                else -> Unit
            }
        }
    }

    private fun skipNewlines() {
        while (check(TokenType.NEWLINE)) {
            advance()
        }
    }

    private fun skipSeparators() {
        while (check(TokenType.NEWLINE) || check(TokenType.SEMI)) {
            advance()
        }
    }

    private fun peekNextNonNewlineType(): TokenType {
        var i = pos
        while (i < tokens.size && tokens[i].type == TokenType.NEWLINE) {
            i++
        }
        return if (i < tokens.size) tokens[i].type else TokenType.EOF
    }

    private fun check(type: TokenType): Boolean = !isAtEnd() && peek().type == type

    private fun match(type: TokenType): Boolean {
        if (check(type)) {
            advance()
            return true
        }
        return false
    }

    private fun expect(type: TokenType, message: String): Token {
        if (check(type)) return advance()
        val tok = peek()
        throw ParseException(message, tok.pos.line, tok.pos.column)
    }

    private fun peek(offset: Int = 0): Token {
        val target = pos + offset
        return if (target in tokens.indices) tokens[target] else tokens.last()
    }

    private fun advance(): Token {
        val tok = tokens[pos]
        if (pos < tokens.lastIndex) pos++
        return tok
    }

    private fun isAtEnd(): Boolean = peek().type == TokenType.EOF
}

fun parseMiniCompose(source: String): Program {
    val tokens = Lexer(source).tokenize()
    return Parser(tokens).parseProgram()
}
