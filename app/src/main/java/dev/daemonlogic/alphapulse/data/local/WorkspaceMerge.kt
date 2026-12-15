package dev.daemonlogic.alphapulse.data.local

import android.content.Context
import android.content.SharedPreferences
import dev.daemonlogic.alphapulse.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * C-101 — carry an installed user's workspace from the retired `proactive_ms_db` into
 * the app's one Room database, once.
 *
 * Why this exists
 * ---------------
 * The app used to open two databases. Merging them cannot drop what the second one
 * already held: the saved asset snapshots, the campaign records, the audit trail and the
 * candle cache are the user's history, and C-36 promises that an update installs in place
 * without wiping user data. So the first launch after the merge reads the old file once,
 * copies every row with `REPLACE`, and only then deletes it.
 *
 * The copy is safe to interrupt: every insert is a replace keyed by the row's own id, so
 * a second run cannot duplicate a row, and the marker is written only after all four
 * tables are copied. A failed copy leaves the marker unset and the legacy file in place,
 * so the next launch retries; it never blocks the app or throws into the caller.
 *
 * Spec Ref: §37 Room Database, C-36 (in-place update), C-101
 */
object WorkspaceMerge {

    /** Where the one-time marker lives. Not a database: one boolean, one file. */
    const val PREFS = "workspace_merge_prefs"

    /** True once the legacy file has been copied (or proven absent). */
    const val MARKER = "c101_workspace_merged"

    /** What a merge attempt did. */
    data class Result(val copiedRows: Int, val skipped: Boolean)

    /**
     * Copy the legacy workspace into [target] unless that already happened.
     *
     * Runs on [Dispatchers.IO]; the caller may fire and forget. Any failure is swallowed
     * after being reported through [Result.copiedRows] staying 0, because an unreadable
     * legacy file must not stop the app from starting.
     */
    suspend fun copyOnce(context: Context, target: AppDatabase): Result =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(MARKER, false)) return@withContext Result(0, skipped = true)

            val legacyFile = context.getDatabasePath(LegacyWorkspaceDatabase.DATABASE_NAME)
            if (!legacyFile.exists()) {
                // A fresh install never wrote the old file, so there is nothing to carry.
                markDone(prefs, copiedRows = 0)
                return@withContext Result(0, skipped = true)
            }

            try {
                val copiedRows = copyTables(context, target)
                markDone(prefs, copiedRows)
                // The copy succeeded, so the retired file is now dead weight. A delete
                // that fails only leaves a file nothing opens again.
                runCatching { context.deleteDatabase(LegacyWorkspaceDatabase.DATABASE_NAME) }
                Result(copiedRows, skipped = false)
            } catch (_: Exception) {
                // An unreadable legacy file must not stop the app from starting. The marker
                // stays unset, so the next launch tries again.
                Result(0, skipped = false)
            }
        }

    /** Read every row from the four legacy tables and write it into the one database. */
    private suspend fun copyTables(context: Context, target: AppDatabase): Int {
        val legacy = LegacyWorkspaceDatabase.open(context)
        try {
            val assets = legacy.assetDao().snapshotAssets()
            val campaigns = legacy.campaignDao().snapshotCampaigns()
            val logs = legacy.auditTrailDao().snapshotLogs()
            val candles = legacy.candleDao().snapshotCandles()

            if (assets.isNotEmpty()) target.assetDao().insertAssets(assets)
            if (campaigns.isNotEmpty()) target.campaignDao().insertCampaigns(campaigns)
            if (logs.isNotEmpty()) target.auditTrailDao().replaceLogs(logs)
            if (candles.isNotEmpty()) target.candleDao().insertCandles(candles)

            return assets.size + campaigns.size + logs.size + candles.size
        } finally {
            legacy.close()
        }
    }

    private fun markDone(prefs: SharedPreferences, copiedRows: Int) {
        prefs.edit()
            .putBoolean(MARKER, true)
            .putInt("c101_copied_rows", copiedRows)
            .commit()
    }
}
