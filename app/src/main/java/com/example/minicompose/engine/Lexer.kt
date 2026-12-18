package com.example.minicompose.engine

enum class TokenType {
    // Structural
    NEWLINE,
    EOF,

    // Identifiers & keywords
    IDENT,
    PACKAGE,
    IMPORT,
    FUN,
    VAL,
    VAR,
    BY,
    RETURN,
    IF,
    ELSE,
    FOR,
    IN,
    TRUE,
    FALSE,
    NULL,
    PRIVATE,

    // Literals
    INT,
    LONG,
    FLOAT,
    DOUBLE,

    // String templates
    STRING_START,
    STRING_PART,
    TEMPLATE_ID,
    TEMPLATE_EXPR_START,
    TEMPLATE_EXPR_END,
    STRING_END,

    // Punctuation
    LPAREN,
    RPAREN,
    LBRACE,
    RBRACE,
    LBRACKET,
    RBRACKET,
    COMMA,
    DOT,
    DOTDOT,
    COLON,
    SEMI,
    AT,
    QUESTION,
    ARROW,

    // Operators
    PLUS,
    MINUS,
    STAR,
    SLASH,
    PERCENT,
    EQ,
    PLUS_EQ,
    MINUS_EQ,
    PLUS_PLUS,
    MINUS_MINUS,
    EQ_EQ,
    BANG_EQ,
    LT,
    LT_EQ,
    GT,
    GT_EQ,
    AMP_AMP,
    PIPE_PIPE,
    BANG,
}

data class Token(
    val type: TokenType,
    val lexeme: String,
    val pos: SourcePos,
    val literal: Any? = null,
)

class Lexer(private val source: String) {
    private var index = 0
    private var line = 1
    private var column = 1

    private sealed class Mode {
        data object Normal : Mode()
        data object InString : Mode()
        data class InTemplateExpr(var braceDepth: Int) : Mode()
    }

    private val modes = ArrayDeque<Mode>().apply { addLast(Mode.Normal) }

    fun tokenize(): List<Token> {
        val tokens = mutableListOf<Token>()
        while (index < source.length) {
            when (val mode = modes.last()) {
                is Mode.InString -> lexStringContent(tokens)
                is Mode.Normal, is Mode.InTemplateExpr -> lexNormal(tokens, mode)
            }
        }
        if (modes.last() is Mode.InString) {
            throw ParseException("String tidak ditutup dengan tanda kutip.", line, column)
        }
        if (modes.last() is Mode.InTemplateExpr) {
            throw ParseException("Ekspresi string template \${...} tidak ditutup dengan '}'.", line, column)
        }
        tokens.add(Token(TokenType.EOF, "", SourcePos(line, column)))
        return tokens
    }

    private fun lexNormal(tokens: MutableList<Token>, mode: Mode) {
        val ch = source[index]
        when {
            ch == ' ' || ch == '\t' || ch == '\r' -> {
                advance()
            }
            ch == '\n' -> {
                val pos = currentPos()
                advance()
                if (tokens.isNotEmpty() && tokens.last().type != TokenType.NEWLINE) {
                    tokens.add(Token(TokenType.NEWLINE, "\n", pos))
                }
            }
            ch == '/' && peek(1) == '/' -> {
                while (index < source.length && source[index] != '\n') {
                    advance()
                }
            }
            ch == '/' && peek(1) == '*' -> {
                lexBlockComment()
            }
            ch == '"' -> {
                val pos = currentPos()
                advance()
                tokens.add(Token(TokenType.STRING_START, "\"", pos))
                modes.addLast(Mode.InString)
            }
            ch.isDigit() -> {
                tokens.add(lexNumber())
            }
            ch.isIdentStart() -> {
                tokens.add(lexIdentifierOrKeyword())
            }
            else -> {
                val pos = currentPos()
                when (ch) {
                    '(' -> { advance(); tokens.add(Token(TokenType.LPAREN, "(", pos)) }
                    ')' -> { advance(); tokens.add(Token(TokenType.RPAREN, ")", pos)) }
                    '{' -> {
                        advance()
                        if (mode is Mode.InTemplateExpr) {
                            mode.braceDepth++
                        }
                        tokens.add(Token(TokenType.LBRACE, "{", pos))
                    }
                    '}' -> {
                        advance()
                        if (mode is Mode.InTemplateExpr && mode.braceDepth == 0) {
                            modes.removeLast()
                            tokens.add(Token(TokenType.TEMPLATE_EXPR_END, "}", pos))
                        } else {
                            if (mode is Mode.InTemplateExpr) {
                                mode.braceDepth--
                            }
                            tokens.add(Token(TokenType.RBRACE, "}", pos))
                        }
                    }
                    '[' -> { advance(); tokens.add(Token(TokenType.LBRACKET, "[", pos)) }
                    ']' -> { advance(); tokens.add(Token(TokenType.RBRACKET, "]", pos)) }
                    ',' -> { advance(); tokens.add(Token(TokenType.COMMA, ",", pos)) }
                    ':' -> { advance(); tokens.add(Token(TokenType.COLON, ":", pos)) }
                    ';' -> { advance(); tokens.add(Token(TokenType.SEMI, ";", pos)) }
                    '@' -> { advance(); tokens.add(Token(TokenType.AT, "@", pos)) }
                    '?' -> { advance(); tokens.add(Token(TokenType.QUESTION, "?", pos)) }
                    '*' -> { advance(); tokens.add(Token(TokenType.STAR, "*", pos)) }
                    '/' -> { advance(); tokens.add(Token(TokenType.SLASH, "/", pos)) }
                    '%' -> { advance(); tokens.add(Token(TokenType.PERCENT, "%", pos)) }
                    '.' -> {
                        if (peek(1) == '.') {
                            advance(); advance()
                            tokens.add(Token(TokenType.DOTDOT, "..", pos))
                        } else {
                            advance()
                            tokens.add(Token(TokenType.DOT, ".", pos))
                        }
                    }
                    '+' -> {
                        when (peek(1)) {
                            '=' -> { advance(); advance(); tokens.add(Token(TokenType.PLUS_EQ, "+=", pos)) }
                            '+' -> { advance(); advance(); tokens.add(Token(TokenType.PLUS_PLUS, "++", pos)) }
                            else -> { advance(); tokens.add(Token(TokenType.PLUS, "+", pos)) }
                        }
                    }
                    '-' -> {
                        when (peek(1)) {
                            '=' -> { advance(); advance(); tokens.add(Token(TokenType.MINUS_EQ, "-=", pos)) }
                            '-' -> { advance(); advance(); tokens.add(Token(TokenType.MINUS_MINUS, "--", pos)) }
                            '>' -> { advance(); advance(); tokens.add(Token(TokenType.ARROW, "->", pos)) }
                            else -> { advance(); tokens.add(Token(TokenType.MINUS, "-", pos)) }
                        }
                    }
                    '=' -> {
                        if (peek(1) == '=') {
                            advance(); advance()
                            tokens.add(Token(TokenType.EQ_EQ, "==", pos))
                        } else {
                            advance()
                            tokens.add(Token(TokenType.EQ, "=", pos))
                        }
                    }
                    '!' -> {
                        if (peek(1) == '=') {
                            advance(); advance()
                            tokens.add(Token(TokenType.BANG_EQ, "!=", pos))
                        } else {
                            advance()
                            tokens.add(Token(TokenType.BANG, "!", pos))
                        }
                    }
                    '<' -> {
                        if (peek(1) == '=') {
                            advance(); advance()
                            tokens.add(Token(TokenType.LT_EQ, "<=", pos))
                        } else {
                            advance()
                            tokens.add(Token(TokenType.LT, "<", pos))
                        }
                    }
                    '>' -> {
                        if (peek(1) == '=') {
                            advance(); advance()
                            tokens.add(Token(TokenType.GT_EQ, ">=", pos))
                        } else {
                            advance()
                            tokens.add(Token(TokenType.GT, ">", pos))
                        }
                    }
                    '&' -> {
                        if (peek(1) == '&') {
                            advance(); advance()
                            tokens.add(Token(TokenType.AMP_AMP, "&&", pos))
                        } else {
                            throw ParseException("Karakter tidak dikenali '&'. Gunakan '&&'.", pos.line, pos.column)
                        }
                    }
                    '|' -> {
                        if (peek(1) == '|') {
                            advance(); advance()
                            tokens.add(Token(TokenType.PIPE_PIPE, "||", pos))
                        } else {
                            throw ParseException("Karakter tidak dikenali '|'. Gunakan '||'.", pos.line, pos.column)
                        }
                    }
                    else -> {
                        throw ParseException("Karakter tidak dikenali: '$ch'", pos.line, pos.column)
                    }
                }
            }
        }
    }

    private fun lexBlockComment() {
        val startPos = currentPos()
        advance() // /
        advance() // *
        var depth = 1
        while (index < source.length && depth > 0) {
            val ch = source[index]
            if (ch == '/' && peek(1) == '*') {
                depth++
                advance(); advance()
            } else if (ch == '*' && peek(1) == '/') {
                depth--
                advance(); advance()
            } else {
                advance()
            }
        }
        if (depth > 0) {
            throw ParseException("Komentar blok /* ... */ tidak ditutup.", startPos.line, startPos.column)
        }
    }

    private fun lexStringContent(tokens: MutableList<Token>) {
        val partStart = currentPos()
        val sb = StringBuilder()

        while (index < source.length) {
            val ch = source[index]
            when {
                ch == '"' -> {
                    if (sb.isNotEmpty()) {
                        tokens.add(Token(TokenType.STRING_PART, sb.toString(), partStart, sb.toString()))
                    }
                    val endPos = currentPos()
                    advance()
                    tokens.add(Token(TokenType.STRING_END, "\"", endPos))
                    modes.removeLast()
                    return
                }
                ch == '\n' -> {
                    throw ParseException("String tidak ditutup sebelum akhir baris.", line, column)
                }
                ch == '\\' -> {
                    val escPos = currentPos()
                    advance()
                    if (index >= source.length) {
                        throw ParseException("Escape sequence tidak lengkap di akhir string.", escPos.line, escPos.column)
                    }
                    val esc = advance()
                    when (esc) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '$' -> sb.append('$')
                        else -> throw ParseException("Escape sequence tidak dikenal: '\\$esc'", escPos.line, escPos.column)
                    }
                }
                ch == '$' -> {
                    val next = peek(1)
                    if (next == '{') {
                        if (sb.isNotEmpty()) {
                            tokens.add(Token(TokenType.STRING_PART, sb.toString(), partStart, sb.toString()))
                        }
                        val pos = currentPos()
                        advance() // $
                        advance() // {
                        tokens.add(Token(TokenType.TEMPLATE_EXPR_START, "\${", pos))
                        modes.addLast(Mode.InTemplateExpr(braceDepth = 0))
                        return
                    } else if (next != null && next.isIdentStart()) {
                        if (sb.isNotEmpty()) {
                            tokens.add(Token(TokenType.STRING_PART, sb.toString(), partStart, sb.toString()))
                        }
                        val pos = currentPos()
                        advance() // $
                        val id = StringBuilder()
                        while (index < source.length && source[index].isIdentPart()) {
                            id.append(advance())
                        }
                        tokens.add(Token(TokenType.TEMPLATE_ID, id.toString(), pos, id.toString()))
                        return
                    } else {
                        sb.append(advance())
                    }
                }
                else -> {
                    sb.append(advance())
                }
            }
        }

        throw ParseException("String tidak ditutup dengan tanda kutip.", line, column)
    }

    private fun lexNumber(): Token {
        val pos = currentPos()
        // Hex literal: 0xFF2196F3
        if (source[index] == '0' && (peek(1) == 'x' || peek(1) == 'X')) {
            advance() // 0
            advance() // x
            val hex = StringBuilder()
            while (index < source.length) {
                val c = source[index]
                if (c.isHexDigit()) {
                    hex.append(advance())
                } else if (c == '_') {
                    advance()
                } else {
                    break
                }
            }
            if (hex.isEmpty()) {
                throw ParseException("Literal heksadesimal tidak valid.", pos.line, pos.column)
            }
            val value = hex.toString().toLongOrNull(16)
                ?: throw ParseException("Angka heksadesimal terlalu besar: 0x$hex", pos.line, pos.column)
            if (index < source.length && (source[index] == 'L' || source[index] == 'l')) {
                advance()
            }
            return Token(TokenType.LONG, "0x$hex", pos, value)
        }

        val sb = StringBuilder()
        while (index < source.length && (source[index].isDigit() || source[index] == '_')) {
            val c = advance()
            if (c != '_') sb.append(c)
        }

        var hasDot = false
        // Only treat '.' as decimal separator if followed by a digit (not '..' and not '.dp'/'.sp')
        if (index < source.length && source[index] == '.' && peek(1)?.isDigit() == true) {
            hasDot = true
            sb.append(advance()) // .
            while (index < source.length && (source[index].isDigit() || source[index] == '_')) {
                val c = advance()
                if (c != '_') sb.append(c)
            }
        }

        val suffix = peek(0)
        return when {
            suffix == 'f' || suffix == 'F' -> {
                advance()
                val text = sb.toString()
                val value = text.toFloatOrNull()
                    ?: throw ParseException("Literal Float tidak valid: ${text}f", pos.line, pos.column)
                Token(TokenType.FLOAT, "${text}f", pos, value)
            }
            suffix == 'L' || suffix == 'l' -> {
                if (hasDot) {
                    throw ParseException("Literal Long tidak boleh memiliki desimal: $sb", pos.line, pos.column)
                }
                advance()
                val text = sb.toString()
                val value = text.toLongOrNull()
                    ?: throw ParseException("Literal Long tidak valid: ${text}L", pos.line, pos.column)
                Token(TokenType.LONG, "${text}L", pos, value)
            }
            hasDot -> {
                val text = sb.toString()
                val value = text.toDoubleOrNull()
                    ?: throw ParseException("Literal Double tidak valid: $text", pos.line, pos.column)
                Token(TokenType.DOUBLE, text, pos, value)
            }
            else -> {
                val text = sb.toString()
                val intVal = text.toIntOrNull()
                if (intVal != null) {
                    Token(TokenType.INT, text, pos, intVal)
                } else {
                    val longVal = text.toLongOrNull()
                        ?: throw ParseException("Angka terlalu besar: $text", pos.line, pos.column)
                    Token(TokenType.LONG, text, pos, longVal)
                }
            }
        }
    }

    private fun lexIdentifierOrKeyword(): Token {
        val pos = currentPos()
        val sb = StringBuilder()
        while (index < source.length && source[index].isIdentPart()) {
            sb.append(advance())
        }
        val text = sb.toString()
        val type = when (text) {
            "package" -> TokenType.PACKAGE
            "import" -> TokenType.IMPORT
            "fun" -> TokenType.FUN
            "val" -> TokenType.VAL
            "var" -> TokenType.VAR
            "by" -> TokenType.BY
            "return" -> TokenType.RETURN
            "if" -> TokenType.IF
            "else" -> TokenType.ELSE
            "for" -> TokenType.FOR
            "in" -> TokenType.IN
            "true" -> TokenType.TRUE
            "false" -> TokenType.FALSE
            "null" -> TokenType.NULL
            "private" -> TokenType.PRIVATE
            else -> TokenType.IDENT
        }
        val literal = when (type) {
            TokenType.TRUE -> true
            TokenType.FALSE -> false
            else -> null
        }
        return Token(type, text, pos, literal)
    }

    private fun currentPos(): SourcePos = SourcePos(line, column)

    private fun peek(offset: Int): Char? {
        val target = index + offset
        return if (target in source.indices) source[target] else null
    }

    private fun advance(): Char {
        val ch = source[index++]
        if (ch == '\n') {
            line++
            column = 1
        } else {
            column++
        }
        return ch
    }

    private fun Char.isIdentStart(): Boolean = this.isLetter() || this == '_'
    private fun Char.isIdentPart(): Boolean = this.isLetterOrDigit() || this == '_'
    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
