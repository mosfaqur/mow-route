package nz.volunteer.mowroute.parser.route

import nz.volunteer.mowroute.parser.sheet.Address

/** What a place search returned for one address. */
data class GeocodeCandidate(val formattedAddress: String, val location: LatLng)

enum class GeocodeStatus { OK, CHECK, NOT_FOUND }

data class GeocodeJudgement(val status: GeocodeStatus, val reason: String?)

object GeocodeRules {

    /**
     * Accepts a result only when it is in Auckland and its text contains the house number and the first word
     * of the street. Anything else is "check on map": the user confirms or drags the pin.
     */
    fun judge(address: Address, candidate: GeocodeCandidate?): GeocodeJudgement {
        if (candidate == null) return GeocodeJudgement(GeocodeStatus.NOT_FOUND, "No match found.")
        if (!Geo.inAuckland(candidate.location)) {
            return GeocodeJudgement(GeocodeStatus.CHECK, "The match is outside Auckland.")
        }
        val text = candidate.formattedAddress.lowercase()
        val numberOk = Regex("""(^|[^0-9])${Regex.escape(address.number.lowercase())}($|[^0-9])""").containsMatchIn(text)
        val streetWord = address.street.lowercase().substringBefore(' ')
        val streetOk = streetWord.isNotEmpty() && text.contains(streetWord)
        return when {
            numberOk && streetOk -> GeocodeJudgement(GeocodeStatus.OK, null)
            else -> GeocodeJudgement(GeocodeStatus.CHECK, "The match does not clearly show ${address.number} ${address.street}.")
        }
    }
}
