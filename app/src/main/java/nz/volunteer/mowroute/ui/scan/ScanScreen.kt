package nz.volunteer.mowroute.ui.scan

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import nz.volunteer.mowroute.BuildConfig

private val BigButtonModifier = Modifier
    .fillMaxWidth()
    .heightIn(min = 64.dp)

@Composable
fun ScanScreen(
    startWithTestImages: Boolean,
    onBack: () -> Unit,
    onReview: (Long) -> Unit,
    vm: ScanViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()

    val scanner = remember {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(5)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build(),
        )
    }

    val scannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pages = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty()
            vm.onScannerResult(pages.map { it.imageUri })
        } else {
            vm.onScanCancelled()
        }
    }

    LaunchedEffect(startWithTestImages) {
        if (startWithTestImages && BuildConfig.DEBUG) vm.loadTestImages()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("Scan delivery sheet", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Scan 1 to 3 pages of the printed sheet. The scan stays on this phone.",
            style = MaterialTheme.typography.bodyLarge,
        )

        when (val s = state) {
            ScanUiState.Idle -> Unit
            is ScanUiState.Working -> {
                CircularProgressIndicator()
                Text(s.message, style = MaterialTheme.typography.bodyLarge)
            }
            is ScanUiState.Done -> {
                Text(s.summary, style = MaterialTheme.typography.bodyLarge)
                s.dumpPaths.forEach { path ->
                    Text("Debug dump: $path", style = MaterialTheme.typography.bodySmall)
                }
                s.runId?.let { runId ->
                    Button(
                        onClick = { onReview(runId) },
                        modifier = BigButtonModifier.semantics { contentDescription = "Review sheet" },
                    ) {
                        Text("Review sheet", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            is ScanUiState.Failed -> Text(
                s.message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }

        val busy = state is ScanUiState.Working

        Button(
            enabled = !busy && activity != null,
            onClick = {
                val act = activity ?: return@Button
                scope.launch {
                    try {
                        val sender = scanner.getStartScanIntent(act).await()
                        scannerLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } catch (e: Exception) {
                        vm.onError("Scanner unavailable (${e.javaClass.simpleName}). Check Google Play services.")
                    }
                }
            },
            modifier = BigButtonModifier.semantics { contentDescription = "Start scanning" },
        ) {
            Text("Start scanning", style = MaterialTheme.typography.titleLarge)
        }

        if (BuildConfig.DEBUG) {
            OutlinedButton(
                enabled = !busy,
                onClick = { vm.loadTestImages() },
                modifier = BigButtonModifier.semantics { contentDescription = "Load test images" },
            ) {
                Text("Load test images (debug)", style = MaterialTheme.typography.titleLarge)
            }
        }

        OutlinedButton(
            onClick = onBack,
            enabled = !busy,
            modifier = BigButtonModifier.semantics { contentDescription = "Back" },
        ) {
            Text("Back", style = MaterialTheme.typography.titleLarge)
        }
    }
}
