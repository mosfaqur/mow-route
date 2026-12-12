package nz.volunteer.mowroute.parser.ocr

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class OcrJsonTest {

    private fun syntheticText(): String {
        val url = javaClass.classLoader.getResource("synthetic/ocr-synthetic-page.json")
        assertNotNull("synthetic fixture missing from test resources", url)
        return url!!.readText()
    }

    @Test
    fun syntheticFixtureDecodesWithBoxesAndConfidence() {
        val dump = OcrJson.decode(syntheticText())

        assertEquals("synthetic-fixture", dump.source)
        assertEquals(1, dump.pages.size)
        val page = dump.pages.single()
        assertEquals(1700, page.width)
        assertEquals(1182, page.height)

        val lines = page.blocks.flatMap { it.lines }
        val idLine = lines.first { it.text == "1111" }
        assertEquals(176, idLine.box.top)
        assertEquals(0.92f, idLine.confidence!!, 0.0001f)

        val junk = lines.first { it.text == "rusty" }
        assertEquals(0.41f, junk.confidence!!, 0.0001f)
        assertEquals(12.0f, junk.angle!!, 0.0001f)
    }

    @Test
    fun boxCentresAreComputedFromEdges() {
        val box = OcrBox(left = 100, top = 200, right = 300, bottom = 240)
        assertEquals(200f, box.centerX, 0.0001f)
        assertEquals(220f, box.centerY, 0.0001f)
        assertEquals(40, box.height)
        assertEquals(200, box.width)
    }

    @Test
    fun encodeThenDecodeRoundTrips() {
        val original = OcrJson.decode(syntheticText())
        val again = OcrJson.decode(OcrJson.encode(original))
        assertEquals(original, again)
    }

    @Test
    fun unknownSchemaVersionIsRejected() {
        val future = syntheticText().replace("\"schemaVersion\": 1", "\"schemaVersion\": 99")
        assertThrows(IllegalArgumentException::class.java) { OcrJson.decode(future) }
    }

    /**
     * Real sheet dumps live in parser/src/test/resources/real/ (git-ignored, client data).
     * They are only decoded when present, so the suite still runs on a fresh clone.
     */
    @Test
    fun realFixturesDecodeWhenPresent() {
        val dir = File("src/test/resources/real")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        assumeTrue("no real fixtures on this machine", files.isNotEmpty())

        files.forEach { file ->
            val dump = OcrJson.decode(file.readText())
            assertFalse("${file.name} has no pages", dump.pages.isEmpty())
            assertTrue("${file.name} has no text", dump.pages.any { p -> p.blocks.isNotEmpty() })
        }
    }
}
