package nz.volunteer.mowroute.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.data.RecentRun
import nz.volunteer.mowroute.data.RunEntity

private val BigButtonModifier = Modifier
    .fillMaxWidth()
    .heightIn(min = 64.dp)

private val changedFormat = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)

@Composable
fun HomeScreen(
    sheets: List<RecentRun>,
    onOpenSheet: (RunEntity) -> Unit,
    onScan: () -> Unit,
    onLoadTestImages: () -> Unit,
    onSettings: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("MOW Route", style = MaterialTheme.typography.displaySmall)
            Text(
                "Unofficial personal volunteer tool. Not a Red Cross app.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
        }
        item {
            Button(
                onClick = onScan,
                modifier = BigButtonModifier.semantics { contentDescription = "Scan delivery sheet" },
            ) {
                Text("Scan delivery sheet", style = MaterialTheme.typography.titleLarge)
            }
        }
        if (BuildConfig.DEBUG) {
            item {
                OutlinedButton(
                    onClick = onLoadTestImages,
                    modifier = BigButtonModifier.semantics { contentDescription = "Load test images" },
                ) {
                    Text("Load test images (debug)", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text("Sheets on this phone", style = MaterialTheme.typography.titleMedium)
        }
        if (sheets.isEmpty()) {
            item {
                Text(
                    "No sheets yet. Scan a delivery sheet to start.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(sheets, key = { it.run.id }) { recent ->
            SheetRow(recent, onClick = { onOpenSheet(recent.run) })
        }

        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSettings,
                modifier = BigButtonModifier.semantics { contentDescription = "Open settings" },
            ) {
                Text("Settings", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SheetRow(recent: RecentRun, onClick: () -> Unit) {
    val run = recent.run
    val open = run.status == RunEntity.STATUS_OPEN
    val reviewed = run.status == RunEntity.STATUS_REVIEWED
    val zone = ZoneId.systemDefault()
    val scanned = changedFormat.format(Instant.ofEpochMilli(run.createdAt).atZone(zone))
    val changed = changedFormat.format(Instant.ofEpochMilli(run.updatedAt).atZone(zone))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${run.routeTitle ?: "Sheet"}, ${statusLabel(run.status)}" },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(run.routeTitle ?: "Untitled sheet", style = MaterialTheme.typography.titleMedium)
            Text(
                buildString {
                    append(statusLabel(run.status))
                    append(" · ${recent.stopCount} stop${if (recent.stopCount == 1) "" else "s"}")
                    run.sheetDate?.let { append(" · sheet $it") }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (open || reviewed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Scanned $scanned · last change $changed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun statusLabel(status: String): String = when (status) {
    RunEntity.STATUS_OPEN -> "To review"
    RunEntity.STATUS_REVIEWED -> "Ready to plan and deliver"
    else -> "Finished"
}
