package nz.volunteer.mowroute.data

import android.content.Context
import androidx.room.Room
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import nz.volunteer.mowroute.parser.sheet.SheetDraft
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.sheet.Stop
import nz.volunteer.mowroute.parser.route.RunPlan
import nz.volunteer.mowroute.parser.sheet.SheetJson

/** A stop with the key used everywhere else (its address key). */
data class RouteStop(val key: String, val stop: Stop)

/** Outcome, timing, and optional follow-up note captured at a drop-off point. */
data class DeliveryRecord(
    val outcome: DeliveryOutcome,
    val recordedAt: Long,
    val mealOutMinutes: Int?,
    val followUpNote: String? = null,
)

/** Saves and loads review runs. Logs nothing: rows hold client data. */
class SheetRepository private constructor(
    private val dao: SheetDao,
    private val appContext: Context,
) {
    private val reportsDir: File get() = File(appContext.filesDir, "reports")
    private val mealTimers = MealTimerStore(appContext)

    /** Id of the newest run still under review, or null when there is none. */
    fun observeOpenRunId(): Flow<Long?> =
        dao.observeLatestRun(RunEntity.STATUS_OPEN).map { it?.id }

    suspend fun createRun(draft: SheetDraft, now: Long): Long {
        val run = RunEntity(
            createdAt = now,
            updatedAt = now,
            status = RunEntity.STATUS_OPEN,
            routeTitle = draft.header.routeTitle,
            sheetDate = draft.header.sheetDate?.toString(),
            metaJson = SheetJson.encodeMeta(draft.meta),
        )
        val id = dao.insertRun(run)
        dao.replaceStops(id, draft.stops.toEntities(id))
        return id
    }

    suspend fun loadDraft(runId: Long): SheetDraft? {
        val run = dao.run(runId) ?: return null
        val stops = dao.stops(runId).map { SheetJson.decodeStop(it.stopJson) }
        return SheetDraft(SheetJson.decodeMeta(run.metaJson), stops)
    }

    suspend fun saveDraft(runId: Long, draft: SheetDraft, now: Long) {
        val run = dao.run(runId) ?: return
        dao.updateRun(run.copy(updatedAt = now, routeTitle = draft.header.routeTitle, metaJson = SheetJson.encodeMeta(draft.meta)))
        dao.replaceStops(runId, draft.stops.toEntities(runId))
    }

    /** Review finished: the sheet is ready to plan and deliver. */
    suspend fun markReviewed(runId: Long, now: Long) {
        val run = dao.run(runId) ?: return
        dao.updateRun(run.copy(status = RunEntity.STATUS_REVIEWED, updatedAt = now))
    }

    suspend fun markDone(runId: Long, now: Long) {
        val run = dao.run(runId) ?: return
        dao.updateRun(run.copy(status = RunEntity.STATUS_DONE, updatedAt = now))
    }

    /**
     * Records the hub pickup. Only the first pickup is kept, so reopening Delivery does not move it.
     * Returns true when this call set the pickup time.
     */
    suspend fun markPickedUp(runId: Long, now: Long): Boolean {
        val run = dao.run(runId) ?: return false
        if (run.pickedUpAt != null) return false
        dao.updateRun(run.copy(pickedUpAt = now, updatedAt = now))
        return true
    }

    suspend fun runInfo(runId: Long): RunEntity? = dao.run(runId)

    /** Sheets, open or finished, shown on Home, newest first. */
    fun observeRecentRuns(limit: Int = 20): Flow<List<RecentRun>> = dao.observeRecentRuns(limit)

    /**
     * Deletes sheets last changed before [cutoff], open or finished. Client data does not outlive the retention
     * period. Returns how many sheets were removed.
     */
    suspend fun purgeRunsBefore(cutoff: Long): Int {
        val ids = dao.runIdsUpdatedBefore(cutoff)
        ids.forEach { discard(it) }
        return ids.size
    }

    /** Deletes every stored sheet and any generated PDF reports now. Used by Settings. */
    suspend fun deleteAllRuns(): Int {
        val ids = dao.allRunIds()
        ids.forEach { discard(it) }
        withContext(Dispatchers.IO) {
            reportsDir.listFiles()?.forEach { it.delete() }
        }
        return ids.size
    }

    suspend fun discard(runId: Long) {
        withContext(Dispatchers.IO) {
            File(reportsDir, runId.toString()).deleteRecursively()
            reportsDir.listFiles { f -> f.isFile && (f.name == "run-$runId.pdf" || f.name.startsWith("run-$runId-")) }
                ?.forEach { it.delete() }
        }
        mealTimers.clear(runId)
        dao.deleteRunCompletely(runId)
    }

    fun observeOutcomes(runId: Long): Flow<Map<String, DeliveryOutcome>> =
        dao.observeDeliveries(runId).map { rows ->
            rows.associate { it.stopKey to DeliveryOutcome.valueOf(it.outcome) }
        }

    fun observeDeliveryRecords(runId: Long): Flow<Map<String, DeliveryRecord>> =
        dao.observeDeliveries(runId).map { rows ->
            rows.associate {
                it.stopKey to DeliveryRecord(
                    outcome = DeliveryOutcome.valueOf(it.outcome),
                    recordedAt = it.recordedAt,
                    mealOutMinutes = it.mealOutMinutes,
                    followUpNote = it.followUpNote,
                )
            }
        }

    suspend fun recordOutcome(
        runId: Long,
        stopKey: String,
        outcome: DeliveryOutcome,
        now: Long,
        mealOutMinutes: Int? = null,
        followUpNote: String? = null,
    ) {
        dao.putDelivery(DeliveryEntity(runId, stopKey, outcome.name, now, mealOutMinutes, followUpNote?.trim()?.takeIf { it.isNotEmpty() }))
    }

    /** Undoes the most recent outcome of the run. Returns the stop key it cleared, or null when there was none. */
    suspend fun undoLastOutcome(runId: Long): String? {
        val last = dao.lastDelivery(runId) ?: return null
        dao.deleteDelivery(runId, last.stopKey)
        return last.stopKey
    }

    /**
     * The run's stops in delivery order: the saved plan's order, then any stop the plan does not list (in sheet
     * order). Stops without a readable address are left out; the Plan screen reports them.
     */
    suspend fun orderedStops(runId: Long): List<RouteStop> {
        val draft = loadDraft(runId) ?: return emptyList()
        val plan = loadPlan(runId)
        val byKey = draft.stops.mapNotNull { stop -> stop.address?.key?.let { RouteStop(it, stop) } }.associateBy { it.key }
        val planned = plan?.order.orEmpty().mapNotNull { byKey[it] }
        val rest = byKey.values.filter { r -> planned.none { it.key == r.key } }
        return planned + rest
    }

    suspend fun loadPlan(runId: Long): RunPlan? =
        dao.run(runId)?.planJson?.let { runCatching { SheetJson.decodePlan(it) }.getOrNull() }

    suspend fun savePlan(runId: Long, plan: RunPlan?, now: Long) {
        dao.setPlan(runId, plan?.let { SheetJson.encodePlan(it) }, now)
    }

    suspend fun locations(keys: Collection<String>): Map<String, LocationEntity> =
        if (keys.isEmpty()) emptyMap() else dao.locations(keys.toList()).associateBy { it.addressKey }

    suspend fun putLocation(location: LocationEntity) = dao.putLocation(location)

    /** Records the user's order as "My usual". Keys not in [keysInOrder] keep their old rank. */
    suspend fun saveUsualRanks(keysInOrder: List<String>, now: Long) {
        keysInOrder.forEachIndexed { rank, key ->
            val existing = locations(listOf(key))[key]
            if (existing != null) {
                dao.putLocation(existing.copy(lastRank = rank, updatedAt = now))
            }
        }
    }

    private fun List<Stop>.toEntities(runId: Long): List<StopEntity> =
        mapIndexed { index, stop -> StopEntity(runId, index, SheetJson.encodeStop(stop)) }

    companion object {
        @Volatile
        private var instance: SheetRepository? = null

        fun get(context: Context): SheetRepository =
            instance ?: synchronized(this) {
                instance ?: run {
                    val appCtx = context.applicationContext
                    val db = Room.databaseBuilder(
                        appCtx,
                        SheetDatabase::class.java,
                        "sheets.db",
                    ).addMigrations(
                        SheetDatabase.MIGRATION_1_2,
                        SheetDatabase.MIGRATION_2_3,
                        SheetDatabase.MIGRATION_3_4,
                        SheetDatabase.MIGRATION_4_5,
                        SheetDatabase.MIGRATION_5_6,
                    ).build()
                    SheetRepository(db.sheetDao(), appCtx).also { instance = it }
                }
            }
    }
}
