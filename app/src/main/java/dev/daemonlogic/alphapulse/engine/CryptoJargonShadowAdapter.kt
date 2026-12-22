package dev.daemonlogic.alphapulse.engine

/**
 * Shadow adapter for Crypto Jargon. Crypto Jargon exposes no documented public REST API
 * for per-symbol derivatives, so every endpoint is explicitly unsupported. The adapter
 * never performs network I/O on the critical path and never corrupts LiveEvidence.
 */
object CryptoJargonShadowAdapter {

    const val NO_FALLBACK_ENDPOINT = "NO_FALLBACK_ENDPOINT"
    const val UNSUPPORTED_BY_SHADOW = "UNSUPPORTED_BY_SHADOW"

    /** Endpoints Crypto Jargon can shadow. Empty: none supported today. */
    fun supportedEndpoints(): Set<String> = emptySet()

    fun canShadow(endpoint: String): Boolean = endpoint in supportedEndpoints()

    /** All shadow calls return null / empty, recording an explicit unsupported state. */
    suspend fun shadowFunding(symbol: String): Double? = null
    suspend fun shadowOpenInterest(symbol: String): Double? = null
    suspend fun shadowHistoricalOi(symbol: String): List<Double>? = null

    /** Reason string for telemetry when a shadow endpoint is unavailable. */
    fun unsupportedReason(endpoint: String): String =
        if (canShadow(endpoint)) UNSUPPORTED_BY_SHADOW else NO_FALLBACK_ENDPOINT
}