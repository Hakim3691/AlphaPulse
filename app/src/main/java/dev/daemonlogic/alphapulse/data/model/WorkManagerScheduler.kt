package dev.daemonlogic.alphapulse.data.model

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveRuntime
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** WorkManagerScheduler - Defines and schedules recurring background jobs.
 * Jobs:
 *   1) Data Refresh Job — every 15 min, fetch latest market data
 *   2) Model Re-Eval Job — every 4 hr, re-calibrate model weights
 *   3) State Sync Job — every 24 hr, sync predictions and session state to Room
 *
 * Spec Ref: §25 WorkManager, §46 Battery Requirements
 */
object WorkManagerScheduler {

    const val WORK_NAME_DATA_REFRESH = "dev.daemonlogic.alphapulse.work.dataRefresh"
    const val WORK_NAME_MODEL_REEVAL = "dev.daemonlogic.alphapulse.work.modelReeval"
    const val WORK_NAME_STATE_SYNC = "dev.daemonlogic.alphapulse.work.stateSync"
    const val WORK_NAME_MIDNIGHT_TRAINING = "dev.daemonlogic.alphapulse.work.midnightTraining"

    /** Daily interval for the midnight background training pass. */
    const val MIDNIGHT_TRAINING_INTERVAL_MINUTES = 24L * 60L

    /** Periodic intervals, in minutes. WorkManager requires at least 15. */
    const val DATA_REFRESH_INTERVAL_MINUTES = 15L
    const val MODEL_REEVAL_INTERVAL_MINUTES = 4L * 60L
    const val STATE_SYNC_INTERVAL_MINUTES = 24L * 60L

    /** Schedule the Data Refresh job — runs every 15 minutes. */
    fun scheduleDataRefresh(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_ROAMING)
            .build()
        val workRequest = PeriodicWorkRequest.Builder(
            DataRefreshWorker::class.java,
            DATA_REFRESH_INTERVAL_MINUTES, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME_DATA_REFRESH,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    /** Schedule the Model Re-Eval job — runs every 4 hours. */
    fun scheduleModelReeval(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_ROAMING)
            .build()
        val workRequest = PeriodicWorkRequest.Builder(
            ModelReevalWorker::class.java,
            MODEL_REEVAL_INTERVAL_MINUTES, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME_MODEL_REEVAL,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    /** Schedule the State Sync job — runs once per day at midnight. */
    fun scheduleStateSync(context: Context) {
        val workRequest = PeriodicWorkRequest.Builder(
            StateSyncWorker::class.java,
            STATE_SYNC_INTERVAL_MINUTES, java.util.concurrent.TimeUnit.MINUTES
        )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME_STATE_SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    /**
     * Schedule the midnight (00:00 local) background training job.
     *
     * WorkManager enforces a 15-minute minimum interval, so a 24-hour periodic job
     * with an initial delay to the next local midnight runs once per day. The job
     * trains a shadow copy and hot-swaps it only when validation passes.
     */
    fun scheduleMidnightTraining(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val delayMs = millisUntilNextMidnight(nowMs)
        val request = PeriodicWorkRequest.Builder(
            MidnightTrainingWorker::class.java,
            MIDNIGHT_TRAINING_INTERVAL_MINUTES, TimeUnit.MINUTES
        )
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME_MIDNIGHT_TRAINING,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Milliseconds from [nowMs] to the next local 00:00. */
    fun millisUntilNextMidnight(nowMs: Long): Long {
        val next = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (next.timeInMillis - nowMs).coerceAtLeast(0L)
    }

    /** Flow that emits WorkManager status updates (success/failure/output). */
    data class WorkStatus(
        val workName: String,
        val success: Boolean,
        val outputData: kotlin.collections.Map<String, Any?>? = null
    )
}

/** DataRefreshWorker — fetches the latest market data from the exchange API. */
class DataRefreshWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {
    override fun doWork(): Result {
        // In production: fetch ticker, order book, aggregate trades from Binance
        // For now, mark success with a placeholder
        return Result.success()
    }
}

/** ModelReevalWorker — re-calibrates model weights using fresh data. */
class ModelReevalWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {
    override fun doWork(): Result {
        // In production: re-run ModelManager.calibrateInitialWeightsFromHistory
        // For now, mark success
        return Result.success()
    }
}

/** MidnightTrainingWorker — runs the shadow training + hot-swap pass at 00:00. */
class MidnightTrainingWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {
    override fun doWork(): Result =
        if (AdaptiveRuntime.runNightlyTraining()) Result.success() else Result.retry()
}

/** StateSyncWorker — syncs predictions and session state to Room database. */
class StateSyncWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {
    override fun doWork(): Result {
        // In production: sync pending predictions, update session timestamps
        // For now, mark success
        return Result.success()
    }
}
