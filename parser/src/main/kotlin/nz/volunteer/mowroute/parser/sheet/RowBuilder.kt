package nz.volunteer.mowroute.parser.sheet

import java.time.LocalDate
import kotlin.math.abs

/**
 * Turns one row's words into a Client. Words that fail the column checks go to
 * suspectedHandwriting and never into a field.
 */
internal object RowBuilder {

    /** Words below this confidence make their column "needs review". */
    private const val REVIEW_CONFIDENCE = 0.75f

    fun build(row: RawRow, medianHeight: Float, sheetDate: LocalDate?, warnings: MutableList<String>): Client {
        val id = row.idWord.text
        val tolerance = 0.5f * medianHeight
        val suspects = mutableListOf<SuspectText>()
        val accepted = mutableMapOf<SheetColumn, List<Word>>()

        for (column in SheetColumn.values()) {
            val keep = mutableListOf<Word>()
            for (word in row.words[column].orEmpty()) {
                val reason = suspicion(word, column, medianHeight, row.idWord.cy)
                if (reason == null) keep += word else suspects += SuspectText(column, word.text, reason)
            }
            accepted[column] = keep
        }

        val rawAddress = joined(accepted[SheetColumn.ADDRESS], tolerance)
        val parsedAddress = AddressParser.parse(rawAddress)
        parsedAddress?.strippedMarks?.forEach { mark ->
            suspects += SuspectText(SheetColumn.ADDRESS, mark, "stray mark at end of address")
        }
        if (parsedAddress == null) warnings += "Client $id: address could not be read."

        val rawName = joined(accepted[SheetColumn.NAME], tolerance)
        val name = NameParser.parse(rawName)
        if (name == null) warnings += "Client $id: name is not in SURNAME Firstname form."

        val instructions = joined(accepted[SheetColumn.INSTRUCTIONS], tolerance)

        val meals = mutableListOf<MealLine>()
        val mealErrors = mutableListOf<String>()
        for (line in lines(accepted[SheetColumn.MEAL], tolerance)) {
            val text = line.joinToString(" ") { it.text }
            val meal = MealCodes.parse(text)
            if (meal != null) meals += meal else mealErrors += text
        }

        val labels = groupByGap(lines(accepted[SheetColumn.LABEL], tolerance), medianHeight)
            .map { group -> LabelText.normalise(group.joinToString(" ") { line -> line.joinToString(" ") { it.text } }) }
            .filter { it.isNotBlank() }

        val findings = InstructionAnalysis.analyse(instructions, sheetDate)

        val needsReview = SheetColumn.values()
            .filter { column -> accepted[column].orEmpty().any { (it.confidence ?: 1f) < REVIEW_CONFIDENCE } }
            .toSet()

        return Client(
            id = id,
            name = name,
            rawName = rawName,
            address = parsedAddress?.address,
            rawAddress = rawAddress,
            instructions = instructions,
            meals = meals,
            labels = labels,
            flags = findings.flags,
            hints = findings.hints,
            temporaryAddress = findings.temporary,
            suspectedHandwriting = suspects,
            needsReview = needsReview,
            mealErrors = mealErrors,
            sourcePageIndex = row.sourceIndex,
            sheetOrder = -1,
        )
    }

    /**
     * Returns why a word looks like pen marks, or null if it is accepted.
     * Two independent signals are needed, so one odd property never rejects printed text.
     */
    private fun suspicion(word: Word, column: SheetColumn, medianHeight: Float, idCy: Float): String? {
        val alphanumeric = word.text.count { it.isLetterOrDigit() }
        if (alphanumeric == 0) return null // punctuation such as "/" is structural, never suspect
        if (column == SheetColumn.ID) return "stray text in ID column"

        var score = 0
        val reasons = mutableListOf<String>()

        val confidence = word.confidence
        if (confidence != null) {
            if (confidence < 0.45f) {
                score += 2
                reasons += "very low confidence"
            } else if (confidence < 0.6f && alphanumeric >= 2) {
                score += 1
                reasons += "low confidence"
            }
        }
        if (abs(word.lineAngle) > 5f) {
            score += 2
            reasons += "tilted line"
        }
        val ratio = word.height / medianHeight
        if (ratio > 1.6f || ratio < 0.6f) {
            score += 2
            reasons += "unusual size"
        }
        when (column) {
            SheetColumn.NAME -> if (word.text.first().isLowerCase()) {
                score += 2
                reasons += "lowercase in name column"
            }
            SheetColumn.LABEL -> if (alphanumeric == 1) {
                score += 2
                reasons += "single character in label column"
            }
            SheetColumn.ADDRESS -> if (word.text.all { it.isDigit() } && abs(word.cy - idCy) > 0.6f * medianHeight) {
                score += 2
                reasons += "number below the address line"
            }
            else -> Unit
        }
        return if (score >= 2) reasons.joinToString("; ") else null
    }

    private fun lines(words: List<Word>?, tolerance: Float): List<List<Word>> =
        PageReader.groupLines(words.orEmpty(), tolerance)

    private fun joined(words: List<Word>?, tolerance: Float): String =
        lines(words, tolerance).joinToString(" ") { line -> line.joinToString(" ") { it.text } }

    /** Label lines separated by a clear vertical gap become separate labels. */
    private fun groupByGap(lines: List<List<Word>>, medianHeight: Float): List<List<List<Word>>> {
        val groups = mutableListOf<MutableList<List<Word>>>()
        var previousBottom: Float? = null
        for (line in lines.sortedBy { line -> line.minOf { it.top } }) {
            val top = line.minOf { it.top }
            val bottom = line.maxOf { it.bottom }
            val gap = previousBottom?.let { top - it }
            if (groups.isEmpty() || (gap != null && gap > 0.8f * medianHeight)) {
                groups += mutableListOf(line)
            } else {
                groups.last() += line
            }
            previousBottom = bottom
        }
        return groups
    }
}
