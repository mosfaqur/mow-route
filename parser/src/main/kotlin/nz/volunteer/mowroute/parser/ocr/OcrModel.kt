package nz.volunteer.mowroute.parser.ocr

import kotlinx.serialization.Serializable

/**
 * Plain-data model of OCR output. The app maps ML Kit results into these classes,
 * so the parser never depends on Android or ML Kit types.
 *
 * Coordinates are pixels in the source image, origin top-left.
 */
const val OCR_SCHEMA_VERSION = 1

@Serializable
data class OcrBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val height: Int get() = bottom - top
    val width: Int get() = right - left
}

@Serializable
data class OcrElement(
    val text: String,
    val box: OcrBox,
    val confidence: Float? = null,
)

@Serializable
data class OcrLine(
    val text: String,
    val box: OcrBox,
    val confidence: Float? = null,
    val angle: Float? = null,
    val elements: List<OcrElement> = emptyList(),
)

@Serializable
data class OcrBlock(
    val text: String,
    val box: OcrBox,
    val lines: List<OcrLine> = emptyList(),
)

/** One image of a delivery sheet. [pageIndex] is only the capture order; the sheet's own "Page N of M" text is authoritative. */
@Serializable
data class OcrPage(
    val pageIndex: Int,
    val width: Int,
    val height: Int,
    val blocks: List<OcrBlock> = emptyList(),
)

/** A dump of one capture: the scanner batch, or one debug test image. Holds no client names or addresses beyond the OCR text itself. */
@Serializable
data class OcrDump(
    val schemaVersion: Int = OCR_SCHEMA_VERSION,
    val source: String,
    val capturedAtEpochMs: Long,
    val pages: List<OcrPage>,
)
