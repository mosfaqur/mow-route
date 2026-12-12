package nz.volunteer.mowroute.ui.scan

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.LOG_TAG
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.ocr.OcrDumpStore
import nz.volunteer.mowroute.ocr.OcrRunner
import nz.volunteer.mowroute.parser.ocr.OcrDump
import nz.volunteer.mowroute.parser.ocr.OcrPage
import nz.volunteer.mowroute.parser.sheet.CheckStatus
import nz.volunteer.mowroute.parser.sheet.OnDeviceSheetParser
import nz.volunteer.mowroute.parser.sheet.SheetDraft

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Working(val message: String) : ScanUiState
    /** [runId] is the saved review run; null only if saving failed. */
    data class Done(val summary: String, val runId: Long?, val dumpPaths: List<String>) : ScanUiState
    data class Failed(val message: String) : ScanUiState
}

class ScanViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** Pages returned by the ML Kit document scanner. Images are deleted only after OCR succeeds. */
    fun onScannerResult(pageUris: List<Uri>) {
        if (pageUris.isEmpty()) {
            _state.value = ScanUiState.Failed("The scanner returned no pages.")
            return
        }
        viewModelScope.launch {
            try {
                val pages = readPages(pageUris, "Reading page")
                val now = System.currentTimeMillis()
                val dump = OcrDump(source = "scanner", capturedAtEpochMs = now, pages = pages)
                val dumpPaths = if (BuildConfig.DEBUG) {
                    listOf(OcrDumpStore.save(getApplication(), "scan-$now.json", dump).absolutePath)
                } else {
                    emptyList()
                }
                deleteScanImages(pageUris)
                finish("Scanned ${pages.size} page(s).", pages, dumpPaths)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Scanner OCR failed: ${e.javaClass.simpleName}")
                _state.value = ScanUiState.Failed("OCR failed (${e.javaClass.simpleName}). The scan images were kept.")
            }
        }
    }

    fun onScanCancelled() {
        _state.value = ScanUiState.Idle
    }

    fun onError(message: String) {
        _state.value = ScanUiState.Failed(message)
    }

    /**
     * Debug only. Runs the same OCR path on JPEGs pushed to
     * <external files>/samples, one dump per image. Originals are kept, since they are test copies.
     */
    fun loadTestImages() {
        viewModelScope.launch {
            try {
                val dir = File(getApplication<Application>().getExternalFilesDir(null), "samples")
                // Create it from inside the app so the app owns it; a folder made by `adb shell mkdir` can be unreadable to the app.
                dir.mkdirs()
                val files = dir.listFiles { f -> f.extension.lowercase() in setOf("jpg", "jpeg") }
                    .orEmpty()
                    .sortedBy { it.name }
                if (files.isEmpty()) {
                    _state.value = ScanUiState.Failed(
                        "No test images found in ${dir.absolutePath}. Push them with adb first.",
                    )
                    return@launch
                }

                val dumpPaths = mutableListOf<String>()
                val pages = mutableListOf<OcrPage>()
                val perImage = mutableListOf<String>()
                OcrRunner(getApplication()).use { runner ->
                    files.forEachIndexed { index, file ->
                        _state.value = ScanUiState.Working("Reading test image ${index + 1} of ${files.size}…")
                        val page = runner.recognize(Uri.fromFile(file), pageIndex = 0)
                        val dump = OcrDump(
                            source = "debug-test-images",
                            capturedAtEpochMs = System.currentTimeMillis(),
                            pages = listOf(page),
                        )
                        if (BuildConfig.DEBUG) {
                            dumpPaths += OcrDumpStore
                                .save(getApplication(), "test-${file.nameWithoutExtension}.json", dump)
                                .absolutePath
                        }
                        pages += page
                        perImage += "${file.name}: ${page.lineCount()} lines"
                    }
                }
                finish(
                    "Read ${files.size} test image(s): " + perImage.joinToString("; ") + ".",
                    pages,
                    dumpPaths,
                )
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Test image OCR failed: ${e.javaClass.simpleName}")
                _state.value = ScanUiState.Failed("OCR failed (${e.javaClass.simpleName}).")
            }
        }
    }

    private suspend fun readPages(uris: List<Uri>, label: String): List<OcrPage> =
        OcrRunner(getApplication()).use { runner ->
            uris.mapIndexed { index, uri ->
                _state.value = ScanUiState.Working("$label ${index + 1} of ${uris.size}…")
                runner.recognize(uri, pageIndex = index)
            }
        }

    /** Parses the pages, saves them as a review run, and reports the outcome. */
    private suspend fun finish(summary: String, pages: List<OcrPage>, dumpPaths: List<String>) {
        val lines = pages.sumOf { it.lineCount() }
        val draft = SheetDraft.from(OnDeviceSheetParser().parse(pages))
        val runId = SheetRepository.get(getApplication()).createRun(draft, System.currentTimeMillis())
        val parse = describe(draft)
        Log.i(LOG_TAG, "OCR finished: pages=${pages.size} lines=$lines dumps=${dumpPaths.size} run=$runId $parse")
        _state.value = ScanUiState.Done(
            summary = buildString {
                append(if (lines > 0) "$summary Found $lines text line(s)." else "$summary No text found.")
                append(" ").append(parse)
            },
            runId = runId,
            dumpPaths = dumpPaths,
        )
    }

    /** Counts and totals only. Names and addresses stay on screen, never in logs. */
    private fun describe(draft: SheetDraft): String {
        val mismatches = draft.reconciliation.checks.filter { it.status == CheckStatus.MISMATCH }
        val totals = if (mismatches.isEmpty()) {
            "totals match"
        } else {
            "totals differ: " + mismatches.joinToString { "${it.label} ${it.computed} vs ${it.footer}" }
        }
        return "Parsed ${draft.clients.size} clients in ${draft.stops.size} stops; $totals."
    }

    /** Scanner images are copies in app storage. Deletes file URIs; content URIs are removed through the resolver when supported. */
    private fun deleteScanImages(uris: List<Uri>) {
        var deleted = 0
        uris.forEach { uri ->
            val ok = try {
                when (uri.scheme) {
                    "file" -> uri.path?.let { File(it).delete() } ?: false
                    else -> getApplication<Application>().contentResolver.delete(uri, null, null) > 0
                }
            } catch (_: Exception) {
                false
            }
            if (ok) deleted++
        }
        Log.i(LOG_TAG, "Deleted $deleted of ${uris.size} scan image(s)")
    }
}

private fun OcrPage.lineCount(): Int = blocks.sumOf { it.lines.size }
