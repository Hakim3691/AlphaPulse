package dev.daemonlogic.alphapulse.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Real-time provenance telemetry for derivatives fields (Binance primary vs shadow). */
object DerivativesTelemetry {

    data class State(
        val fundingSource: String = "UNKNOWN",
        val openInterestSource: String = "UNKNOWN",
        val historicalOiSource: String = "UNKNOWN",
        val shadowDivergenceCount: Int = 0,
        val lastUpdatedMs: Long = 0L
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun snapshot(): State = _state.value

    fun reportFunding(source: String) {
        _state.update {
            it.copy(
                fundingSource = source,
                shadowDivergenceCount = PublicDerivativesDataSource.shadowDivergences.size,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun reportOpenInterest(source: String) {
        _state.update {
            it.copy(
                openInterestSource = source,
                shadowDivergenceCount = PublicDerivativesDataSource.shadowDivergences.size,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun reportHistoricalOi(source: String) {
        _state.update {
            it.copy(
                historicalOiSource = source,
                shadowDivergenceCount = PublicDerivativesDataSource.shadowDivergences.size,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun reset() {
        _state.value = State()
    }
}