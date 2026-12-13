package nz.volunteer.mowroute.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.RecentRun
import nz.volunteer.mowroute.data.RunEntity
import nz.volunteer.mowroute.ui.theme.MowTheme

private val BigButtonModifier = Modifier
    .fillMaxWidth()
    .heightIn(min = 60.dp)

private val changedFormat = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)

@Composable
fun HomeScreen(
    sheets: List<RecentRun>,
    onOpenSheet: (RunEntity) -> Unit,
    onScan: () -> Unit,
    onDeleteSheet: (RunEntity) -> Unit,
    onSettings: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<RunEntity?>(null) }

    Scaffold(
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_red_cross),
                                contentDescription = null,
                                tint = Color(0xFFC8102E),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "MOW Route",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "New Zealand Red Cross · Meals on Wheels",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onSettings,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Open settings" },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_settings), contentDescription = null)
                    }
                }
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Button(
                    onClick = onScan,
                    modifier = BigButtonModifier.semantics { contentDescription = "Scan delivery sheet" },
                ) {
                    Text("Scan delivery sheet", style = MaterialTheme.typography.titleLarge)
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sheets on this phone",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (sheets.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            "No sheets yet. Scan a delivery sheet to start.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            items(sheets, key = { it.run.id }) { recent ->
                SheetRow(
                    recent = recent,
                    onClick = { onOpenSheet(recent.run) },
                    onDelete = { pendingDelete = recent.run },
                )
            }
        }
    }

    pendingDelete?.let { run ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this sheet?") },
            text = {
                Text("\"${run.routeTitle ?: "Untitled sheet"}\" and its delivery record will be removed from this phone.")
            },
            confirmButton = {
                TextButton(onClick = { onDeleteSheet(run); pendingDelete = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SheetRow(
    recent: RecentRun,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val run = recent.run
    val mowColors = MowTheme.colors
    val zone = ZoneId.systemDefault()
    val scanned = changedFormat.format(Instant.ofEpochMilli(run.createdAt).atZone(zone))
    val changed = changedFormat.format(Instant.ofEpochMilli(run.updatedAt).atZone(zone))

    val (pillBg, pillFg) = when (run.status) {
        RunEntity.STATUS_OPEN -> mowColors.warningBg to mowColors.warningFg
        RunEntity.STATUS_REVIEWED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        else -> mowColors.successBg to mowColors.successFg
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onClick)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${run.routeTitle ?: "Untitled sheet"}, ${statusLabel(run.status)}, ${recent.stopCount} stops"
                    }
                    .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    run.routeTitle ?: "Untitled sheet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(color = pillBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            statusLabel(run.status),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = pillFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        buildString {
                            append("${recent.stopCount} stop${if (recent.stopCount == 1) "" else "s"}")
                            run.sheetDate?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "Scanned $scanned · changed $changed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .padding(top = 4.dp, end = 4.dp)
                    .size(48.dp)
                    .semantics { contentDescription = "Delete ${run.routeTitle ?: "sheet"}" },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun statusLabel(status: String): String = when (status) {
    RunEntity.STATUS_OPEN -> "To review"
    RunEntity.STATUS_REVIEWED -> "Ready to plan"
    else -> "Finished"
}
