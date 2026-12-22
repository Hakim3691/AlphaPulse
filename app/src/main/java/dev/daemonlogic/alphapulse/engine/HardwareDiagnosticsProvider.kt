package dev.daemonlogic.alphapulse.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

typealias LatencyState = HardwareDiagnosticsProvider.Companion.LatencyState

/**
 * One OS-sampled hardware/network diagnostic snapshot (Spec §2 Pre-Flight Diagnostics).
 */
data class HardwareSample(
    val binancePingMs: Long,
    val binancePingHost: String = HardwareDiagnosticsProvider.BINANCE_FAPI_PING_URL,
    val coinglassPingMs: Long,
    val isLowPowerMode: Boolean,
    val isThermallyThrottled: Boolean,
    val availableRamMb: Int,
    val batteryLevelPct: Int
)

/**
 * Phase 1 (Spec §2, Appendix B): real device diagnostics.
 *
 * Reads RAM, low-power mode, thermal status and battery level from the Android OS and
 * measures mandatory-feed API latency with short, bounded connections. No polling loop
 * is owned here; callers decide when to refresh.
 *
 * Threshold semantics (latency spike, RAM floor) remain authoritative in
 * [SessionSecurityManager.updateHardwareDiagnostics] so guardrail evaluation has a
 * single home.
 *
 * `latencyProbe` is injectable for deterministic unit tests.
 */
class HardwareDiagnosticsProvider(
    private val context: Context,
    private val latencyProbe: suspend (String) -> Long = { url -> defaultLatencyProbe(url) }
) {

    companion object {
        const val BINANCE_FAPI_PING_URL = "https://fapi.binance.com/fapi/v1/ping"

        /** Backup Binance host tried when the primary futures ping is unreachable.
         *  Spot public ping is the documented fallback for regionally restricted
         *  futures REST endpoints (see ResilientBinanceClient). */
        const val BINANCE_FAPI_PING_URL_BACKUP = "https://api.binance.com/api/v3/ping"

        /** Alias kept for callers/tests that use the shorter name. */
        const val BINANCE_PING_URL_BACKUP = BINANCE_FAPI_PING_URL_BACKUP

        const val COINGLASS_PING_URL = "https://open-api-v4.coinglass.com/api/futures/supported-coins"

        /** Backup CoinGlass host tried when the primary ping is unreachable. */
        const val COINGLASS_PING_URL_BACKUP = "https://open-api.coinglass.com/api/futures/supported-coins"

        /** Sentinel returned when the endpoint rejects the API key or plan. */
        const val AUTH_ERROR_LATENCY_MS = 9_998L

        /** Sentinel returned when the endpoint rate-limits the probe. */
        const val RATE_LIMITED_LATENCY_MS = 9_997L

        /** Bounded per-probe timeout; anything slower cannot safely run a cancellation engine. */
        const val LATENCY_TIMEOUT_MS = 3_000

        /** Sentinel returned when an endpoint is unreachable; feeds `isFeedStale` upstream. */
        const val UNREACHABLE_LATENCY_MS = 9_999L

        /** Binance latency bands (ms). OK <= OK_MS, ELEVATED up to ELEVATED_MS, SPIKE above. */
        const val BINANCE_LATENCY_OK_MS = 250L
        const val BINANCE_LATENCY_ELEVATED_MS = 500L

        /** Spec §2: SEVERE throttling or worse suppresses staging and cancellation;
         *  LIGHT/MODERATE are reported as warm, not throttled. */
        private const val THERMAL_THROTTLE_THRESHOLD = PowerManager.THERMAL_STATUS_SEVERE

        /** Distinct Binance latency states used by telemetry and rolling classification. */
        enum class LatencyState { OK, ELEVATED, SPIKE, UNREACHABLE }

        /**
         * Try each Binance ping URL in order; return the first measured latency and
         * the host that answered. Falls back to the last URL's result when all fail.
         */
        suspend fun probeBinancePing(
            probe: suspend (String) -> Long = { url -> defaultLatencyProbe(url) },
            urls: List<String> = listOf(BINANCE_FAPI_PING_URL, BINANCE_FAPI_PING_URL_BACKUP)
        ): Pair<Long, String> {
            var lastMs = UNREACHABLE_LATENCY_MS
            var lastUrl = urls.lastOrNull() ?: BINANCE_FAPI_PING_URL
            for (url in urls) {
                lastUrl = url
                val ms = probe(url)
                lastMs = ms
                // Measured RTT is below the sentinel band.
                if (ms < RATE_LIMITED_LATENCY_MS) return ms to url
            }
            return lastMs to lastUrl
        }

        fun classifyBinanceLatency(ms: Long): LatencyState = when {
            ms >= RATE_LIMITED_LATENCY_MS -> LatencyState.UNREACHABLE
            ms > BINANCE_LATENCY_ELEVATED_MS -> LatencyState.SPIKE
            ms > BINANCE_LATENCY_OK_MS -> LatencyState.ELEVATED
            else -> LatencyState.OK
        }

        suspend fun defaultLatencyProbe(url: String): Long = defaultLatencyProbe(url, "")

        suspend fun defaultLatencyProbe(url: String, apiKey: String = ""): Long = withContext(Dispatchers.IO) {
            val startedAt = SystemClock.elapsedRealtime()
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = LATENCY_TIMEOUT_MS
                    readTimeout = LATENCY_TIMEOUT_MS
                    requestMethod = "GET"
                    useCaches = false
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/json")
                    if (apiKey.isNotBlank()) setRequestProperty("CG-API-KEY", apiKey)
                }
                val httpCode = connection.responseCode
                when {
                    httpCode == 429 -> RATE_LIMITED_LATENCY_MS
                    httpCode == 401 || httpCode == 403 -> AUTH_ERROR_LATENCY_MS
                    httpCode !in 200..299 -> UNREACHABLE_LATENCY_MS
                    else -> {
                        val body = try {
                            connection.inputStream.bufferedReader().use { it.readText() }
                        } catch (_: Exception) {
                            connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        }
                        classifyCoinGlassBody(body)
                            ?.let { measured -> if (measured) SystemClock.elapsedRealtime() - startedAt else classifyCoinGlassFailure(body) }
                            ?: SystemClock.elapsedRealtime() - startedAt
                    }
                }
            } catch (_: Exception) {
                UNREACHABLE_LATENCY_MS
            } finally {
                // Keep the underlying socket pooled for warm RTT on subsequent
                // probes instead of forcing a cold TLS handshake every time.
                // connection?.disconnect()
            }
        }

        /** Returns true when the body reports CoinGlass business success (code == "0" or 0). */
        internal fun isCoinGlassSuccess(body: String): Boolean =
            classifyCoinGlassBody(body) == true

        private fun classifyCoinGlassBody(body: String): Boolean? = runCatching {
            val code = JSONObject(body).opt("code") ?: return@runCatching null
            when (code) {
                is Number -> code.toInt() == 0
                is String -> code == "0"
                else -> null
            }
        }.getOrNull()

        private fun classifyCoinGlassFailure(body: String): Long = runCatching {
            val code = JSONObject(body).opt("code")
            val codeStr = code?.toString().orEmpty()
            when (codeStr) {
                "429" -> RATE_LIMITED_LATENCY_MS
                "401", "400", "403" -> AUTH_ERROR_LATENCY_MS
                else -> UNREACHABLE_LATENCY_MS
            }
        }.getOrDefault(UNREACHABLE_LATENCY_MS)
    }

    suspend fun probeBinancePing(): Long = probeBinancePing(latencyProbe).first

    fun isDeviceInLowPowerMode(): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode ?: false

    fun readAvailableRamMb(): Int {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        return (memoryInfo.availMem / (1024L * 1024L)).toInt()
    }

    /**
     * True when the OS reports MODERATE thermal throttling or worse (API 30+).
     * On older APIs this conservatively returns false — the RAM/latency/low-power
     * guardrails still apply.
     */
    fun isDeviceThermallyThrottled(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.currentThermalStatus >= THERMAL_THROTTLE_THRESHOLD
    }

    /** -1 when the sticky battery broadcast is unavailable. */
    fun readBatteryLevelPct(): Int {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return -1
        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return -1
        return (level * 100) / scale
    }

    /** One-shot snapshot combining OS state and bounded mandatory-feed latency probes. */
    suspend fun sample(): HardwareSample {
        val (binanceMs, binanceHost) = probeBinancePing(latencyProbe)
        return HardwareSample(
            binancePingMs = binanceMs,
            binancePingHost = binanceHost,
            coinglassPingMs = latencyProbe(COINGLASS_PING_URL),
            isLowPowerMode = isDeviceInLowPowerMode(),
            isThermallyThrottled = isDeviceThermallyThrottled(),
            availableRamMb = readAvailableRamMb(),
            batteryLevelPct = readBatteryLevelPct()
        )
    }

}
