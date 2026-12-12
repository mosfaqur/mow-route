package nz.volunteer.mowroute.ui.scan

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.R

private val BigButtonModifier = Modifier
    .fillMaxWidth()
    .heightIn(min = 60.dp)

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

    val busy = state is ScanUiState.Working

    Scaffold(
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !busy,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Back" },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                    Text(
                        "Scan delivery sheet",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .navigationBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Scan 1 to 3 pages of the printed sheet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Lay the pages flat in good light and capture them in order. Photos stay on this phone and are deleted once read.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (val s = state) {
                ScanUiState.Idle -> Unit
                is ScanUiState.Working -> {
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(s.message, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                is ScanUiState.Done -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Sheet read", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                    }
                }
                is ScanUiState.Failed -> Card(Modifier.fillMaxWidth()) {
                    Text(
                        s.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            val startAction: () -> Unit = {
                activity?.let { act ->
                    scope.launch {
                        try {
                            val sender = scanner.getStartScanIntent(act).await()
                            scannerLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        } catch (e: Exception) {
                            vm.onError("Scanner unavailable (${e.javaClass.simpleName}). Check Google Play services.")
                        }
                    }
                }
            }

            if (state is ScanUiState.Done) {
                OutlinedButton(
                    enabled = !busy && activity != null,
                    onClick = startAction,
                    modifier = BigButtonModifier.semantics { contentDescription = "Start scanning" },
                ) {
                    Text("Scan again", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Button(
                    enabled = !busy && activity != null,
                    onClick = startAction,
                    modifier = BigButtonModifier.semantics { contentDescription = "Start scanning" },
                ) {
                    Text("Start scanning", style = MaterialTheme.typography.titleLarge)
                }
            }

            if (BuildConfig.DEBUG) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { vm.loadTestImages() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Load test images" },
                ) {
                    Text("Load test images (debug)", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
