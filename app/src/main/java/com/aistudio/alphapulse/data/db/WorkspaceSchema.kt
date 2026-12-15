package dev.daemonlogic.alphapulse.data.db

/**
 * C-101 — the workspace tables now live in the app's one database.
 *
 * Before this schema, the app opened two Room databases: `alphapulse_db` (schema 14,
 * sixteen tables) and `proactive_ms_db` (schema 2, four tables). Two databases meant two
 * migration paths, two backup stories and a `MainViewModel` that imported one of them
 * under an alias. The four workspace tables — live asset snapshots, campaign records, the
 * audit trail and the §5 candle cache — are part of schema 15 of `alphapulse_db` instead.
 *
 * The DDL is one definition used by the 14 -> 15 migration, so an upgraded install and a
 * fresh install can never disagree about a column. Every statement is `IF NOT EXISTS`, so
 * a partially migrated device (or a fixture stepped back to 14) upgrades rather than fails.
 *
 * Spec Ref: §5 Heavy Data, §37 Room Database, C-101
 */
object WorkspaceSchema {

    /** Live per-coin snapshots, one row per symbol. */
    const val ASSETS_TABLE = "crypto_assets"

    /** Persisted campaign records, one row per campaign id. */
    const val CAMPAIGNS_TABLE = "campaign_records"

    /** The operator-visible audit trail. */
    const val AUDIT_TABLE = "audit_trail"

    /** The §5 heavy-data candle store, keyed `SYMBOL|interval|openTimeUtcMs`. */
    const val CANDLES_TABLE = "htf_candles"

    /** Every table this schema owns, in creation order. */
    val TABLES = listOf(ASSETS_TABLE, CAMPAIGNS_TABLE, AUDIT_TABLE, CANDLES_TABLE)

    /**
     * The 14 -> 15 statements.
     *
     * The column set is the entity's own: a name, its SQLite affinity and its
     * `NOT NULL` marker, with the primary key declared last. No column carries a SQL
     * default, because the entities declare their defaults in Kotlin, not in SQL.
     */
    val MIGRATION_14_15_SQL: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `$ASSETS_TABLE` (" +
            "`symbol` TEXT NOT NULL, `baseAsset` TEXT NOT NULL, `lastPrice` REAL NOT NULL, " +
            "`priceChange24h` REAL NOT NULL, `quoteVolume24h` REAL NOT NULL, " +
            "`orderBookSpreadPct` REAL NOT NULL, `fundingRatePct` REAL NOT NULL, " +
            "`openInterestUsd` REAL NOT NULL, `basisPremiumPct` REAL NOT NULL, " +
            "`atr5m` REAL NOT NULL, `regime` TEXT NOT NULL, `tacticalBias` INTEGER NOT NULL, " +
            "`strategicBias` INTEGER NOT NULL, `primaryPainPath` TEXT NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`symbol`))",
        "CREATE TABLE IF NOT EXISTS `$CAMPAIGNS_TABLE` (" +
            "`id` TEXT NOT NULL, `asset` TEXT NOT NULL, `familyName` TEXT NOT NULL, " +
            "`isLong` INTEGER NOT NULL, `regime` TEXT NOT NULL, `role` TEXT NOT NULL, " +
            "`priorityScore` REAL NOT NULL, `sizeBudgetUsd` REAL NOT NULL, " +
            "`invalidationScore` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
            "`entryLadderJson` TEXT NOT NULL, `targetsJson` TEXT NOT NULL, " +
            "`topReasonsJson` TEXT NOT NULL, `hardStopPrice` REAL NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `$AUDIT_TABLE` (" +
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `timestamp` INTEGER NOT NULL, " +
            "`asset` TEXT NOT NULL, `campaignId` TEXT NOT NULL, `action` TEXT NOT NULL, " +
            "`reasonCode` TEXT NOT NULL, `message` TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `$CANDLES_TABLE` (" +
            "`id` TEXT NOT NULL, `symbol` TEXT NOT NULL, `interval` TEXT NOT NULL, " +
            "`openTimeUtcMs` INTEGER NOT NULL, `closeTimeUtcMs` INTEGER NOT NULL, " +
            "`open` REAL NOT NULL, `high` REAL NOT NULL, `low` REAL NOT NULL, " +
            "`close` REAL NOT NULL, `volume` REAL NOT NULL, `quoteVolume` REAL NOT NULL, " +
            "`fetchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
    )
}
