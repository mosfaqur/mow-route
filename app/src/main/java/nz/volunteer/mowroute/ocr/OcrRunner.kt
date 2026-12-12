package nz.volunteer.mowroute.ocr

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import nz.volunteer.mowroute.parser.ocr.OcrBlock
import nz.volunteer.mowroute.parser.ocr.OcrBox
import nz.volunteer.mowroute.parser.ocr.OcrElement
import nz.volunteer.mowroute.parser.ocr.OcrLine
import nz.volunteer.mowroute.parser.ocr.OcrPage

/**
 * On-device Latin text recognition (ML Kit Text Recognition v2).
 * Maps ML Kit results to the parser's plain data classes; no ML Kit types leave this file.
 */
class OcrRunner(private val context: Context) : AutoCloseable {

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(uri: Uri, pageIndex: Int): OcrPage {
        val image = InputImage.fromFilePath(context, uri)
        val text = recognizer.process(image).await()
        return text.toOcrPage(pageIndex, image.width, image.height)
    }

    override fun close() {
        recognizer.close()
    }
}

internal fun Text.toOcrPage(pageIndex: Int, width: Int, height: Int): OcrPage =
    OcrPage(
        pageIndex = pageIndex,
        width = width,
        height = height,
        blocks = textBlocks.map { block ->
            OcrBlock(
                text = block.text,
                box = block.boundingBox.toOcrBox(),
                lines = block.lines.map { line ->
                    OcrLine(
                        text = line.text,
                        box = line.boundingBox.toOcrBox(),
                        confidence = line.confidence.asConfidence(),
                        angle = line.angle,
                        elements = line.elements.map { element ->
                            OcrElement(
                                text = element.text,
                                box = element.boundingBox.toOcrBox(),
                                confidence = element.confidence.asConfidence(),
                            )
                        },
                    )
                },
            )
        },
    )

private fun Rect?.toOcrBox(): OcrBox =
    if (this == null) OcrBox(0, 0, 0, 0) else OcrBox(left, top, right, bottom)

/** ML Kit reports unknown confidence as a negative number. */
private fun Float.asConfidence(): Float? = takeIf { it >= 0f }
