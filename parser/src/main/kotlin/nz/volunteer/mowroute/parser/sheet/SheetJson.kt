package nz.volunteer.mowroute.parser.sheet

import kotlinx.serialization.json.Json
import nz.volunteer.mowroute.parser.route.RunPlan

/** Storage format for a run. Unknown keys are ignored so older saves still open after a model change. */
object SheetJson {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeMeta(meta: SheetMeta): String = json.encodeToString(SheetMeta.serializer(), meta)
    fun decodeMeta(text: String): SheetMeta = json.decodeFromString(SheetMeta.serializer(), text)

    fun encodeStop(stop: Stop): String = json.encodeToString(Stop.serializer(), stop)
    fun decodeStop(text: String): Stop = json.decodeFromString(Stop.serializer(), text)

    fun encodePlan(plan: RunPlan): String = json.encodeToString(RunPlan.serializer(), plan)
    fun decodePlan(text: String): RunPlan = json.decodeFromString(RunPlan.serializer(), text)
}
