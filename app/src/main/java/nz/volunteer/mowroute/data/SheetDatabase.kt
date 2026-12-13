package nz.volunteer.mowroute.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One scanned sheet being reviewed. Client data stays in this app's private storage (no backup). */
/** A sheet as listed on Home: the run plus how many stops it has. */
data class RecentRun(
    @Embedded val run: RunEntity,
    val stopCount: Int,
)

@Entity(tableName = "runs", indices = [Index("status")])
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    /** [STATUS_OPEN] while being reviewed; [STATUS_REVIEWED] once review is finished, ready to plan and deliver; [STATUS_DONE] after delivery is finished. */
    val status: String,
    val routeTitle: String?,
    val sheetDate: String?,
    /** Header, pages, printed footer totals and warnings (see SheetMeta). */
    val metaJson: String,
    /** The saved route plan (see RunPlan), or null before one is made. Added in version 2. */
    val planJson: String? = null,
    /** When the bags were picked up at the hub (first open of Delivery). Added in version 5. */
    val pickedUpAt: Long? = null,
) {
    companion object {
        const val STATUS_OPEN = "OPEN"
        const val STATUS_REVIEWED = "REVIEWED"
        const val STATUS_DONE = "DONE"
    }
}

/** One stop of a run. Position is the order on screen. The stop itself (with its clients) is stored as JSON. */
@Entity(
    tableName = "stops",
    primaryKeys = ["runId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class StopEntity(
    val runId: Long,
    val position: Int,
    val stopJson: String,
)

/**
 * Where an address is on the map. One row per address key, shared by all runs, so repeat addresses are not
 * searched again. [status] is OK, CHECK, NOT_FOUND, or MANUAL (the user placed or confirmed the pin).
 * [lastRank] is the position in the user's last saved order, for "My usual" ordering.
 */
@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey val addressKey: String,
    val lat: Double?,
    val lng: Double?,
    val formatted: String?,
    val status: String,
    val lastRank: Int?,
    val updatedAt: Long,
) {
    companion object {
        const val OK = "OK"
        const val CHECK = "CHECK"
        const val NOT_FOUND = "NOT_FOUND"
        const val MANUAL = "MANUAL"
    }
}

/** What happened at one stop of a run. The latest outcome for a stop wins; clearing it is an undo. */
@Entity(
    tableName = "deliveries",
    primaryKeys = ["runId", "stopKey"],
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DeliveryEntity(
    val runId: Long,
    val stopKey: String,
    /** A DeliveryOutcome name. */
    val outcome: String,
    val recordedAt: Long,
    /** Whole minutes the meals had been out since the run's meal timer started, or null if timer wasn't active. */
    val mealOutMinutes: Int? = null,
    /** Optional follow-up tags or short driver note (e.g. unsighted, unwell, hard to find). Added in version 6. */
    val followUpNote: String? = null,
)

@Dao
abstract class SheetDao {

    @Query("SELECT * FROM deliveries WHERE runId = :runId")
    abstract fun observeDeliveries(runId: Long): Flow<List<DeliveryEntity>>

    @Query("SELECT * FROM deliveries WHERE runId = :runId ORDER BY recordedAt DESC LIMIT 1")
    abstract suspend fun lastDelivery(runId: Long): DeliveryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putDelivery(delivery: DeliveryEntity)

    @Query("DELETE FROM deliveries WHERE runId = :runId AND stopKey = :stopKey")
    abstract suspend fun deleteDelivery(runId: Long, stopKey: String)

    @Query("DELETE FROM deliveries WHERE runId = :runId")
    abstract suspend fun deleteDeliveries(runId: Long)

    /** Removes a run and everything it holds. Done explicitly, so it does not depend on foreign-key cascades. */
    @Transaction
    open suspend fun deleteRunCompletely(runId: Long) {
        deleteDeliveries(runId)
        deleteStops(runId)
        deleteRun(runId)
    }

    @Query("SELECT * FROM locations WHERE addressKey IN (:keys)")
    abstract suspend fun locations(keys: List<String>): List<LocationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putLocation(location: LocationEntity)

    @Query("UPDATE runs SET planJson = :json, updatedAt = :now WHERE id = :runId")
    abstract suspend fun setPlan(runId: Long, json: String?, now: Long)

    @Insert
    abstract suspend fun insertRun(run: RunEntity): Long

    @Update
    abstract suspend fun updateRun(run: RunEntity)

    @Query("SELECT * FROM runs WHERE id = :id")
    abstract suspend fun run(id: Long): RunEntity?

    @Query("SELECT * FROM runs WHERE status = :status ORDER BY updatedAt DESC LIMIT 1")
    abstract fun observeLatestRun(status: String): Flow<RunEntity?>

    @Query("SELECT * FROM stops WHERE runId = :runId ORDER BY position")
    abstract suspend fun stops(runId: Long): List<StopEntity>

    @Insert
    abstract suspend fun insertStops(stops: List<StopEntity>)

    @Query("DELETE FROM stops WHERE runId = :runId")
    abstract suspend fun deleteStops(runId: Long)

    @Query("DELETE FROM runs WHERE id = :id")
    abstract suspend fun deleteRun(id: Long)

    /** Sheets (open or finished) last changed before [cutoff]. */
    @Query("SELECT id FROM runs WHERE updatedAt < :cutoff")
    abstract suspend fun runIdsUpdatedBefore(cutoff: Long): List<Long>

    /** Newest sheets first, open and finished, with their stop counts, for the list on Home. */
    @Query(
        "SELECT r.*, (SELECT COUNT(*) FROM stops s WHERE s.runId = r.id) AS stopCount " +
            "FROM runs r ORDER BY r.updatedAt DESC LIMIT :limit",
    )
    abstract fun observeRecentRuns(limit: Int): Flow<List<RecentRun>>

    @Query("SELECT id FROM runs")
    abstract suspend fun allRunIds(): List<Long>

    /** Replaces all stops of a run atomically, so a failed save never leaves a half-written sheet. */
    @Transaction
    open suspend fun replaceStops(runId: Long, stops: List<StopEntity>) {
        deleteStops(runId)
        if (stops.isNotEmpty()) insertStops(stops)
    }
}

@Database(entities = [RunEntity::class, StopEntity::class, LocationEntity::class, DeliveryEntity::class], version = 6, exportSchema = false)
abstract class SheetDatabase : RoomDatabase() {
    abstract fun sheetDao(): SheetDao

    companion object {
        /** Adds the location cache and the saved route plan. Existing runs and stops are kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `locations` (" +
                        "`addressKey` TEXT NOT NULL, `lat` REAL, `lng` REAL, `formatted` TEXT, " +
                        "`status` TEXT NOT NULL, `lastRank` INTEGER, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`addressKey`))",
                )
                db.execSQL("ALTER TABLE `runs` ADD COLUMN `planJson` TEXT")
            }
        }

        /** Adds delivery outcomes per stop. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deliveries` (" +
                        "`runId` INTEGER NOT NULL, `stopKey` TEXT NOT NULL, `outcome` TEXT NOT NULL, " +
                        "`recordedAt` INTEGER NOT NULL, PRIMARY KEY(`runId`, `stopKey`), " +
                        "FOREIGN KEY(`runId`) REFERENCES `runs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
            }
        }

        /** Adds meal-out minutes recorded at each drop-off. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `deliveries` ADD COLUMN `mealOutMinutes` INTEGER")
            }
        }

        /** Adds the hub pickup time to each run. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `runs` ADD COLUMN `pickedUpAt` INTEGER")
            }
        }

        /** Adds optional follow-up notes to each recorded stop. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `deliveries` ADD COLUMN `followUpNote` TEXT")
            }
        }
    }
}
