package nz.volunteer.mowroute.ocr

import android.content.Context
import java.io.File
import nz.volunteer.mowroute.parser.ocr.OcrDump
import nz.volunteer.mowroute.parser.ocr.OcrJson

/**
 * Debug-only OCR dumps for building parser fixtures. Written to app-private storage
 * (filesDir/ocr-dumps), so they can be read with `adb exec-out run-as <package>`.
 * Callers must check BuildConfig.DEBUG before calling; release builds never write dumps.
 */
object OcrDumpStore {
    private const val DIR = "ocr-dumps"

    fun save(context: Context, fileName: String, dump: OcrDump): File {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(OcrJson.encode(dump))
        return file
    }
}
