package it.ecobot.controller

import android.text.Html
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The same policy published on the web, bundled for use without Internet. */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val policy = remember(context) {
        val html = context.assets.open("privacy-it.html").bufferedReader().use { it.readText() }
        Html.fromHtml(html.substringAfter("<body>").substringBefore("</body>"),
            Html.FROM_HTML_MODE_COMPACT).toString().trim()
    }
    Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize().padding(24.dp)) {
            Text("Informativa privacy", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(policy, style = MaterialTheme.typography.bodyLarge)
            }
            TextButton(onClick = onBack) { Text("Torna alla scelta iniziale") }
        }
    }
}
