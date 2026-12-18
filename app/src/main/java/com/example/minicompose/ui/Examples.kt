package com.example.minicompose.ui

data class CodeExample(
    val id: String,
    val title: String,
    val code: String,
)

object Examples {
    val counter = CodeExample(
        id = "counter",
        title = "Counter",
        code = """
@Composable
fun App() {
    var count by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Count: ${'$'}count", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = { count++ }) {
            Text("Tambah")
        }
    }
}
""".trimIndent(),
    )

    val form = CodeExample(
        id = "form",
        title = "Form",
        code = """
@Composable
fun App() {
    var name by remember { mutableStateOf("") }
    var agreed by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nama") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = agreed, onCheckedChange = { agreed = it })
            Text("Saya setuju")
        }
        if (name.isNotEmpty()) {
            Text("Halo, ${'$'}name")
        }
        Button(onClick = { name = "" }, enabled = agreed) {
            Text("Reset nama")
        }
    }
}
""".trimIndent(),
    )

    val cardAndSlider = CodeExample(
        id = "card_slider",
        title = "Card & Slider",
        code = """
@Composable
fun App() {
    var volume by remember { mutableStateOf(0.5f) }
    var dark by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Pengaturan", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Volume: ${'$'}{(volume * 100).toInt()}%")
                Slider(value = volume, onValueChange = { volume = it }, valueRange = 0f..1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mode gelap")
                    Switch(checked = dark, onCheckedChange = { dark = it })
                }
            }
        }
    }
}
""".trimIndent(),
    )

    val all: List<CodeExample> = listOf(counter, form, cardAndSlider)
    val defaultExample: CodeExample = counter
}
