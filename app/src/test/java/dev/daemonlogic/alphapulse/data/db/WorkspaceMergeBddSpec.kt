package dev.daemonlogic.alphapulse.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.daemonlogic.alphapulse.data.local.AssetEntity
import dev.daemonlogic.alphapulse.data.local.AuditTrailEntity
import dev.daemonlogic.alphapulse.data.local.CampaignEntity
import dev.daemonlogic.alphapulse.data.local.CandleEntity
import dev.daemonlogic.alphapulse.data.local.LegacyWorkspaceDatabase
import dev.daemonlogic.alphapulse.data.local.WorkspaceMerge
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * §37 / Contract C-101 — one database, and the retired one is carried across once.
 *
 * Why this exists
 * ---------------
 * The app opened two Room databases: `alphapulse_db` (schema 14) and `proactive_ms_db`
 * (schema 2). That meant two migration paths, two backup stories and a view model that
 * imported one of them under an alias. C-101 moves the four workspace tables into the one
 * database and reads the old file exactly once, so an installed user keeps the asset
 * snapshots, campaign records, audit trail and candle cache the update did not delete.
 *
 * These scenarios run the real 14 -> 15 migration against a real file and the real merge
 * against a real legacy file, because a text-only assertion cannot show that Room accepts
 * the DDL or that a second run cannot duplicate the audit trail.
 *
 * Spec Ref: §5 Heavy Data, §37 Room Database, C-36, C-101
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WorkspaceMergeBddSpec {

    private val mainDatabaseName = "one-database-merge-spec.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(mainDatabaseName)
        context.deleteDatabase(LegacyWorkspaceDatabase.DATABASE_NAME)
        context.getSharedPreferences(WorkspaceMerge.PREFS, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        context.deleteDatabase(mainDatabaseName)
        context.deleteDatabase(LegacyWorkspaceDatabase.DATABASE_NAME)
        context.getSharedPreferences(WorkspaceMerge.PREFS, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    // ------------------------------------------------------------- the schema

    @Test
    fun `given the database when its schema is read then it is version fifteen and owns every workspace table`() {
        val source = repoFile("app/src/main/java/dev/daemonlogic/alphapulse/data/db/AppDatabase.kt")
            .readText()

        assertTrue("The schema must be version 17: C-101 + v1.1.0 + v1.1.12", source.contains("version = 17,"))
        // The table names themselves live in WorkspaceSchema, so this file must register
        // the four entities: Room creates their tables from that one definition.
        for (entity in listOf("AssetEntity", "CampaignEntity", "AuditTrailEntity", "CandleEntity")) {
            assertTrue(
                "The one database must register `$entity`: C-101",
                source.contains("$entity::class")
            )
        }
        assertTrue(
            "The 14 -> 15 migration must be registered, not only declared",
            source.contains("MIGRATION_13_14, MIGRATION_14_15")
        )
        assertEquals(14, AppDatabase.MIGRATION_14_15.startVersion)
        assertEquals(15, AppDatabase.MIGRATION_14_15.endVersion)
        assertTrue(
            "The 15 -> 16 migration must be registered, not only declared",
            source.contains("MIGRATION_14_15, MIGRATION_15_16")
        )
        assertEquals(15, AppDatabase.MIGRATION_15_16.startVersion)
        assertEquals(16, AppDatabase.MIGRATION_15_16.endVersion)
        assertTrue(
            "The 16 -> 17 migration must be registered, not only declared",
            source.contains("MIGRATION_15_16, MIGRATION_16_17")
        )
        assertEquals(16, AppDatabase.MIGRATION_16_17.startVersion)
        assertEquals(17, AppDatabase.MIGRATION_16_17.endVersion)
    }

    @Test
    fun `given the fourteen to fifteen statements when read then each workspace table is created once`() {
        val statements = WorkspaceSchema.MIGRATION_14_15_SQL

        assertEquals(WorkspaceSchema.TABLES.size, statements.size)
        for (table in WorkspaceSchema.TABLES) {
            assertTrue(
                "The migration must create `$table`: $statements",
                statements.any { it.contains("CREATE TABLE IF NOT EXISTS `$table`") }
            )
        }
        assertTrue(
            "Every statement must be repeatable, or a partly migrated device cannot upgrade",
            statements.all { it.contains("IF NOT EXISTS") }
        )
        assertTrue(
            "A candle row keeps its `<SYMBOL>|<interval>|<openTimeUtcMs>` key: $statements",
            statements.any { it.contains("PRIMARY KEY(`id`)") }
        )
        assertTrue(
            "An audit row keeps its generated id: $statements",
            statements.any { it.contains("`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL") }
        )
    }

    // ------------------------------------------------------- the real migration

    @Test
    fun `given a version fourteen database when it is opened at fifteen then the workspace tables appear and the ledgers survive`() =
        runBlocking {
            writeVersion14Database()

            val upgraded = openAtCurrentVersion(addMigrations = true)
            val raw = upgraded.openHelper.writableDatabase

            assertEquals(17, queryInt(raw, "PRAGMA user_version"))
            assertEquals(
                "The verdict written before the upgrade must survive it",
                1,
                upgraded.decisionRecordDao().getAllDecisionRecords().size
            )
            for (table in WorkspaceSchema.TABLES) {
                assertTrue(
                    "Room must accept the `$table` DDL and create the table",
                    tableNames(raw).contains(table)
                )
            }
            upgraded.close()
        }

    // ---------------------------------------------------------- the one-time copy

    @Test
    fun `given a legacy workspace when the merge runs then every row lands in the one database and the old file is gone`() =
        runBlocking {
            writeLegacyDatabase()
            val target = openAtCurrentVersion(addMigrations = true)

            val result = WorkspaceMerge.copyOnce(context, target)

            assertEquals("One asset, one campaign, one log and one candle", 4, result.copiedRows)
            assertFalse("There is nothing left to skip", result.skipped)
            assertEquals(1, target.assetDao().snapshotAssets().size)
            assertEquals("BTCUSDT", target.assetDao().snapshotAssets().single().symbol)
            assertEquals(1, target.campaignDao().snapshotCampaigns().size)
            assertEquals(1, target.auditTrailDao().snapshotLogs().size)
            assertEquals(1, target.candleDao().snapshotCandles().size)
            assertFalse(
                "The retired file is dead weight once its rows are copied",
                context.getDatabasePath(LegacyWorkspaceDatabase.DATABASE_NAME).exists()
            )
            assertTrue(
                "The marker records that the job is done",
                context.getSharedPreferences(WorkspaceMerge.PREFS, Context.MODE_PRIVATE)
                    .getBoolean(WorkspaceMerge.MARKER, false)
            )
            target.close()
        }

    @Test
    fun `given the merge already ran when it runs again then it is skipped and nothing is duplicated`() =
        runBlocking {
            writeLegacyDatabase()
            val target = openAtCurrentVersion(addMigrations = true)
            WorkspaceMerge.copyOnce(context, target)

            // Re-create the file to prove the marker alone stops a second copy.
            writeLegacyDatabase()
            val second = WorkspaceMerge.copyOnce(context, target)

            assertTrue("A finished merge must not run twice", second.skipped)
            assertEquals(0, second.copiedRows)
            assertEquals("The audit trail must not grow", 1, target.auditTrailDao().snapshotLogs().size)
            assertTrue(
                "The re-created file is left alone, because the copy already happened",
                context.getDatabasePath(LegacyWorkspaceDatabase.DATABASE_NAME).exists()
            )
            target.close()
        }

    @Test
    fun `given a fresh install with no legacy file when the merge runs then it marks the job done and copies nothing`() =
        runBlocking {
            val target = openAtCurrentVersion(addMigrations = true)

            val result = WorkspaceMerge.copyOnce(context, target)

            assertTrue("There is no old file", result.skipped)
            assertEquals(0, result.copiedRows)
            assertTrue(
                "A fresh install must not retry the merge on every launch",
                context.getSharedPreferences(WorkspaceMerge.PREFS, Context.MODE_PRIVATE)
                    .getBoolean(WorkspaceMerge.MARKER, false)
            )
            assertEquals(0, target.auditTrailDao().snapshotLogs().size)
            target.close()
        }

    @Test
    fun `given a retried copy after a cleared marker when it runs then replacing keeps one row per identity`() =
        runBlocking {
            writeLegacyDatabase()
            val target = openAtCurrentVersion(addMigrations = true)
            WorkspaceMerge.copyOnce(context, target)

            // A crash before the delete finishes can replay the copy: clear the marker and
            // put the same rows back. Every insert is a replace keyed by the row's id.
            context.getSharedPreferences(WorkspaceMerge.PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit()
            writeLegacyDatabase()
            WorkspaceMerge.copyOnce(context, target)

            assertEquals(1, target.assetDao().snapshotAssets().size)
            assertEquals(1, target.campaignDao().snapshotCampaigns().size)
            assertEquals("A replayed copy must rewrite the same audit row", 1, target.auditTrailDao().snapshotLogs().size)
            assertEquals(1, target.candleDao().snapshotCandles().size)
            target.close()
        }

    // ------------------------------------------------------------------ fixtures

    /** A version-15 file with the four workspace tables removed, stepped back to 14. */
    private fun writeVersion14Database() {
        val current = Room.databaseBuilder(context, AppDatabase::class.java, mainDatabaseName)
            .allowMainThreadQueries()
            .build()
        val raw = current.openHelper.writableDatabase

        raw.execSQL(
            "INSERT INTO decision_records " +
                "(id, symbol, issuedTimestamp, state, confidence, source, referenceHorizon, reason) " +
                "VALUES ('seed-1', 'BTCUSDT', 1700000000000, 'LONG', 0.5, 'DETERMINISTIC', '15m', 'seeded')"
        )
        WorkspaceSchema.TABLES.forEach { raw.execSQL("DROP TABLE IF EXISTS `$it`") }
        raw.execSQL("PRAGMA user_version = 14")

        assertEquals(14, queryInt(raw, "PRAGMA user_version"))
        WorkspaceSchema.TABLES.forEach { table ->
            assertFalse(
                "The version-14 fixture must not already contain `$table`",
                tableNames(raw).contains(table)
            )
        }
        current.close()
    }

    /** The file the app wrote before C-101, at its own version 2. */
    private fun writeLegacyDatabase() {
        val legacy = Room.databaseBuilder(
            context,
            LegacyWorkspaceDatabase::class.java,
            LegacyWorkspaceDatabase.DATABASE_NAME
        )
            .allowMainThreadQueries()
            .build()
        runBlocking {
            legacy.assetDao().insertAssets(
                listOf(
                    AssetEntity(
                        symbol = "BTCUSDT",
                        baseAsset = "BTC",
                        lastPrice = 96_500.0,
                        priceChange24h = 1.4,
                        quoteVolume24h = 2_400_000_000.0,
                        orderBookSpreadPct = 0.01,
                        fundingRatePct = 0.008,
                        openInterestUsd = 3_100_000_000.0,
                        basisPremiumPct = -0.02,
                        atr5m = 0.36,
                        regime = "TRENDING_UP",
                        tacticalBias = 1,
                        strategicBias = 1,
                        primaryPainPath = "Sell-side liquidity at 95,800",
                        updatedAt = 1_700_000_000_000L
                    )
                )
            )
            legacy.campaignDao().insertOrUpdateCampaign(
                CampaignEntity(
                    id = "campaign-1",
                    asset = "BTCUSDT",
                    familyName = "Breakout",
                    isLong = true,
                    regime = "TRENDING_UP",
                    role = "PRIMARY",
                    priorityScore = 82.5,
                    sizeBudgetUsd = 1_000.0,
                    invalidationScore = 12,
                    status = "STAGED",
                    entryLadderJson = "[]",
                    targetsJson = "[]",
                    topReasonsJson = "[]",
                    hardStopPrice = 94_900.0,
                    createdAt = 1_700_000_000_000L
                )
            )
            legacy.auditTrailDao().insertLog(
                AuditTrailEntity(
                    timestamp = 1_700_000_000_000L,
                    asset = "BTCUSDT",
                    campaignId = "campaign-1",
                    action = "CAMPAIGN_STAGED",
                    reasonCode = "STAGED_BY_ENGINE",
                    message = "Campaign staged before the merge"
                )
            )
            legacy.candleDao().insertCandles(
                listOf(
                    CandleEntity(
                        id = "BTCUSDT|1h|1700000000000",
                        symbol = "BTCUSDT",
                        interval = "1h",
                        openTimeUtcMs = 1_700_000_000_000L,
                        closeTimeUtcMs = 1_700_003_599_999L,
                        open = 96_000.0,
                        high = 96_800.0,
                        low = 95_900.0,
                        close = 96_500.0,
                        volume = 1_200.0,
                        quoteVolume = 115_000_000.0,
                        fetchedAtMs = 1_700_003_600_000L
                    )
                )
            )
        }
        legacy.close()
        assertTrue(
            "The fixture must be on disk before the merge can find it",
            context.getDatabasePath(LegacyWorkspaceDatabase.DATABASE_NAME).exists()
        )
    }

    /**
     * Open the one database at the current version, optionally walking the production
     * migrations. Without the migrations the file is only readable at version 15.
     */
    private fun openAtCurrentVersion(addMigrations: Boolean): AppDatabase {
        val builder = Room.databaseBuilder(context, AppDatabase::class.java, mainDatabaseName)
            .allowMainThreadQueries()
        if (addMigrations) {
            builder.addMigrations(
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16,
                AppDatabase.MIGRATION_16_17
            )
        }
        return builder.build()
    }

    private fun tableNames(raw: androidx.sqlite.db.SupportSQLiteDatabase): Set<String> =
        raw.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    private fun queryInt(
        raw: androidx.sqlite.db.SupportSQLiteDatabase,
        sql: String
    ): Int = raw.query(sql).use { cursor ->
        if (cursor.moveToFirst()) cursor.getInt(0) else -1
    }

    /** Locates a repository file from whichever directory tests run in. */
    private fun repoFile(relativePath: String): java.io.File {
        var directory: java.io.File? = java.io.File("").absoluteFile
        while (directory != null) {
            if (java.io.File(directory, "settings.gradle.kts").isFile) {
                val file = java.io.File(directory, relativePath)
                if (!file.exists()) throw AssertionError("Missing repository file: $relativePath")
                return file
            }
            directory = directory.parentFile
        }
        throw AssertionError("Could not locate the repository root")
    }
}
