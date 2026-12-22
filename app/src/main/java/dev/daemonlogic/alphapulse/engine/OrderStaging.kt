package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.OrderType
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.data.remote.BinanceSignedClient
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionPolicy
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityPlacementMode

/**
 * One concrete Binance order derived from a campaign ladder slice.
 *
 * A leg produces two of these: the entry that opens the slice, and a reduce-only
 * take-profit that closes it. [reduceOnly] tells them apart on the wire and in
 * reconciliation.
 */
data class OrderIntent(
    val symbol: String,
    val side: String,
    val type: String,
    val qty: Double,
    val price: Double?,
    val stopPrice: Double?,
    val reduceOnly: Boolean,
    val clientOrderId: String,
    val campaignId: String,
    val sliceIndex: Int,
    /** The campaign's first take-profit, priced from AlphaPulse's forecast ladder. */
    val takeProfitPrice: Double?,
    /** Binance time-in-force: GTX for post-only maker, IOC for marketable cross. */
    val timeInForce: String? = null,
    /** True when the entry must rest as maker only and must never cross the book. */
    val postOnly: Boolean = false,
    /** Liquidity Execution Engine mode that selected this placement. */
    val liquidityMode: String = ""
)

/** Why one leg was not staged. Recorded, never silently dropped (§33). */
data class StagingRejection(
    val campaignId: String,
    val sliceIndex: Int,
    val clientOrderId: String,
    val reason: String
)

/** One campaign whose entry the Liquidity Execution Engine asked to delay. */
data class DeferredEntry(
    val campaign: Campaign,
    val policy: LiquidityExecutionPolicy,
    val reason: String
)

/** Everything staging decided: what to submit, what to defer, and what it refused. */
data class StagingPlan(
    val intents: List<OrderIntent>,
    val rejections: List<StagingRejection>,
    val deferred: List<DeferredEntry> = emptyList()
) {
    val isEmpty: Boolean get() = intents.isEmpty() && deferred.isEmpty()

    /** Opening orders only. */
    val entries: List<OrderIntent> get() = intents.filter { !it.reduceOnly }

    /** Reduce-only take-profit exits. */
    val exits: List<OrderIntent> get() = intents.filter { it.reduceOnly }
}

/**
 * Deterministic client order ids.
 *
 * `<campaignId>_<sliceIndex>` for an entry and `<campaignId>_<sliceIndex>_tp` for its
 * take-profit. Both are stable for a given plan, so re-staging after a restart
 * resolves to the same ids and Binance refuses a duplicate (`-2010` duplicate client
 * order id) instead of silently opening a second position. Entry ids are unchanged
 * from the first released scheme, so nothing already resting on a restart is
 * re-issued under a different id.
 */
object ClientOrderIds {

    const val MAX_LENGTH = 36

    fun forSlice(campaignId: String, sliceIndex: Int): String {
        val raw = "${campaignId}_$sliceIndex"
        if (raw.length <= MAX_LENGTH) return raw
        val suffix = "_$sliceIndex"
        val prefix = campaignId.take(MAX_LENGTH - suffix.length)
        return "$prefix$suffix"
    }

    /** The reduce-only take-profit that closes the slice opened by [forSlice]. */
    fun forTakeProfit(campaignId: String, sliceIndex: Int): String {
        val raw = "${campaignId}_${sliceIndex}_tp"
        if (raw.length <= MAX_LENGTH) return raw
        val suffix = "_${sliceIndex}_tp"
        val prefix = campaignId.take(MAX_LENGTH - suffix.length)
        return "$prefix$suffix"
    }
}

/**
 * Turns planned campaigns into Binance order intents, subject to the existing
 * guardrails: one entry per resting slice plus one reduce-only take-profit priced at
 * the forecast target the campaign already carries.
 *
 * Nothing here talks to the network: [LiveOrderCoordinator] submits the plan. That
 * split is what makes the guardrail behaviour testable without an exchange.
 */
class OrderStager(private val riskEngine: RiskEngine = RiskEngine()) {

    /**
     * @param alreadyStaged client order ids already submitted this session — the
     *   idempotency set. A leg (entry or exit) whose id is present is skipped, so
     *   re-planning the same campaigns after a restart cannot double-fire.
     */
    fun plan(
        campaigns: List<Campaign>,
        mode: ExecutionMode,
        envelope: RiskEnvelope,
        venueHealth: VenueHealth,
        hasActiveSession: Boolean,
        alreadyStaged: Set<String> = emptySet(),
        liquidityPolicy: (Campaign) -> LiquidityExecutionPolicy? = { null }
    ): StagingPlan {
        val intents = mutableListOf<OrderIntent>()
        val rejections = mutableListOf<StagingRejection>()
        val deferred = mutableListOf<DeferredEntry>()

        if (mode != ExecutionMode.CAPPED_LIVE && mode != ExecutionMode.SCALED_LIVE) {
            return StagingPlan(emptyList(), rejectAll(campaigns, "Mode ${mode.name} does not submit exchange orders"))
        }
        if (!hasActiveSession) {
            return StagingPlan(emptyList(), rejectAll(campaigns, "No active API session"))
        }
        if (ExecutionGuardrails.staleFeedAction(venueHealth) == ExecutionGuardrails.StaleFeedAction.SUPPRESS_AND_TRIM) {
            return StagingPlan(emptyList(), rejectAll(campaigns, "Data feed stale; staging suppressed"))
        }

        for (campaign in campaigns) {
            // C-63: this is the live routing path, so health is judged as a live mode.
            val (allowed, reason) = riskEngine.validateCampaignStaging(
                campaign, campaigns, envelope, venueHealth, mode
            )
            if (!allowed) {
                campaign.entryLadder.forEach { slice ->
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        ClientOrderIds.forSlice(campaign.id, slice.sliceIndex),
                        reason ?: "Campaign rejected by risk engine"
                    )
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex),
                        reason ?: "Campaign rejected by risk engine"
                    )
                }
                continue
            }
            if (campaign.status == CampaignState.SUPPRESSED || campaign.status == CampaignState.CANCELLED) {
                campaign.entryLadder.forEach { slice ->
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        ClientOrderIds.forSlice(campaign.id, slice.sliceIndex),
                        "Campaign ${campaign.status.name} — not stageable"
                    )
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex),
                        "Campaign ${campaign.status.name} — not stageable"
                    )
                }
                continue
            }

            val policy = liquidityPolicy(campaign) ?: LiquidityExecutionPolicy.unavailable(
                symbol = campaign.asset,
                atMs = 0L,
                reason = "No live L2 liquidity policy for ${campaign.asset}"
            )
            if (policy.mode == LiquidityPlacementMode.DELAY_ENTRY) {
                val hasPendingEntry = campaign.entryLadder.any { slice ->
                    !slice.isFilled && slice.isResting &&
                        ClientOrderIds.forSlice(campaign.id, slice.sliceIndex) !in alreadyStaged
                }
                if (hasPendingEntry) {
                    deferred += DeferredEntry(
                        campaign = campaign,
                        policy = policy,
                        reason = policy.reason ?: "Liquidity engine requested delayed entry"
                    )
                }
                continue
            }
            if (policy.mode == LiquidityPlacementMode.CROSS_SPREAD &&
                (!policy.bookValid || policy.bestBid == null || policy.bestAsk == null)
            ) {
                campaign.entryLadder.forEach { slice ->
                    val reason = "CROSS_SPREAD requires a valid L2 book"
                    rejections += rejection(campaign, slice.sliceIndex, ClientOrderIds.forSlice(campaign.id, slice.sliceIndex), reason)
                    rejections += rejection(campaign, slice.sliceIndex, ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex), reason)
                }
                continue
            }

            val takeProfitPrice = campaign.targets.firstOrNull()?.price
            for (slice in campaign.entryLadder) {
                val entryId = ClientOrderIds.forSlice(campaign.id, slice.sliceIndex)
                val tpId = ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex)
                if (slice.isFilled || !slice.isResting) continue

                val capScale = if (mode == ExecutionMode.CAPPED_LIVE && campaign.sizeBudgetUsd > 0.0) {
                    val cap = envelope.cappedNotionalPerCampaignUsd
                    (cap / campaign.sizeBudgetUsd).coerceIn(0.0, 1.0)
                } else 1.0
                val qty = slice.qty * capScale
                val side = if (campaign.isLong) "BUY" else "SELL"

                val crossPrice = if (policy.mode == LiquidityPlacementMode.CROSS_SPREAD &&
                    slice.orderType == OrderType.PASSIVE_LIMIT
                ) {
                    if (campaign.isLong) policy.bestAsk else policy.bestBid
                } else slice.price
                val entryTimeInForce = when {
                    policy.mode == LiquidityPlacementMode.PASSIVE_MAKER &&
                        slice.orderType == OrderType.PASSIVE_LIMIT -> "GTX"
                    policy.mode == LiquidityPlacementMode.CROSS_SPREAD &&
                        slice.orderType == OrderType.PASSIVE_LIMIT -> "IOC"
                    slice.orderType == OrderType.PASSIVE_LIMIT || slice.orderType == OrderType.STOP_LIMIT -> "GTC"
                    else -> null
                }
                val entryPostOnly = policy.mode == LiquidityPlacementMode.PASSIVE_MAKER &&
                    slice.orderType == OrderType.PASSIVE_LIMIT
                if (!qty.isFinite() || qty <= 0.0 || crossPrice == null || !crossPrice.isFinite() || crossPrice <= 0.0) {
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        entryId,
                        "Non-positive or non-finite quantity/price (qty=$qty, price=$crossPrice)"
                    )
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        tpId,
                        "Entry not stageable, so its take-profit is not staged"
                    )
                    continue
                }

                val entryStaged = entryId in alreadyStaged
                if (!entryStaged) {
                    intents += OrderIntent(
                        symbol = campaign.asset,
                        side = side,
                        type = binanceType(slice.orderType),
                        qty = qty,
                        price = crossPrice,
                        stopPrice = if (slice.orderType == OrderType.PASSIVE_LIMIT) null else slice.price,
                        reduceOnly = false,
                        clientOrderId = entryId,
                        campaignId = campaign.id,
                        sliceIndex = slice.sliceIndex,
                        takeProfitPrice = takeProfitPrice,
                        timeInForce = entryTimeInForce,
                        postOnly = entryPostOnly,
                        liquidityMode = policy.mode.name
                    )
                }

                // The exit closes exactly what this slice opened. Staging the exit is
                // independent of the entry's id: an entry already resting from an
                // earlier run still needs its take-profit.
                if (tpId in alreadyStaged) continue
                if (takeProfitPrice == null || takeProfitPrice <= 0.0) {
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        tpId,
                        "No forecast take-profit target on the campaign plan"
                    )
                    continue
                }
                if (qty > slice.qty + QTY_EPSILON) {
                    rejections += rejection(
                        campaign,
                        slice.sliceIndex,
                        tpId,
                        "Reduce-only quantity $qty exceeds the staged entry size ${slice.qty}"
                    )
                    continue
                }
                intents += OrderIntent(
                    symbol = campaign.asset,
                    side = if (campaign.isLong) "SELL" else "BUY",
                    type = TAKE_PROFIT_MARKET,
                    qty = qty,
                    price = null,
                    // TAKE_PROFIT_MARKET triggers on stopPrice; the forecast target is
                    // the trigger, so the exit cannot be left behind by a fast move.
                    stopPrice = takeProfitPrice,
                    reduceOnly = true,
                    clientOrderId = tpId,
                    campaignId = campaign.id,
                    sliceIndex = slice.sliceIndex,
                    takeProfitPrice = takeProfitPrice,
                    liquidityMode = policy.mode.name
                )
            }
        }
        return StagingPlan(intents, rejections, deferred)
    }

    private fun rejectAll(campaigns: List<Campaign>, reason: String): List<StagingRejection> =
        campaigns.flatMap { campaign ->
            campaign.entryLadder.flatMap { slice ->
                listOf(
                    rejection(campaign, slice.sliceIndex, ClientOrderIds.forSlice(campaign.id, slice.sliceIndex), reason),
                    rejection(campaign, slice.sliceIndex, ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex), reason)
                )
            }
        }

    private fun binanceType(orderType: OrderType): String = when (orderType) {
        OrderType.PASSIVE_LIMIT -> "LIMIT"
        OrderType.STOP_LIMIT -> "STOP"
        OrderType.STOP_MARKET -> "STOP_MARKET"
    }

    private fun rejection(campaign: Campaign, sliceIndex: Int, clientOrderId: String, reason: String) =
        StagingRejection(campaign.id, sliceIndex, clientOrderId, reason)

    private companion object {
        const val TAKE_PROFIT_MARKET = "TAKE_PROFIT_MARKET"
        const val QTY_EPSILON = 1e-9
    }
}

/**
 * The exchange port. A narrow interface so staging/cancel logic is exercised
 * against a fake in tests and against [BinanceSignedClient] in production.
 */
interface SignedOrderPort {
    suspend fun placeOrder(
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
        timeInForce: String? = null,
        liquidityMode: String = ""
    ): BinanceSignedClient.OrderResult

    suspend fun cancelOrder(
        symbol: String,
        clientOrderId: String,
        apiKey: CharArray,
        secret: CharArray
    ): BinanceSignedClient.OrderResult

    suspend fun cancelAllOpenOrders(symbol: String, apiKey: CharArray, secret: CharArray): Boolean

    suspend fun fetchOpenOrders(
        symbol: String,
        apiKey: CharArray,
        secret: CharArray
    ): List<BinanceSignedClient.OpenOrder>

    suspend fun createListenKey(apiKey: CharArray): String?

    suspend fun keepAliveListenKey(apiKey: CharArray): Boolean

    /** Releases the venue-side key; a port that cannot release one reports false. */
    suspend fun closeListenKey(apiKey: CharArray): Boolean = false
}

/** Production adapter: the real signed REST client, unchanged. */
object BinanceSignedOrderPort : SignedOrderPort {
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
    ) = BinanceSignedClient.placeOrder(
        symbol = symbol,
        side = side,
        orderType = orderType,
        qty = qty,
        price = price,
        stopPrice = stopPrice,
        reduceOnly = reduceOnly,
        clientOrderId = clientOrderId,
        apiKey = apiKey,
        secret = secret,
        timeInForce = timeInForce,
        liquidityMode = liquidityMode
    )

    override suspend fun cancelOrder(
        symbol: String,
        clientOrderId: String,
        apiKey: CharArray,
        secret: CharArray
    ) = BinanceSignedClient.cancelOrder(symbol, clientOrderId, apiKey, secret)

    override suspend fun cancelAllOpenOrders(symbol: String, apiKey: CharArray, secret: CharArray) =
        BinanceSignedClient.cancelAllOpenOrders(symbol, apiKey, secret)

    override suspend fun fetchOpenOrders(symbol: String, apiKey: CharArray, secret: CharArray) =
        BinanceSignedClient.fetchOpenOrders(symbol, apiKey, secret)

    override suspend fun createListenKey(apiKey: CharArray) = BinanceSignedClient.createListenKey(apiKey)

    override suspend fun keepAliveListenKey(apiKey: CharArray) = BinanceSignedClient.keepAliveListenKey(apiKey)

    override suspend fun closeListenKey(apiKey: CharArray) = BinanceSignedClient.closeListenKey(apiKey)
}
