package dev.daemonlogic.alphapulse.service

/** 
 * The long-running background service.
 * 
 * Keeps the quantitative pipeline alive 24/7 with a foreground notification,
 * so forecasts and alerts continue while the app is closed.
 * 
 * Market data only: live order staging, cancellation and reconcile live in the
 * ViewModel's session-manager path (§22, §25, §27) — the single place that talks to
 * Binance for order management. This service streams the book ticker behind the
 * foreground telemetry, and nothing else.
 *
 * Spec Ref: §24 Persistent Background Engine, §33 Venue Health & Session Guardrails
 */

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.daemonlogic.alphapulse.MainActivity
import dev.daemonlogic.alphapulse.core.Formatters
import dev.daemonlogic.alphapulse.service.NotificationVeto
import dev.daemonlogic.alphapulse.data.network.CycleNetworkBudget
import dev.daemonlogic.alphapulse.data.remote.BinanceWebSocketClient
import dev.daemonlogic.alphapulse.engine.BackgroundEvaluationEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ServiceTelemetryUpdate(
    val symbol: String = "",
    val spotPrice: Double = 0.0,
    val secondsToTarget: Int = 60,
    val regime: String = "Evaluating...",
    val isRunning: Boolean = true,
    val lobUncertainty: Float = 0.0f,
    val modelDisagreement: Float = 0.0f,
    val lastDataTimestamp: Long = 0,
    val requiredModelAvailable: Boolean = true
)

class AlphaPulseService : Service() {

    companion object {
        const val CHANNEL_ID = "alphapulse_live_telemetry"
        const val NOTIFICATION_ID = 1001
        /** The coin the operator selected; the service never hard-codes one (C-76). */
        const val EXTRA_SYMBOL = "alpha_pulse_symbol"

        /** Starts the service for the selected coin. */
        fun start(context: Context, symbol: String) {
            val intent = Intent(context, AlphaPulseService::class.java)
                .putExtra(EXTRA_SYMBOL, symbol)
            context.startForegroundService(intent)
        }
        private const val WAKE_LOCK_TAG = "AlphaPulse::ServiceWakeLock"
        val _serviceTelemetry = MutableStateFlow(ServiceTelemetryUpdate())
        val serviceTelemetry: StateFlow<ServiceTelemetryUpdate> = _serviceTelemetry.asStateFlow()

        fun updateTelemetry(
            symbol: String,
            spotPrice: Double,
            secondsToTarget: Int,
            regime: String,
            lobUncertainty: Float = 0.0f,
            modelDisagreement: Float = 0.0f,
            lastDataTimestamp: Long = 0,
            requiredModelAvailable: Boolean = true
        ) {
            _serviceTelemetry.value = ServiceTelemetryUpdate(
                symbol = symbol,
                spotPrice = spotPrice,
                secondsToTarget = secondsToTarget,
                regime = regime,
                isRunning = true,
                lobUncertainty = lobUncertainty,
                modelDisagreement = modelDisagreement,
                lastDataTimestamp = lastDataTimestamp,
                requiredModelAvailable = requiredModelAvailable
            )
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceJob = SupervisorJob()
    private val supervisorJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Default + supervisorJob)

    private var notificationManager: NotificationManager? = null
    private var binanceWebSocketJob: Job? = null
    private var evaluationJob: Job? = null
    @Volatile private var streamSymbol: String = ""

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        // Acire partial wake lock for non-stop 24/7 background computation.
        // setReferenceCounted(false) prevents the system from releasing it when 
        // the app process is recreation; we hold it until explicit release in onDestroy.
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            // No artificial timeout; the lock persists for the app session lifetime.
            // Release only when the service is destroyed (user closes the app).
            // Creating the lock alone holds nothing: it must be acquired, or the CPU
            // is free to suspend the pipeline the moment the screen goes off.
            acquire()
        }

        startForegroundWithNotification()
        observeTelemetryUpdates()

        // C-77: the ten-second evaluation cycle runs here, not in a view model, so a
        // backgrounded app keeps issuing and settling predictions. The view model
        // registers the body; a tick with nothing registered reports so honestly.
        evaluationJob = serviceScope.launch {
            while (isActive) {
                BackgroundEvaluationEngine.tick()
                delay(CycleNetworkBudget.CYCLE_INTERVAL_MS)
            }
        }
    }

    private fun initLiveTradingPipeline(symbol: String) {
        if (symbol.isBlank() || symbol == streamSymbol) return
        streamSymbol = symbol
        binanceWebSocketJob?.cancel()
        // Real book-ticker stream for the coin the operator selected. No coin is
        // compiled in: when nothing is selected the service stays quiet and says so.
        binanceWebSocketJob = serviceScope.launch {
            BinanceWebSocketClient.streamBookTicker(symbol).collect { delta ->
                updateTelemetry(
                    symbol = symbol,
                    spotPrice = delta.midPrice,
                    secondsToTarget = 60,
                    regime = "Live",
                    lobUncertainty = 0.0f,
                    modelDisagreement = 0.0f,
                    lastDataTimestamp = System.currentTimeMillis(),
                    requiredModelAvailable = true
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AlphaPulse Live Telemetry",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing institutional price, regime, and countdown telemetry"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    /** Mirrors telemetry into the foreground notification (veto applied per update). */
    private fun observeTelemetryUpdates() {
        serviceScope.launch {
            _serviceTelemetry.collect { telemetry ->
                notificationManager?.notify(NOTIFICATION_ID, buildNotification(telemetry))
            }
        }
    }

    private fun startForegroundWithNotification() {
        val initialNotification = buildNotification(_serviceTelemetry.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }
    }

    private fun buildNotification(state: ServiceTelemetryUpdate): Notification {
        val (shouldVeto, vetoReason) = NotificationVeto.checkVeto(
            state.lobUncertainty,
            state.modelDisagreement,
            state.lastDataTimestamp,
            state.requiredModelAvailable
        )

        if (shouldVeto) {
            val cleanSym = state.symbol.replace("USDT", "")
            val lobUncStr = String.format(Locale.US, "%.1f", state.lobUncertainty)
            val modelDisagreeStr = String.format(Locale.US, "%.1f", state.modelDisagreement)
            Log.d(
                "AlphaPulseService",
                "Notification VETOED: ${ vetoReason?.orEmpty() }"
                    + " | Symbol: $cleanSym"
                    + " | Lob uncertainty: $lobUncStr"
                    + " | Model disagreement: $modelDisagreeStr"
            )
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("AlphaPulse $cleanSym")
                .setContentText("Vetoed: ${vetoReason?.orEmpty()}")
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanSym = state.symbol.replace("USDT", " ")
        val priceStr = Formatters.formatPrice5Dec(state.spotPrice)
        val m = (state.secondsToTarget / 60).toString().padStart(2, '0')
        val s = (state.secondsToTarget % 60).toString().padStart(2, '0')
        val countdownStr = "$m:$s"

        val title = "AlphaPulse $priceStr $cleanSym"
        val content = "Target: In $countdownStr | ${state.regime}"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val symbol = intent?.getStringExtra(EXTRA_SYMBOL)?.trim().orEmpty()
        if (symbol.isNotEmpty()) {
            initLiveTradingPipeline(symbol)
        } else if (streamSymbol.isEmpty()) {
            _serviceTelemetry.value = ServiceTelemetryUpdate(
                symbol = "",
                regime = "Awaiting coin selection",
                isRunning = true
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
        // Only release the wake lock if the service is truly being shut down
        // (user manually closes the app). Do not release on configuration changes
        // or when the system kills the process to free memory.
        try {
            if (wakeLock?.isHeld == true) {
                // Check if this is a legitimate shutdown by verifying the
                // foreground service is being removed
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.d("AlphaPulseService", "Error releasing wake lock: ${e.message}")
        }
        _serviceTelemetry.value = _serviceTelemetry.value.copy(isRunning = false)
        evaluationJob?.cancel()
        binanceWebSocketJob?.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}