package nz.volunteer.mowroute.parser.sheet

import java.time.LocalDate

/** Meal & Qty cell, e.g. "MN 1 SM". Tolerates OCR confusions (0/O, 1/I/L, 5/S) and missing spaces. */
object MealCodes {
    private val strict = Regex("^(FMN|MN|FDS|DS)\\s*(\\d)\\s*(FSM|STD|SDS|SD|SM|FSD)$")

    /** Characters OCR often confuses, and what they may really be. */
    private val lookalikes = mapOf(
        '0' to "0O", 'O' to "0O",
        '1' to "1IL|", 'I' to "1IL|", 'L' to "1IL|", '|' to "1IL|",
        '5' to "5S", 'S' to "5S",
    )

    /** Returns the meal only when every plausible reading agrees, so an ambiguous cell is never guessed. */
    fun parse(raw: String): MealLine? {
        val text = raw.trim().uppercase().replace(Regex("\\s+"), " ")
        val readings = variants(text)
            .mapNotNull { strict.matchEntire(it) }
            .map { m ->
                MealLine(
                    category = MealCategory.valueOf(m.groupValues[1]),
                    quantity = m.groupValues[2].toInt(),
                    type = MealType.valueOf(m.groupValues[3]),
                )
            }
            .distinct()
        return readings.singleOrNull()
    }

    private fun variants(text: String): List<String> {
        var results = listOf(text)
        for (i in text.indices) {
            val options = lookalikes[text[i]] ?: continue
            results = results.flatMap { base ->
                options.map { option -> base.substring(0, i) + option + base.substring(i + 1) }
            }
            if (results.size > 4096) return listOf(text)
        }
        return results
    }
}

/** Label cell normalisation for OCR damage seen on the sheet. */
object LabelText {
    private val porkFish = Regex("PORK\\s*[I|/\\\\]?\\s*FISH")

    fun normalise(raw: String): String {
        var s = raw.trim().replace(Regex("\\s+"), " ")
        s = porkFish.replace(s, "PORK / FISH")
        s = s.replace(Regex("\\s*/\\s*"), " / ")
        return s
    }
}

/** "SURNAME Firstname" → ClientName. Surnames are title-cased for display: D'SOUZA → D'Souza. */
object NameParser {
    private val pattern = Regex("^([A-Z][A-Z'\\-]+)\\s+([A-Z][a-z]+)$")

    fun parse(raw: String): ClientName? {
        val m = pattern.matchEntire(raw.trim().replace(Regex("\\s+"), " ")) ?: return null
        return ClientName(firstName = m.groupValues[2], surname = titleCase(m.groupValues[1]))
    }

    internal fun titleCase(surname: String): String =
        surname.lowercase().replace(Regex("(^|['\\-])([a-z])")) { m -> m.groupValues[1] + m.groupValues[2].uppercase() }
}

data class AddressParse(val address: Address, val strippedMarks: List<String>)

/** "2 / 192 New Windsor Road New Windsor" → unit 2, number 192, street, suburb. */
object AddressParser {
    private val streetTypes = mapOf(
        "road" to "Road", "rd" to "Road",
        "street" to "Street", "st" to "Street",
        "avenue" to "Avenue", "ave" to "Avenue",
        "place" to "Place", "pl" to "Place",
        "drive" to "Drive", "dr" to "Drive",
        "terrace" to "Terrace", "tce" to "Terrace",
        "crescent" to "Crescent", "cres" to "Crescent",
        "court" to "Court", "ct" to "Court",
        "highway" to "Highway", "hwy" to "Highway",
        "boulevard" to "Boulevard", "blvd" to "Boulevard",
        "lane" to "Lane", "ln" to "Lane",
        "way" to "Way", "close" to "Close", "grove" to "Grove", "parade" to "Parade", "rise" to "Rise",
    )

    private val unitPattern = Regex("^(\\d+[A-Za-z]?)\\s*/\\s*(\\d+[A-Za-z]?)\\s+(.+)$")
    private val numberPattern = Regex("^(\\d+[A-Za-z]?)\\s+(.+)$")
    private val trailingJunk = Regex("[^A-Za-z0-9]+$")
    private val mcName = Regex("^MC([A-Z][a-z]+)$")

    fun parse(raw: String): AddressParse? {
        var text = raw.trim().replace(Regex("\\s+"), " ")
        val marks = mutableListOf<String>()
        trailingJunk.find(text)?.let { junk ->
            marks += junk.value.trim()
            text = text.removeSuffix(junk.value).trim()
        }

        val unit: String?
        val number: String
        val rest: String
        val unitMatch = unitPattern.matchEntire(text)
        if (unitMatch != null) {
            unit = unitMatch.groupValues[1]
            number = unitMatch.groupValues[2]
            rest = unitMatch.groupValues[3]
        } else {
            val numberMatch = numberPattern.matchEntire(text) ?: return null
            unit = null
            number = numberMatch.groupValues[1]
            rest = numberMatch.groupValues[2]
        }

        val tokens = rest.split(' ').filter { it.isNotBlank() }
        val typeIndex = tokens.indexOfFirst { streetTypes.containsKey(it.lowercase()) }
        val streetTokens = if (typeIndex >= 0) tokens.take(typeIndex + 1) else tokens
        val suburbTokens = if (typeIndex >= 0) tokens.drop(typeIndex + 1) else emptyList()

        val street = streetTokens.mapIndexed { i, token ->
            if (typeIndex >= 0 && i == streetTokens.lastIndex) {
                streetTypes[token.lowercase()] ?: fixName(token)
            } else {
                fixName(token)
            }
        }.joinToString(" ")

        val suburb = suburbTokens.map { fixName(it) }.joinToString(" ").ifBlank { null }

        return AddressParse(
            address = Address(unit = unit, number = number, street = street, suburb = suburb),
            strippedMarks = marks,
        )
    }

    private fun fixName(token: String): String {
        val mc = mcName.matchEntire(token)
        if (mc != null) return "Mc" + mc.groupValues[1]
        return if (token.equals("Mt", ignoreCase = true)) "Mount" else token
    }
}

data class InstructionFindings(
    val flags: Set<Flag>,
    val hints: List<String>,
    val temporary: TemporaryAddress?,
)

/** Safety flags, hints and temporary address changes from the free-text instructions. */
object InstructionAnalysis {
    private val dog = Regex("\\bdogs?\\b", RegexOption.IGNORE_CASE)
    private val caution = Regex("\\b(slippery|caution|steep|stairs|steps)\\b", RegexOption.IGNORE_CASE)
    private val hearingOrSight = Regex("\\b(deaf|hearing|sight|knock hard)\\b", RegexOption.IGNORE_CASE)
    private val addressChange = Regex(
        "ADDRESS\\s+CHANGE.*?(\\d{1,2})/(\\d{1,2})\\s*[-–]\\s*(\\d{1,2})/(\\d{1,2})",
        RegexOption.IGNORE_CASE,
    )
    private val addressChangeWord = Regex("ADDRESS\\s+CHANGE", RegexOption.IGNORE_CASE)
    private val offRoad = Regex(
        "\\boff\\s+(?:[A-Za-z']+\\s+){0,3}?(?:Rd|Road|St|Street|Ave|Avenue|Dr|Drive|Pl|Place|Lane|Ln|Crescent|Cres|Terrace|Tce|Way|Close|Court|Ct)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val byNumber = Regex("\\bby\\s*#\\s*\\d+\\b", RegexOption.IGNORE_CASE)

    fun analyse(text: String, sheetDate: LocalDate?): InstructionFindings {
        val temporary = temporary(text, sheetDate)
        val flags = buildSet {
            if (dog.containsMatchIn(text)) add(Flag.DOG)
            if (caution.containsMatchIn(text)) add(Flag.CAUTION)
            if (hearingOrSight.containsMatchIn(text)) add(Flag.HEARING_OR_SIGHT)
            if (temporary != null || addressChangeWord.containsMatchIn(text)) add(Flag.TEMPORARY_ADDRESS)
        }
        val hints = (offRoad.findAll(text) + byNumber.findAll(text))
            .sortedBy { it.range.first }
            .map { it.value.trim() }
            .distinct()
            .toList()
        return InstructionFindings(flags, hints, temporary)
    }

    /**
     * The range may cross New Year (e.g. 28/12-03/01). It is placed in the year that contains the sheet date.
     */
    internal fun temporary(text: String, sheetDate: LocalDate?): TemporaryAddress? {
        val m = addressChange.find(text) ?: return null
        val (d1, m1, d2, m2) = m.destructured
        val baseYear = sheetDate?.year ?: return null
        for (year in listOf(baseYear - 1, baseYear)) {
            val start = safeDate(year, m1.toInt(), d1.toInt()) ?: return null
            var end = safeDate(year, m2.toInt(), d2.toInt()) ?: return null
            if (end.isBefore(start)) end = end.plusYears(1)
            if (!sheetDate.isBefore(start) && !sheetDate.isAfter(end)) {
                return TemporaryAddress(start, end, coversSheetDate = true)
            }
        }
        val start = safeDate(baseYear, m1.toInt(), d1.toInt()) ?: return null
        var end = safeDate(baseYear, m2.toInt(), d2.toInt()) ?: return null
        if (end.isBefore(start)) end = end.plusYears(1)
        return TemporaryAddress(start, end, coversSheetDate = false)
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()
}
