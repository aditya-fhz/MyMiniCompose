package com.example.minicompose

import com.example.minicompose.engine.AssignOp
import com.example.minicompose.engine.AssignStmt
import com.example.minicompose.engine.BinaryExpr
import com.example.minicompose.engine.CallExpr
import com.example.minicompose.engine.Environment
import com.example.minicompose.engine.ExprStmt
import com.example.minicompose.engine.ForStmt
import com.example.minicompose.engine.IdentifierExpr
import com.example.minicompose.engine.IfStmt
import com.example.minicompose.engine.Interpreter
import com.example.minicompose.engine.ParseException
import com.example.minicompose.engine.StringPart
import com.example.minicompose.engine.StringTemplateExpr
import com.example.minicompose.engine.VarDeclStmt
import com.example.minicompose.engine.parseMiniCompose
import com.example.minicompose.ui.Examples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ParserTest {

    @Test
    fun parse_allBuiltInExamples_succeed() {
        for (example in Examples.all) {
            val program = parseMiniCompose(example.code)
            val entry = program.findEntryPoint()
            assertEquals("Example ${example.id} entry point should be App", "App", entry.name)
            assertTrue("Example ${example.id} should be @Composable", entry.isComposable)
        }
    }

    @Test
    fun parse_ignoresPackageImportAndAnnotations() {
        val code = """
            package com.demo.ui;
            import androidx.compose.material3.*
            import androidx.compose.runtime.Composable

            // Komentar satu baris
            /* Komentar
               multi baris */
            @Preview(showBackground = true)
            @Composable
            fun PreviewCard() {
                Text("Halo");
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        assertEquals(1, program.functions.size)
        val entry = program.findEntryPoint()
        assertEquals("PreviewCard", entry.name)
        assertTrue(entry.isComposable)
        assertTrue(entry.isPreview)
    }

    @Test
    fun findEntryPoint_prefersAppOverPreview() {
        val code = """
            @Preview
            @Composable
            fun FirstPreview() { Text("A") }

            @Composable
            fun App() { Text("B") }
        """.trimIndent()

        val program = parseMiniCompose(code)
        assertEquals("App", program.findEntryPoint().name)
    }

    @Test
    fun findEntryPoint_throwsWhenMissingAppAndPreview() {
        val code = """
            fun helper(): Int {
                return 42
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        try {
            program.findEntryPoint()
            fail("Expected ParseException when neither App nor @Preview exists")
        } catch (e: ParseException) {
            assertEquals(1, e.line)
            assertEquals(1, e.column)
            assertTrue(e.message.contains("entry point"))
        }
    }

    @Test
    fun parse_stringTemplates_simpleAndExpression() {
        val code = """
            @Composable
            fun App() {
                var count by remember { mutableStateOf(0) }
                Text("Count: ${'$'}count, Next: ${'$'}{count + 1}!")
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        val body = program.findEntryPoint().body.statements
        assertEquals(2, body.size)

        val decl = body[0] as VarDeclStmt
        assertEquals("count", decl.name)
        assertTrue(decl.isMutable)
        assertTrue(decl.isDelegated)

        val textCall = (body[1] as ExprStmt).expr as CallExpr
        val template = textCall.args[0].value as StringTemplateExpr
        assertEquals(5, template.parts.size)
        assertEquals("Count: ", (template.parts[0] as StringPart.Literal).text)
        assertEquals("count", ((template.parts[1] as StringPart.Expression).expr as IdentifierExpr).name)
        assertEquals(", Next: ", (template.parts[2] as StringPart.Literal).text)
        val expr = (template.parts[3] as StringPart.Expression).expr as BinaryExpr
        assertEquals("+", expr.op)
        assertEquals("!", (template.parts[4] as StringPart.Literal).text)
    }

    @Test
    fun evaluate_stringTemplateAndHelperFunction() {
        val code = """
            fun doubleValue(n: Int): Int {
                return n * 2
            }
            @Composable
            fun App() {
                val x = 5
                val msg = "Hasil: ${'$'}{doubleValue(x) + 1} (${'$'}x)"
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        val interpreter = Interpreter(program, mutableMapOf()) {}
        val env = Environment()
        val app = program.findEntryPoint()
        interpreter.executeActionStatement(app.body.statements[0], env, "App")
        interpreter.executeActionStatement(app.body.statements[1], env, "App")

        assertEquals("Hasil: 11 (5)", env.get("msg", app.pos))
    }

    @Test
    fun parse_controlFlowAndAssignments() {
        val code = """
            @Composable
            fun App() {
                var total = 0
                total += 5
                total -= 2
                if (total > 0) {
                    for (item in listOf("A", "B")) {
                        Text(item)
                    }
                } else if (total == 0) {
                    Text("Nol")
                } else {
                    Text("Negatif")
                }
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        val stmts = program.findEntryPoint().body.statements
        assertEquals(AssignOp.PLUS_ASSIGN, (stmts[1] as AssignStmt).op)
        assertEquals(AssignOp.MINUS_ASSIGN, (stmts[2] as AssignStmt).op)
        val ifStmt = stmts[3] as IfStmt
        assertTrue(ifStmt.thenBranch.statements[0] is ForStmt)
        assertTrue(ifStmt.elseBranch is IfStmt)
    }

    @Test
    fun parse_errorReportsAccurateLineAndColumn_unterminatedString() {
        val code = """
            @Composable
            fun App() {
                Text("Halo dunia
            }
        """.trimIndent()

        try {
            parseMiniCompose(code)
            fail("Expected ParseException for unterminated string")
        } catch (e: ParseException) {
            assertEquals(3, e.line)
            assertTrue("Column should point to end of line, got ${e.column}", e.column >= 10)
        }
    }

    @Test
    fun parse_errorReportsAccurateLineAndColumn_missingClosingBrace() {
        val code = """
            @Composable
            fun App() {
                Text("Hi")
        """.trimIndent()

        try {
            parseMiniCompose(code)
            fail("Expected ParseException for missing closing brace")
        } catch (e: ParseException) {
            assertEquals(3, e.line)
            assertNotNull(e.message)
        }
    }

    @Test
    fun parse_errorReportsAccurateLineAndColumn_badToken() {
        val code = """
            @Composable
            fun App() {
                val x = @@@
            }
        """.trimIndent()

        try {
            parseMiniCompose(code)
            fail("Expected ParseException for invalid expression")
        } catch (e: ParseException) {
            assertEquals(3, e.line)
            assertEquals(13, e.column)
        }
    }

    @Test
    fun parse_floatRangeAndColorHex() {
        val code = """
            @Composable
            fun App() {
                val r = 0f..1f
                val c = Color(0xFF2196F3)
                val v = 0.5f
                val p = (v * 100).toInt()
            }
        """.trimIndent()

        val program = parseMiniCompose(code)
        val interpreter = Interpreter(program, mutableMapOf()) {}
        val env = Environment()
        val stmts = program.findEntryPoint().body.statements
        stmts.forEach { interpreter.executeActionStatement(it, env, "App") }

        assertEquals(0f..1f, env.get("r", stmts[0].pos))
        assertEquals(50, env.get("p", stmts[3].pos))
    }
}
