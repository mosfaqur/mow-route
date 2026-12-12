package nz.volunteer.mowroute.parser.route

/** Decodes Google's encoded polyline format (precision 5), as returned by the Routes API. */
object Polyline {
    fun decode(encoded: String): List<LatLng> {
        val points = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var result = 0
            var shift = 0
            var byte: Int
            do {
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1

            result = 0
            shift = 0
            do {
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1

            points += LatLng(lat / 1e5, lng / 1e5)
        }
        return points
    }

    /** Encodes points in the same format. Used by tests to build known inputs. */
    fun encode(points: List<LatLng>): String {
        val out = StringBuilder()
        var prevLat = 0
        var prevLng = 0
        for (p in points) {
            val lat = Math.round(p.lat * 1e5).toInt()
            val lng = Math.round(p.lng * 1e5).toInt()
            encodeValue(lat - prevLat, out)
            encodeValue(lng - prevLng, out)
            prevLat = lat
            prevLng = lng
        }
        return out.toString()
    }

    private fun encodeValue(value: Int, out: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v shr 5
        }
        out.append((v + 63).toChar())
    }
}
