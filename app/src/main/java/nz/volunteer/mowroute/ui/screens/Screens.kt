package nz.volunteer.mowroute.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nz.volunteer.mowroute.BuildConfig

private val BigButtonModifier = Modifier
    .fillMaxWidth()
    .heightIn(min = 64.dp)

@Composable
fun HomeScreen(
    openRunId: Long?,
    onResume: (Long) -> Unit,
    onScan: () -> Unit,
    onLoadTestImages: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("MOW Route", style = MaterialTheme.typography.displaySmall)
        Text(
            "Unofficial personal volunteer tool. Not a Red Cross app.",
            style = MaterialTheme.typography.bodyMedium,
        )
        openRunId?.let { id ->
            Button(
                onClick = { onResume(id) },
                modifier = BigButtonModifier.semantics { contentDescription = "Resume sheet review" },
            ) {
                Text("Resume sheet review", style = MaterialTheme.typography.titleLarge)
            }
        }
        Button(
            onClick = onScan,
            modifier = BigButtonModifier.semantics { contentDescription = "Scan delivery sheet" },
        ) {
            Text("Scan delivery sheet", style = MaterialTheme.typography.titleLarge)
        }
        if (BuildConfig.DEBUG) {
            OutlinedButton(
                onClick = onLoadTestImages,
                modifier = BigButtonModifier.semantics { contentDescription = "Load test images" },
            ) {
                Text("Load test images (debug)", style = MaterialTheme.typography.titleLarge)
            }
        }
        OutlinedButton(
            onClick = onSettings,
            modifier = BigButtonModifier.semantics { contentDescription = "Open settings" },
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun PlaceholderScreen(title: String, body: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(body, style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onBack,
            modifier = BigButtonModifier.semantics { contentDescription = "Back" },
        ) {
            Text("Back", style = MaterialTheme.typography.titleLarge)
        }
    }
}
