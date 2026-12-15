package dev.daemonlogic.alphapulse.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * C-101 — a read-only view of the retired `proactive_ms_db`, used once by
 * [WorkspaceMerge] to carry an installed user's workspace into the app's one database.
 *
 * This is a migration shim, not a second product database: nothing in the app writes to
 * it, the schema stops at version 2 forever, and [WorkspaceMerge] deletes the file after
 * a successful copy. A fresh install never opens it, because the file does not exist.
 *
 * Spec Ref: §37 Room Database, C-101
 */
@Database(
    entities = [
        AssetEntity::class,
        CampaignEntity::class,
        AuditTrailEntity::class,
        CandleEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LegacyWorkspaceDatabase : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun campaignDao(): CampaignDao
    abstract fun auditTrailDao(): AuditTrailDao
    abstract fun candleDao(): CandleDao

    companion object {
        /** The file the app wrote before C-101. It is never created again. */
        const val DATABASE_NAME = "proactive_ms_db"

        /**
         * v1 -> v2 (Phase 2): adds the §5 heavy-data candle store without wiping the
         * existing asset/campaign/audit history. Kept so a device still on version 1 can
         * be read. The destructive fallback stays as the last-resort safety net it was,
         * because a legacy file that cannot be read must never block the upgrade.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `htf_candles` (`id` TEXT NOT NULL, `symbol` TEXT NOT NULL, " +
                        "`interval` TEXT NOT NULL, `openTimeUtcMs` INTEGER NOT NULL, `closeTimeUtcMs` INTEGER NOT NULL, " +
                        "`open` REAL NOT NULL, `high` REAL NOT NULL, `low` REAL NOT NULL, `close` REAL NOT NULL, " +
                        "`volume` REAL NOT NULL, `quoteVolume` REAL NOT NULL, `fetchedAtMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        /** Open the retired file. The caller closes it; nothing is cached process-wide. */
        fun open(context: Context): LegacyWorkspaceDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LegacyWorkspaceDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
    }
}
