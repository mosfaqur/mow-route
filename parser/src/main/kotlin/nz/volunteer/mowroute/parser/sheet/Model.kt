package nz.volunteer.mowroute.parser.sheet

import java.time.LocalDate
import kotlinx.serialization.Serializable
import nz.volunteer.mowroute.parser.ocr.OcrPage

@Serializable
enum class MealCategory { MN, FMN, DS, FDS }

@Serializable
enum class MealType { STD, SM, FSM, SDS, SD, FSD }

@Serializable
enum class SheetColumn { ID, ADDRESS, NAME, INSTRUCTIONS, MEAL, LABEL }

@Serializable
enum class Flag { DOG, CAUTION, HEARING_OR_SIGHT, TEMPORARY_ADDRESS }

@Serializable
enum class CheckStatus { OK, MISMATCH, NOT_READ }

@Serializable
data class MealLine(val category: MealCategory, val quantity: Int, val type: MealType)

@Serializable
data class TemporaryAddress(
    @Serializable(with = LocalDateSerializer::class) val start: LocalDate,
    @Serializable(with = LocalDateSerializer::class) val end: LocalDate,
    /** True when the sheet's delivery date falls inside the address-change range. */
    val coversSheetDate: Boolean,
)

@Serializable
data class Address(
    val unit: String?,
    val number: String,
    val street: String,
    val suburb: String?,
) {
    /** Two clients share a stop when their keys match. */
    val key: String
        get() = listOfNotNull(unit, number, street.lowercase(), suburb?.lowercase()).joinToString("|")

    val display: String
        get() {
            val head = (if (unit != null) "$unit/" else "") + number + " " + street
            return if (suburb != null) "$head, $suburb" else head
        }

    val geocodeQuery: String
        get() = "$display, Auckland, New Zealand"
}

@Serializable
data class ClientName(val firstName: String, val surname: String) {
    val display: String
        get() = "$firstName $surname"
}

/** Text that failed the column checks. Kept, never silently dropped, so the review screen can show it struck through. */
@Serializable
data class SuspectText(val column: SheetColumn, val text: String, val reason: String)

@Serializable
data class Client(
    val id: String,
    val name: ClientName?,
    val rawName: String,
    val address: Address?,
    val rawAddress: String,
    val instructions: String,
    val meals: List<MealLine>,
    val labels: List<String>,
    val flags: Set<Flag>,
    val hints: List<String>,
    val temporaryAddress: TemporaryAddress?,
    val suspectedHandwriting: List<SuspectText>,
    /** Columns containing text OCR was unsure about. */
    val needsReview: Set<SheetColumn>,
    val mealErrors: List<String>,
    val sourcePageIndex: Int,
    val sheetOrder: Int,
)

@Serializable
data class Stop(
    val address: Address?,
    val rawAddress: String,
    val clients: List<Client>,
    val sheetOrder: Int,
)

@Serializable
data class TotalCheck(val label: String, val footer: Int?, val computed: Int, val status: CheckStatus)

data class Reconciliation(val checks: List<TotalCheck>) {
    val matches: Boolean
        get() = checks.none { it.status == CheckStatus.MISMATCH }
}

@Serializable
data class RouteHeader(
    val routeTitle: String?,
    val kitchen: String?,
    @Serializable(with = LocalDateSerializer::class) val sheetDate: LocalDate?,
)

@Serializable
data class PageRef(val sourceIndex: Int, val pageNumber: Int?, val totalPages: Int?)

data class ParsedSheet(
    val header: RouteHeader,
    val pages: List<PageRef>,
    val clients: List<Client>,
    val stops: List<Stop>,
    val reconciliation: Reconciliation,
    val warnings: List<String>,
)

/** Turns OCR output of one or more sheet images into structured clients and stops. Pure Kotlin. */
interface SheetParser {
    fun parse(pages: List<OcrPage>): ParsedSheet
}
