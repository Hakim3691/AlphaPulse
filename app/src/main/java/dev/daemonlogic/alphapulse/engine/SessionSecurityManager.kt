package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.VenueHealth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phase 1 hardening (Spec §3, Appendix B):
 *  - Credentials are held as char arrays and zeroized in place on every wipe, so the
 *    immutable-String interned copies from earlier revisions cannot linger in RAM.
 *  - Diagnostics now feed feed-staleness into the health gate: a mandatory feed that
 *    fails its latency probe (>= UNREACHABLE_LATENCY_MS) marks the venue stale.
 *
 * Zero persistence mandate unchanged: nothing here touches disk, SharedPreferences,
 * or any database.
 */
class SessionSecurityManager {

    private var ephemeralApiKeyChars: CharArray? = null
    private var ephemeralApiSecretChars: CharArray? = null

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _venueHealth = MutableStateFlow(VenueHealth())
    val venueHealth: StateFlow<VenueHealth> = _venueHealth.asStateFlow()

    private val recentBinancePings = ArrayDeque<Long>(5)
    private var binancePingEwma: Double? = null

    fun startSession(key: String, secret: String) {
        if (key.isNotBlank() && secret.isNotBlank()) {
            // Replace any prior credentials, zeroizing them first.
            zeroize()
            ephemeralApiKeyChars = key.trim().toCharArray()
            ephemeralApiSecretChars = secret.trim().toCharArray()
            _isSessionActive.value = true
        }
    }

    /**
     * Suspension Wipe (Spec §3): zeroes credential buffers in place, then clears them,
     * and deactivates the session immediately.
     */
    fun terminateSessionAndWipeRam() {
        zeroize()
        _isSessionActive.value = false
    }

    /** Zeroizes any currently held credential buffers in place, then clears them. */
    private fun zeroize() {
        ephemeralApiKeyChars?.fill('\u0000')
        ephemeralApiSecretChars?.fill('\u0000')
        ephemeralApiKeyChars = null
        ephemeralApiSecretChars = null
    }

    fun hasValidActiveSession(): Boolean {
        val key = ephemeralApiKeyChars
        return _isSessionActive.value && key != null && key.isNotEmpty()
    }

    /**
     * Phase 4 (Spec §22): copies the active credentials out for exactly one signing
     * operation. The originals are never exposed; the caller must zeroize both copies
     * (Arrays.fill 0) immediately after the signed call completes.
     */
    fun copyCredentials(): Pair<CharArray, CharArray>? {
        val key = ephemeralApiKeyChars
        val secret = ephemeralApiSecretChars
        if (key == null || key.isEmpty() || secret == null || secret.isEmpty() || !_isSessionActive.value) return null
        return Pair(key.copyOf(), secret.copyOf())
    }

    fun updateHardwareDiagnostics(
        pingBinance: Long,
        pingCoinGlass: Long,
        isLowPower: Boolean,
        isThrottled: Boolean,
        availableRamMb: Int
    ) {
        val isRamConstrained = availableRamMb < RAM_FLOOR_MB
        // C-63: the mandatory execution feed is Binance. The optional CoinGlass probe
        // answering slowly must not mark that feed stale — it was the reason every Paper
        // board was suppressed on a device whose CoinGlass endpoint was unreachable.
        val isFeedStale = pingBinance >= HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS

        // Rolling/EWMA classification to avoid single-sample spike flapping.
        val isLatencySpike = if (pingBinance >= HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS) {
            true
        } else {
            recentBinancePings.addLast(pingBinance)
            if (recentBinancePings.size > 5) recentBinancePings.removeFirst()
            binancePingEwma = if (binancePingEwma == null) {
                pingBinance.toDouble()
            } else {
                0.3 * pingBinance + 0.7 * binancePingEwma!!
            }
            (binancePingEwma ?: pingBinance.toDouble()) > LATENCY_SPIKE_BINANCE_MS
        }

        _venueHealth.value = _venueHealth.value.copy(
            binancePingMs = pingBinance,
            coinglassPingMs = pingCoinGlass,
            isLatencySpike = isLatencySpike,
            isLowPowerMode = isLowPower,
            isThermallyThrottled = isThrottled,
            availableRamMb = availableRamMb,
            isRamConstrained = isRamConstrained,
            isFeedStale = isFeedStale
        )
    }

    companion object {
        const val RAM_FLOOR_MB = 800
        const val LATENCY_SPIKE_BINANCE_MS = 500L
        const val BINANCE_LATENCY_ELEVATED_MS = 250L
        const val LATENCY_SPIKE_COINGLASS_MS = 150L
    }
}
