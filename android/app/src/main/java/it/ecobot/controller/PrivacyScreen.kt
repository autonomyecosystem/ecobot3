package it.ecobot.controller

import android.text.Html
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The same policy published on the web, bundled for use without Internet. */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val policy = remember(context) {
        val html = context.assets.open("privacy-it.html").bufferedReader().use { it.readText() }
        Html.fromHtml(html.substringAfter("<body>").substringBefore("</body>"),
            Html.FROM_HTML_MODE_COMPACT).toString().trim()
    }
    Surface(color = Paper, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = (-12).dp)) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(EcoIcons.Back, "Indietro", Modifier.size(22.dp)) }
                Eyebrow("ECOBOT-3 · NESSUN ACCOUNT, NESSUNA STATISTICA")
            }
            DisplayTitle("Informativa privacy", size = 32)
            Spacer(Modifier.height(16.dp))
            SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(policy, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp)
            }
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Torna alla scelta iniziale", color = Armor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}
