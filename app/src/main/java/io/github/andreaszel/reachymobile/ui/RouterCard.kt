package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.router.LayaHost
import io.github.andreaszel.reachymobile.router.LayaLog
import io.github.andreaszel.reachymobile.router.LayaRouter
import io.github.andreaszel.reachymobile.router.LayaSequence
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// Laya model state and recent routing decisions
@Composable
fun RouterCard() {
    val context = LocalContext.current
    val decisions by LayaLog.decisions.collectAsStateWithLifecycle()
    val status by LayaLog.status.collectAsStateWithLifecycle()
    val files = remember { LayaHost.files(context) }
    val present = remember(decisions, status) { files.present }
    val timeFormat = DateFormat.getTimeInstance(DateFormat.MEDIUM)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Routing", style = MaterialTheme.typography.labelLarge)
            Text(text = "Laya: ${files.model.path}, ${files.tokenizer.name}" + if (present) "" else " (missing, keyword routing only)", style = MaterialTheme.typography.bodySmall, color = if (present) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            Text(text = "$status · gate ${LayaRouter.DEFAULT_THRESHOLD}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (decisions.isEmpty()) Text(text = "No decisions yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            decisions.forEach { entry ->
                val decision = entry.decision
                Column {
                    Text(text = "\"${decision.text}\" -> ${decision.route.name.lowercase()} (${if (decision.byLaya) "Laya" else "keyword"})", style = MaterialTheme.typography.bodyLarge)
                    decision.probabilities?.let { probs -> Text(text = LayaSequence.OPTIONS.zip(probs).joinToString("  ") { (option, p) -> String.format(Locale.ROOT, "%s %.2f", option.name, p) }, style = MaterialTheme.typography.bodySmall) }
                    decision.fallbackReason?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Text(text = "${timeFormat.format(Date(entry.atMillis))} · ${decision.tookMs} ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
