package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.BoardRole
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignFamily
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.LadderSlice
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.model.OrderType
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.StopLogic
import dev.daemonlogic.alphapulse.data.model.TakeProfitTarget
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.data.remote.BinanceSignedClient
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionPolicy
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityPlacementMode
import dev.daemonlogic.alphapulse.domain.adaptive.MicroPressure
import dev.daemonlogic.alphapulse.ui.LiveOrderStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Routing of the computed liquidity placement mode through the order path. */
class LiquidityModeRoutingBddSpec {

    private val apiKey = "key".toCharArray()
    private val secret = "secret".toCharArray()

    private fun policy(mode: LiquidityPlacementMode, symbol: String = "BTCUSDT") =
        LiquidityExecutionPolicy(
            symbol = symbol,
            mode = mode,
            assessedAtMs = 0L,
            referencePrice = 150.0,
            bestBid = 149.5,
            bestAsk = 150.5,
            spreadPct = 0.1,
            bidDepthUsd = 100_000.0,
            askDepthUsd = 100_000.0,
            pressure = MicroPressure.NEUTRAL,
            fundingRatePct = 0.0,
            bookValid = true
        )

    private fun campaign(symbol: String = "BTCUSDT"): Campaign = Campaign(
        id = "${symbol}_LONG",
        asset = symbol,
        family = CampaignFamily.SUPPORT_LONG,
        regime = MarketRegime.BULLISH_CONTINUATION,
        role = BoardRole.PRIMARY,
        priorityScore = 80.0,
        sizeBudgetUsd = 1000.0,
        sizeMultiplier = 1.0,
        entryLadder = listOf(
            LadderSlice(
                sliceIndex = 1,
                price = 150.0,
                qty = 10.0,
                notionalUsd = 1000.0,
                orderType = OrderType.PASSIVE_LIMIT,
                isFilled = false,
                isResting = true
            )
        ),
        stopLogic = StopLogic(45, 70, 145.0),
        targets = listOf(TakeProfitTarget("Forecast 1h", 154.5, 50)),
        invalidationScore = 10,
        topReasons = emptyList(),
        status = CampaignState.STAGED
    )

    private class ModeRecordingPort : SignedOrderPort {
        val placedModes = mutableListOf<String>()
        val placedIds = mutableListOf<String>()

        override suspend fun placeOrder(
            symbol: String,
            side: String,
            orderType: String,
            qty: Double,
            price: Double?,
            stopPrice: Double?,
            reduceOnly: Boolean,
            clientOrderId: String,
            apiKey: CharArray,
            secret: CharArray,
            timeInForce: String?,
            liquidityMode: String
        ): BinanceSignedClient.OrderResult {
            placedModes += liquidityMode
            placedIds += clientOrderId
            return BinanceSignedClient.OrderResult(true, 42L, null, "NEW", null)
        }

        override suspend fun cancelOrder(
            symbol: String,
            clientOrderId: String,
            apiKey: CharArray,
            secret: CharArray
        ) = BinanceSignedClient.OrderResult(true, 42L, null, "CANCELED", null)

        override suspend fun cancelAllOpenOrders(symbol: String, apiKey: CharArray, secret: CharArray) = true

        override suspend fun fetchOpenOrders(
            symbol: String,
            apiKey: CharArray,
            secret: CharArray
        ): List<BinanceSignedClient.OpenOrder> = emptyList()

        override suspend fun createListenKey(apiKey: CharArray): String? = "listen-key"

        override suspend fun keepAliveListenKey(apiKey: CharArray): Boolean = true
    }

    @Test
    fun `given a passive maker policy, when staged, then the intent carries PASSIVE_MAKER`() = runBlocking {
        val c = campaign()
        val plan = OrderStager().plan(
            listOf(c), ExecutionMode.SCALED_LIVE, RiskEnvelope(), VenueHealth(), true,
            liquidityPolicy = { policy(LiquidityPlacementMode.PASSIVE_MAKER) }
        )
        assertTrue(plan.entries.all { it.liquidityMode == "PASSIVE_MAKER" })
        assertTrue(plan.exits.all { it.liquidityMode == "PASSIVE_MAKER" })
    }

    @Test
    fun `given a cross spread policy, when staged, then the intent carries CROSS_SPREAD`() = runBlocking {
        val c = campaign()
        val plan = OrderStager().plan(
            listOf(c), ExecutionMode.SCALED_LIVE, RiskEnvelope(), VenueHealth(), true,
            liquidityPolicy = { policy(LiquidityPlacementMode.CROSS_SPREAD) }
        )
        assertTrue(plan.entries.all { it.liquidityMode == "CROSS_SPREAD" })
        assertTrue(plan.exits.all { it.liquidityMode == "CROSS_SPREAD" })
    }

    @Test
    fun `given a delay entry policy, when staged, then the entry is deferred and the policy mode is DELAY_ENTRY`() = runBlocking {
        val c = campaign()
        val plan = OrderStager().plan(
            listOf(c), ExecutionMode.SCALED_LIVE, RiskEnvelope(), VenueHealth(), true,
            liquidityPolicy = { policy(LiquidityPlacementMode.DELAY_ENTRY) }
        )
        assertTrue(plan.intents.isEmpty())
        assertTrue(plan.deferred.isNotEmpty())
        assertTrue(plan.deferred.all { it.policy.mode == LiquidityPlacementMode.DELAY_ENTRY })
    }

    @Test
    fun `given a staged plan, when submitted, then the signed adapter receives the computed mode`() = runBlocking {
        val c = campaign()
        val port = ModeRecordingPort()
        val plan = OrderStager().plan(
            listOf(c), ExecutionMode.SCALED_LIVE, RiskEnvelope(), VenueHealth(), true,
            liquidityPolicy = { policy(LiquidityPlacementMode.CROSS_SPREAD) }
        )
        LiveOrderCoordinator(port).submit(plan, apiKey, secret)
        assertTrue(port.placedModes.isNotEmpty())
        assertTrue(port.placedModes.all { it == "CROSS_SPREAD" })
    }

    @Test
    fun `given a live desk route, when the policy is passive maker, then the note records the routed mode`() = runBlocking {
        val c = campaign()
        val port = ModeRecordingPort()
        val notes = mutableListOf<String>()
        val desk2 = LiveOrderDesk(
            coordinator = LiveOrderCoordinator(port),
            hasActiveSession = { true },
            credentials = { apiKey to secret },
            campaignsOf = { listOf(c) },
            applyCampaign = {},
            note = { _, _, message -> notes += message },
            onRejectStreak = { _, _ -> },
            publish = {},
            liquidityPolicyFor = { policy(LiquidityPlacementMode.PASSIVE_MAKER) }
        )
        desk2.route(listOf(c), ExecutionMode.SCALED_LIVE, RiskEnvelope(), VenueHealth())
        assertTrue(notes.any { it.contains("PASSIVE_MAKER") })
        val entryId = ClientOrderIds.forSlice(c.id, 1)
        assertEquals(LiveOrderStatus.STAGED, desk2.liveOrderRecords[entryId]!!.status)
    }
}
