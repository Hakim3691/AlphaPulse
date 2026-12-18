package dev.daemonlogic.alphapulse.data.db

/**
 * The on-device database: one Room database for all saved state.
 *
 * Predictions, screened coins, trade buffers, order-book deltas, liquidation
 * maps, volume profiles, the model registry, recorded decisions and sessions all
 * live here, so the app still has history after a restart.
 *
 * Spec Ref: §37 Room Database, §54 Session Recovery
 */

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.daemonlogic.alphapulse.data.local.AssetDao
import dev.daemonlogic.alphapulse.data.local.AssetEntity
import dev.daemonlogic.alphapulse.data.local.AuditTrailDao
import dev.daemonlogic.alphapulse.data.local.AuditTrailEntity
import dev.daemonlogic.alphapulse.data.local.CampaignDao
import dev.daemonlogic.alphapulse.data.local.CampaignEntity
import dev.daemonlogic.alphapulse.data.local.CandleDao
import dev.daemonlogic.alphapulse.data.local.CandleEntity

@Database(
    entities = [PredictionEntity::class, ScreenedCoinEntity::class,
        TradeBufferEntity::class, OrderBookDeltaEntity::class,
        LiquidationHeatmapEntity::class, VolumeProfileSnapshotEntity::class,
        ModelRegistryEntity::class, SessionEntity::class, DecisionRecordEntity::class,
        EnsembleWeightsEntity::class, ProactiveAuditLedgerEntity::class,
        PatternLedgerEntity::class, PatternSgdWeightsEntity::class,
        TradeIdeaEntity::class, ScreenedUniverseStateEntity::class,
        StrategySignalLedgerEntity::class,
        // C-101: the workspace tables the retired `proactive_ms_db` used to own.
        AssetEntity::class, CampaignEntity::class, AuditTrailEntity::class, CandleEntity::class],
    version = 17,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun predictionDao(): PredictionDao
    abstract fun screenedCoinDao(): ScreenedCoinDao

    /** C-37: the cached universe's age and coverage. */
    abstract fun screenedUniverseStateDao(): ScreenedUniverseStateDao
    abstract fun tradeBufferDao(): TradeBufferDao
    abstract fun orderBookDeltaDao(): OrderBookDeltaDao
    abstract fun liquidationHeatmapDao(): LiquidationHeatmapDao
    abstract fun volumeProfileSnapshotDao(): VolumeProfileSnapshotDao
    abstract fun modelRegistryDao(): ModelRegistryDao
    abstract fun sessionDao(): SessionDao
    abstract fun decisionRecordDao(): DecisionRecordDao
    abstract fun ensembleWeightsDao(): EnsembleWeightsDao
    abstract fun proactiveAuditLedgerDao(): ProactiveAuditLedgerDao
    abstract fun patternLedgerDao(): PatternLedgerDao

    /** D7: the persisted Trade Ideas Catalog the decision engine queries. */
    abstract fun tradeIdeaDao(): TradeIdeaDao

    /** C-56: the §74 strategy signals, one row per strategy per bar. */
    abstract fun strategySignalLedgerDao(): StrategySignalLedgerDao

    /** C-101: the live per-coin snapshots, moved here from the retired database. */
    abstract fun assetDao(): AssetDao

    /** C-101: the persisted campaign records. */
    abstract fun campaignDao(): CampaignDao

    /** C-101: the operator-visible audit trail. */
    abstract fun auditTrailDao(): AuditTrailDao

    /** C-101 / C-53: the §5 candle cache the universe screener reads. */
    abstract fun candleDao(): CandleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** Adds the drift terms of the optionally mounted W4/W5 ensemble members. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE predictions ADD COLUMN muW4 REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE predictions ADD COLUMN muW5 REAL NOT NULL DEFAULT 0.0")
            }
        }

        /** Adds the recorded §29 verdicts the audit export joins onto predictions. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `decision_records` (" +
                        "`id` TEXT NOT NULL, `symbol` TEXT NOT NULL, " +
                        "`issuedTimestamp` INTEGER NOT NULL, `state` TEXT NOT NULL, " +
                        "`confidence` REAL NOT NULL, `source` TEXT NOT NULL, " +
                        "`referenceHorizon` TEXT NOT NULL, `reason` TEXT NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        /**
         * Adds the per-coin, per-horizon 30-day calibration weights (§20).
         *
         * `internal` rather than `private` so `EnsembleWeightsMigrationBddSpec` can
         * open a version-5 file with this exact object; a copy of the SQL in a test
         * would prove nothing about the migration the app actually runs.
         */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ensemble_weights` (" +
                        "`compositeKey` TEXT NOT NULL, `symbol` TEXT NOT NULL, " +
                        "`horizonId` TEXT NOT NULL, `weightK` REAL NOT NULL, " +
                        "`weightP` REAL NOT NULL, `weightAlpha` REAL NOT NULL, " +
                        "`weight4` REAL NOT NULL, `weight5` REAL NOT NULL, " +
                        "`lastUpdated` INTEGER NOT NULL, `modelVersion` TEXT NOT NULL, " +
                        "PRIMARY KEY(`compositeKey`))"
                )
            }
        }

        /**
         * Adds the §71 25-field ProactiveMS audit ledger (C-22).
         *
         * The statement comes from [ProactiveAuditSchema] rather than being written out
         * here, so the migration, the entity and the guard spec read one definition. It
         * is `internal` for the same reason as [MIGRATION_5_6]: the guard drives this
         * exact object instead of a copy of its SQL.
         */
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ProactiveAuditSchema.DDL)
            }
        }

        /**
         * Adds the §73 pattern ledger and its SGD heads (C-23).
         *
         * Its own tables, never new columns on `predictions`: the price ledger is the
         * unmodified baseline the pattern ledger is mounted beside.
         */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(PatternLedgerSchema.DDL)
                db.execSQL(PatternLedgerSchema.WEIGHTS_DDL)
            }
        }

        /**
         * Adds the TSFM evidence columns the pattern ledger now records (C-25).
         *
         * The price ledger already stores the mounted models' drift terms; the pattern
         * ledger needs the same provenance so a row says which model spoke and whether it
         * agreed. Additive ALTERs only - no row is rewritten, no price column is touched.
         */
        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                PatternLedgerSchema.MIGRATION_8_9_SQL.forEach { db.execSQL(it) }
            }
        }

        /**
         * D7: adds the Trade Ideas Catalog and seeds its published rows.
         *
         * The seed is part of the migration because the catalogue is reference data:
         * an upgraded install must be able to query it on the very next evaluation,
         * not only after some later refresh wrote rows.
         */
        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CatalogueSchema.DDL)
                CatalogueSchema.seedStatements().forEach { db.execSQL(it) }
            }
        }

        /**
         * C-37: records when the cached universe was fetched and how much of the venue
         * that run saw, so a warm launch can decide whether to re-screen and the UI can
         * state the universe's age. The coin rows themselves are unchanged: this table
         * only describes them.
         */
        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(UniverseCacheSchema.DDL)
            }
        }

        /**
         * C-56: the §74 strategy signals get their own table, so the price ledger's
         * baseline schema is untouched (C-23's rule). One row per strategy per bar; the
         * key is the row's identity, so re-evaluating the same bar replaces it.
         */
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(StrategySignalSchema.DDL_V12)
            }
        }

        /**
         * C-58: strategy signals become gradeable. Additive columns only, so every row
         * written under C-56 keeps its signal and simply reads back as ungraded.
         */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                StrategySignalSchema.MIGRATION_12_13_SQL.forEach { db.execSQL(it) }
            }
        }

        /**
         * C-99: the universe remembers when each coin was first admitted, so a later
         * screen cannot drop it inside its ten-day hold. Additive with a zero default:
         * a cache written before this rule reads as "unknown" and is not retained by it.
         */
        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Idempotent: a table that already carries the column (a partially
                // migrated device, or a fixture built at the current schema and then
                // stepped back) must upgrade rather than fail with "duplicate column".
                var present = false
                db.query("PRAGMA table_info(`screened_coins`)").use { cursor ->
                    val name = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        if (cursor.getString(name) == "firstAdmittedAtMillis") present = true
                    }
                }
                if (!present) {
                    db.execSQL(
                        "ALTER TABLE `screened_coins` ADD COLUMN `firstAdmittedAtMillis` " +
                            "INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }
        }

        /**
         * C-101: the four workspace tables join this database. One definition in
         * [WorkspaceSchema] drives both the migration and the fresh install, and every
         * statement is idempotent so a fixture stepped back to 14 upgrades cleanly.
         */
        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                WorkspaceSchema.MIGRATION_14_15_SQL.forEach { db.execSQL(it) }
            }
        }

        /**
         * v1.1.0: the adaptive engines' verdict context joins `decision_records`.
         * Every column is added only when absent, so a fixture stepped back to 15
         * upgrades cleanly and a re-run is a no-op.
         */
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "decision_records", "newsVeto", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "decision_records", "newsSentiment", "REAL NOT NULL DEFAULT 0.0")
                addColumnIfMissing(db, "decision_records", "regimeState", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "decision_records", "executionMode", "TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v1.1.12: adds the W6 (Kronos-small) drift term to predictions and the
         * weight6 column to ensemble_weights, so Kronos contributes real forecast
         * error feedback to the ensemble weight updates.
         */
        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "predictions", "muW6", "REAL NOT NULL DEFAULT 0.0")
                addColumnIfMissing(db, "ensemble_weights", "weight6", "REAL NOT NULL DEFAULT 0.0")
            }
        }

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            table: String,
            column: String,
            definition: String
        ) {
            var present = false
            db.query("PRAGMA table_info(`$table`)").use { cursor ->
                val name = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (name >= 0 && cursor.getString(name) == column) present = true
                }
            }
            if (!present) {
                db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
            }
        }

        /**
         * A fresh install creates the catalogue table empty, so the published rows
         * are inserted here. Both paths share [CatalogueSchema.seedStatements], so a
         * fresh install and an upgrade can never hold different catalogues.
         */
        private val CATALOGUE_SEED = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                CatalogueSchema.seedStatements().forEach { db.execSQL(it) }
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "alphapulse_db"
                ).addMigrations(
                    MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                    MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
                    MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17
                )
                    .addCallback(CATALOGUE_SEED)
                    .fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
