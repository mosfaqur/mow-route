package nz.volunteer.mowroute.parser.ocr

import kotlinx.serialization.json.Json

/** JSON codec for OCR dumps. Used by the app's debug dump and by parser fixtures. */
object OcrJson {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(dump: OcrDump): String = json.encodeToString(OcrDump.serializer(), dump)

    fun decode(text: String): OcrDump {
        val dump = json.decodeFromString(OcrDump.serializer(), text)
        require(dump.schemaVersion == OCR_SCHEMA_VERSION) {
            "Unsupported OCR schema version ${dump.schemaVersion}, expected $OCR_SCHEMA_VERSION"
        }
        return dump
    }
}
