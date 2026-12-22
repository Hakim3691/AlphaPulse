package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveConfig
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionPolicy
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityPlacementMode
import dev.daemonlogic.alphapulse.domain.adaptive.MicroPressure
import dev.daemonlogic.alphapulse.ui.LiveLeg
import dev.daemonlogic.alphapulse.ui.LiveOrderRecord
import dev.daemonlogic.alphapulse.ui.LiveOrderStatus
import dev.daemonlogic.alphapulse.ui.LiveOrderViewState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Arrays
import kotlin.math.abs

/**
 * The live order wiring a board goes through: stage the ladder, delay entries that the
 * Liquidity Execution Engine defers, cancel what is staged, and record what the venue
 * answered.
 *
 * This is the sequencing that used to live inside the ViewModel, lifted out so it can be
 * driven end to end against a [SignedOrderPort] fake. It composes the pieces that already
 * exist — [OrderStager] decides the order style from the live liquidity policy,
 * [LiveOrderCoordinator] talks to the venue, [LiveOrderViewState] maps outcomes to board
 * records — and owns the per-session bookkeeping none of them can: routed client ids,
 * deferred-entry holds, and the display record for each.
 */
class LiveOrderDesk(
    private val coordinator: LiveOrderCoordinator = LiveOrderCoordinator(BinanceSignedOrderPort),
    private val stager: OrderStager = OrderStager(),
    private val hasActiveSession: () -> Boolean,
    private val credentials: () -> Pair<CharArray, CharArray>?,
    private val campaignsOf: () -> List<Campaign>,
    private val applyCampaign: (Campaign) -> Unit,
    private val note: suspend (campaignId: String, code: String, message: String) -> Unit,
    private val onRejectStreak: (symbol: String, rejects: Int) -> Unit,
    private val publish: () -> Unit,
    /** Structured scope for DELAY_ENTRY timers; production passes the ViewModel scope. */
    private val scope: CoroutineScope? = null,
    private val delayMs: Long = AdaptiveConfig.DELAY_ENTRY_WAIT_MS,
    private val ttlMs: Long = AdaptiveConfig.DELAY_ENTRY_TTL_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
    /** Latest live L2 policy per symbol; null means no valid book, never CROSS_SPREAD. */
    private val liquidityPolicyFor: (String) -> LiquidityExecutionPolicy? = { null },
    private val riskEnvelopeFor: () -> RiskEnvelope? = { null },
    private val venueHealthFor: () -> VenueHealth? = { null }
) {

    /** Client order ids this session submitted and the venue still holds. */
    val routedClientIds: MutableSet<String> = linkedSetOf()

    /** Display records for staged orders, keyed by client order id. */
    val liveOrderRecords: MutableMap<String, LiveOrderRecord> = linkedMapOf()

    private data class PendingEntryHold(
        val campaignId: String,
        val symbol: String,
        val campaign: Campaign,
        val policy: LiquidityExecutionPolicy,
        val appMode: ExecutionMode,
        val envelope: RiskEnvelope,
        val venueHealth: VenueHealth,
        val scheduledAtMs: Long,
        val expiresAtMs: Long,
        val entryIds: Set<String>,
        val takeProfitIds: Set<String>,
        var job: Job? = null
    )

    private val lock = Any()
    private val pendingHolds = mutableMapOf<String, PendingEntryHold>()
    private val pendingClientIds = mutableSetOf<String>()

    /**
     * §22/§36: stages and routes resting slices for live modes with a valid session.
     *
     * Nothing is submitted for a board the guardrails refuse: each refusal is recorded
     * against its client id instead, so a blocked slice is visible rather than silent.
     * The Liquidity Execution Engine policy decides the entry style:
     *  - PASSIVE_MAKER: post-only GTX limit at the planned level;
     *  - CROSS_SPREAD: IOC limit at the live opposite best quote;
     *  - DELAY_ENTRY: no order now, re-validated after the configured hold.
     */
    suspend fun route(
        boards: List<Campaign>,
        mode: ExecutionMode,
        envelope: RiskEnvelope,
        venueHealth: VenueHealth
    ) {
        if (mode != ExecutionMode.CAPPED_LIVE && mode != ExecutionMode.SCALED_LIVE) return
        if (!hasActiveSession()) return
        val toRoute = boards.filter { board ->
            board.status == CampaignState.STAGED && synchronized(lock) { board.id !in pendingHolds }
        }
        if (toRoute.isEmpty()) return

        val plan = stager.plan(
            campaigns = toRoute,
            mode = mode,
            envelope = envelope,
            venueHealth = venueHealth,
            hasActiveSession = true,
            alreadyStaged = routedClientIds,
            liquidityPolicy = { campaign ->
                liquidityPolicyFor(campaign.asset) ?: LiquidityExecutionPolicy.unavailable(
                    symbol = campaign.asset,
                    atMs = nowMs(),
                    reason = "No live L2 snapshot for ${campaign.asset}"
                )
            }
        )
        // §33: a guardrail refusal is a recorded decision, never a silent drop.
        for (rejection in plan.rejections) {
            liveOrderRecords[rejection.clientOrderId] = LiveOrderRecord(
                clientOrderId = rejection.clientOrderId,
                leg = LiveOrderViewState.legOf(rejection.clientOrderId),
                status = LiveOrderStatus.REJECTED,
                reason = rejection.reason
            )
            note(
                rejection.campaignId,
                "GUARDRAIL_BLOCKED",
                "slice ${rejection.sliceIndex} not staged: ${rejection.reason}"
            )
        }
        for (deferred in plan.deferred) {
            scheduleDeferred(deferred, mode, envelope, venueHealth)
        }
        if (plan.intents.isEmpty()) {
            if (plan.deferred.isNotEmpty()) publish()
            return
        }

        val creds = credentials() ?: return
        // §33: the pause a reject streak triggers is per symbol, so a refusal is
        // counted against the symbol that was refused — never the first board's.
        val rejectsBySymbol = toRoute.associate { it.asset to 0 }.toMutableMap()
        try {
            val submissions = coordinator.submit(plan, creds.first, creds.second)
            for (submission in submissions) {
                applySubmission(submission, rejectsBySymbol)
            }
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
        }
        publish()
        rejectsBySymbol.forEach { (symbol, rejects) -> onRejectStreak(symbol, rejects) }
    }

    /** Places a deferred hold's fresh plan after all release checks pass. */
    private suspend fun releaseDeferred(campaignId: String) {
        val hold = synchronized(lock) { pendingHolds[campaignId] } ?: return
        // If cancelPending removed/replaced the hold while the timer woke, do nothing.
        if (!isCurrentHold(hold)) return

        val now = nowMs()
        val latestCampaign = campaignsOf().firstOrNull { it.id == campaignId }
        val envelope = riskEnvelopeFor() ?: hold.envelope
        val venueHealth = venueHealthFor() ?: hold.venueHealth
        val freshPolicy = liquidityPolicyFor(hold.symbol) ?: LiquidityExecutionPolicy.unavailable(
            symbol = hold.symbol,
            atMs = now,
            reason = "No live L2 snapshot at release"
        )
        val rejection = releaseRejection(hold, latestCampaign, freshPolicy, envelope, now)
        if (rejection != null) {
            finishDeferred(hold, rejection, code = "DEFERRED_DROPPED")
            return
        }
        val campaign = latestCampaign ?: return
        if (!hasActiveSession()) {
            finishDeferred(hold, "No active API session at release", code = "DEFERRED_DROPPED")
            return
        }
        val plan = stager.plan(
            campaigns = listOf(campaign),
            mode = hold.appMode,
            envelope = envelope,
            venueHealth = venueHealth,
            hasActiveSession = true,
            alreadyStaged = synchronized(lock) { routedClientIds.toSet() },
            liquidityPolicy = { board ->
                if (board.asset == hold.symbol && board.id == hold.campaignId) freshPolicy
                else liquidityPolicyFor(board.asset)
            }
        )
        val rejectsBySymbol = mutableMapOf(hold.symbol to 0)
        for (rejectionPlan in plan.rejections) {
            liveOrderRecords[rejectionPlan.clientOrderId] = LiveOrderRecord(
                clientOrderId = rejectionPlan.clientOrderId,
                leg = LiveOrderViewState.legOf(rejectionPlan.clientOrderId),
                status = LiveOrderStatus.REJECTED,
                reason = rejectionPlan.reason
            )
            note(
                rejectionPlan.campaignId,
                "GUARDRAIL_BLOCKED",
                "deferred slice ${rejectionPlan.sliceIndex} not staged: ${rejectionPlan.reason}"
            )
            rejectsBySymbol[hold.symbol] = (rejectsBySymbol[hold.symbol] ?: 0) + 1
        }
        if (plan.intents.isEmpty()) {
            finishDeferred(
                hold,
                plan.deferred.firstOrNull()?.reason ?: "Deferred entry produced no fresh order",
                code = "DEFERRED_DROPPED"
            )
            rejectsBySymbol.forEach { (symbol, rejects) -> onRejectStreak(symbol, rejects) }
            return
        }
        val creds = credentials()
        if (creds == null) {
            finishDeferred(hold, "No API credentials at release", code = "DEFERRED_DROPPED")
            return
        }
        try {
            val submissions = coordinator.submit(plan, creds.first, creds.second)
            for (submission in submissions) {
                applySubmission(submission, rejectsBySymbol)
            }
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
        }
        clearPending(hold)
        note(
            hold.campaignId,
            "DEFERRED_RELEASED",
            "${hold.symbol} deferred entry re-validated and routed (${freshPolicy.mode.name})"
        )
        publish()
        rejectsBySymbol.forEach { (symbol, rejects) -> onRejectStreak(symbol, rejects) }
    }

    private suspend fun applySubmission(
        submission: LiveOrderCoordinator.Submission,
        rejectsBySymbol: MutableMap<String, Int>
    ) {
        val intent = submission.intent
        val record = LiveOrderViewState.recordFor(intent, submission.ok, submission.message)
        liveOrderRecords[intent.clientOrderId] = if (submission.postOnlyRejected) {
            record.copy(
                status = LiveOrderStatus.REJECTED,
                reason = "Post-only rejected: ${submission.message ?: "GTX refused by venue"}"
            )
        } else record
        if (submission.ok) {
            routedClientIds += intent.clientOrderId
            note(
                intent.campaignId,
                "ORDER_PLACED",
                "${intent.side} slice ${intent.sliceIndex} routed via ${intent.liquidityMode.ifBlank { "GTC" }} " +
                    "tif=${intent.timeInForce ?: "GTC"} at ${intent.price} " +
                    "(client ${intent.clientOrderId}, TP ${intent.takeProfitPrice})"
            )
        } else {
            rejectsBySymbol[intent.symbol] = (rejectsBySymbol[intent.symbol] ?: 0) + 1
            val code = if (submission.postOnlyRejected) "POST_ONLY_REJECTED" else "ORDER_REJECTED"
            note(
                intent.campaignId,
                code,
                "slice ${intent.sliceIndex} rejected: ${submission.message ?: "unknown"}"
            )
        }
    }

    private suspend fun scheduleDeferred(
        deferred: DeferredEntry,
        appMode: ExecutionMode,
        envelope: RiskEnvelope,
        venueHealth: VenueHealth
    ) {
        val campaign = deferred.campaign
        val pendingSlices = campaign.entryLadder.filter { !it.isFilled && it.isResting }
        val entryIds = pendingSlices.map { ClientOrderIds.forSlice(campaign.id, it.sliceIndex) }
        val tpIds = pendingSlices.map { ClientOrderIds.forTakeProfit(campaign.id, it.sliceIndex) }
        val scheduledAt = nowMs()
        val hold = synchronized(lock) {
            if (campaign.id in pendingHolds) return
            if (entryIds.any { it in routedClientIds || it in pendingClientIds }) return
            val created = PendingEntryHold(
                campaignId = campaign.id,
                symbol = campaign.asset,
                campaign = campaign,
                policy = deferred.policy,
                appMode = appMode,
                envelope = envelope,
                venueHealth = venueHealth,
                scheduledAtMs = scheduledAt,
                expiresAtMs = scheduledAt + ttlMs,
                entryIds = entryIds.toSet(),
                takeProfitIds = tpIds.toSet()
            )
            pendingHolds[campaign.id] = created
            pendingClientIds += entryIds
            pendingClientIds += tpIds
            created
        }
        val reason = "Deferred: ${deferred.reason}"
        for (id in hold.entryIds + hold.takeProfitIds) {
            liveOrderRecords[id] = LiveOrderRecord(
                clientOrderId = id,
                leg = LiveOrderViewState.legOf(id),
                status = LiveOrderStatus.DEFERRED,
                reason = reason
            )
        }
        note(
            hold.campaignId,
            "ENTRY_DEFERRED",
            "${hold.symbol} entry held: ${deferred.reason}"
        )
        publish()

        val targetScope = scope
        if (targetScope == null) {
            finishDeferred(hold, "No coroutine scope for delayed entry", code = "DEFERRED_DROPPED")
            return
        }
        val job = targetScope.launch(start = CoroutineStart.LAZY) {
            delay(delayMs)
            releaseDeferred(campaign.id)
        }
        synchronized(lock) {
            if (pendingHolds[campaign.id] === hold) hold.job = job else job.cancel()
        }
        job.start()
    }

    /** Returns null when the hold is allowed to release, or the exact drop reason. */
    private fun releaseRejection(
        hold: PendingEntryHold,
        campaign: Campaign?,
        fresh: LiquidityExecutionPolicy,
        envelope: RiskEnvelope,
        now: Long
    ): String? {
        if (campaign == null) return "Campaign no longer exists"
        if (campaign.status == CampaignState.CANCELLED || campaign.status == CampaignState.SUPPRESSED) {
            return "Campaign is ${campaign.status.name}"
        }
        if (campaign.entryLadder.none { !it.isFilled && it.isResting }) {
            return "Entry is no longer pending"
        }
        if (envelope.isKillSwitchEngaged) return "Kill-Switch engaged during delay"
        if (envelope.isDailyLossExceeded) return "Daily loss limit hit during delay"
        if (now > hold.expiresAtMs) return "Deferred entry expired (signal TTL)"
        if (!fresh.bookValid) return fresh.reason ?: "L2 book invalid at release"
        if (now - fresh.assessedAtMs > AdaptiveConfig.LIQUIDITY_SNAPSHOT_MAX_AGE_MS) {
            return "L2 book stale at release"
        }
        if (fresh.mode == LiquidityPlacementMode.DELAY_ENTRY) {
            return fresh.reason ?: "Liquidity engine still requires delayed entry"
        }
        val initial = hold.policy
        val oldRef = initial.referencePrice
        val newRef = fresh.referencePrice
        if (oldRef != null && newRef != null && oldRef > 0.0 && newRef > 0.0) {
            val driftPct = abs(newRef - oldRef) / oldRef * 100.0
            if (driftPct > AdaptiveConfig.DELAY_ENTRY_MAX_PRICE_DRIFT_PCT) {
                return "Price drifted ${"%.2f".format(driftPct)}% during delay"
            }
        }
        val spread = fresh.spreadPct
        if (spread == null || !spread.isFinite() || spread > AdaptiveConfig.DELAY_ENTRY_MAX_SPREAD_PCT) {
            return "Spread widened past limit during delay"
        }
        if (fresh.bidDepthUsd < AdaptiveConfig.DELAY_ENTRY_MIN_DEPTH_USD ||
            fresh.askDepthUsd < AdaptiveConfig.DELAY_ENTRY_MIN_DEPTH_USD
        ) {
            return "Book liquidity thinned during delay"
        }
        val long = campaign.isLong
        if (long && fresh.pressure == MicroPressure.ASK_PRESSURE) {
            return "Book flipped against long thesis during delay"
        }
        if (!long && fresh.pressure == MicroPressure.BID_ABSORPTION) {
            return "Book flipped against short thesis during delay"
        }
        fresh.fundingRatePct?.takeIf { it.isFinite() }?.let { funding ->
            if (abs(funding) > AdaptiveConfig.DELAY_ENTRY_MAX_ABS_FUNDING_PCT) {
                return "Funding limit breached during delay"
            }
        }
        return null
    }

    private fun isCurrentHold(hold: PendingEntryHold): Boolean =
        synchronized(lock) { pendingHolds[hold.campaignId] === hold }

    private fun finishDeferred(hold: PendingEntryHold, reason: String, code: String) {
        val removed = synchronized(lock) {
            if (pendingHolds[hold.campaignId] !== hold) return
            pendingHolds.remove(hold.campaignId)
            pendingClientIds.removeAll(hold.entryIds + hold.takeProfitIds)
            hold.job = null
            true
        }
        if (!removed) return
        for (id in hold.entryIds + hold.takeProfitIds) {
            liveOrderRecords[id] = LiveOrderRecord(
                clientOrderId = id,
                leg = LiveOrderViewState.legOf(id),
                status = LiveOrderStatus.REJECTED,
                reason = reason
            )
        }
        publish()
        scope?.launch {
            note(hold.campaignId, code, "${hold.symbol} deferred entry dropped: $reason")
        }
    }

    private fun clearPending(hold: PendingEntryHold) {
        synchronized(lock) {
            if (pendingHolds[hold.campaignId] === hold) pendingHolds.remove(hold.campaignId)
            pendingClientIds.removeAll(hold.entryIds + hold.takeProfitIds)
            hold.job = null
        }
    }

    /**
     * Purges pending DELAY_ENTRY jobs immediately on kill-switch, symbol disable,
     * mode change or teardown. No deferred coroutine can place an order afterwards.
     */
    fun cancelPending(
        symbol: String? = null,
        campaignId: String? = null,
        reason: String = "Deferred entry cancelled"
    ) {
        val victims = synchronized(lock) {
            pendingHolds.values.filter {
                (symbol == null || it.symbol == symbol) &&
                    (campaignId == null || it.campaignId == campaignId)
            }
        }
        for (hold in victims) {
            val job = synchronized(lock) {
                if (pendingHolds[hold.campaignId] !== hold) null else {
                    pendingHolds.remove(hold.campaignId)
                    pendingClientIds.removeAll(hold.entryIds + hold.takeProfitIds)
                    hold.job.also { hold.job = null }
                }
            }
            job?.cancel()
            for (id in hold.entryIds + hold.takeProfitIds) {
                liveOrderRecords[id] = LiveOrderRecord(
                    clientOrderId = id,
                    leg = LiveOrderViewState.legOf(id),
                    status = LiveOrderStatus.CANCELLED,
                    reason = reason
                )
            }
        }
        if (victims.isNotEmpty()) {
            publish()
            scope?.launch {
                victims.forEach { note(it.campaignId, "DEFERRED_CANCELLED", "${it.symbol}: $reason") }
            }
        }
    }

    /**
     * §27: cancels this campaign's staged orders, resolving the fill-beats-cancel race.
     *
     * Only legs the venue can actually hold are cancelled: a resting entry, and a
     * take-profit this session staged. Pending DELAY_ENTRY holds are purged locally first.
     */
    suspend fun cancelStaged(campaign: Campaign) {
        cancelPendingForCampaign(campaign.id, "Campaign cancelled")
        if (!hasActiveSession()) return
        val creds = credentials() ?: return
        try {
            for (slice in campaign.entryLadder.filter { !it.isFilled }) {
                val entryId = ClientOrderIds.forSlice(campaign.id, slice.sliceIndex)
                val tpId = ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex)
                val legs = buildList {
                    if (slice.isResting) add(entryId to LiveLeg.ENTRY)
                    // Only an exit we actually staged is worth cancelling.
                    if (tpId in routedClientIds) add(tpId to LiveLeg.TAKE_PROFIT)
                }
                for ((clientId, leg) in legs) {
                    when (val outcome = coordinator.cancelOne(campaign.asset, clientId, creds.first, creds.second)) {
                        is LiveOrderCoordinator.CancelOutcome.Cancelled -> {
                            routedClientIds -= clientId
                            liveOrderRecords[clientId] =
                                LiveOrderRecord(clientId, leg, LiveOrderStatus.CANCELLED, "Cancelled at venue")
                            note(campaign.id, "ORDER_CANCELLED", "$clientId cancelled at venue")
                        }
                        is LiveOrderCoordinator.CancelOutcome.AlreadyFilled -> {
                            routedClientIds -= clientId
                            liveOrderRecords[clientId] = LiveOrderRecord(
                                clientId,
                                leg,
                                LiveOrderStatus.FILLED,
                                LiveOrderViewState.FILLED_BEFORE_CANCEL
                            )
                            note(campaign.id, "FILL_BEATS_CANCEL", "$clientId filled before cancellation")
                        }
                        is LiveOrderCoordinator.CancelOutcome.Failed -> {
                            liveOrderRecords[clientId] = LiveOrderRecord(
                                clientId,
                                leg,
                                LiveOrderStatus.CANCEL_FAILED,
                                "Cancel refused: ${outcome.reason}"
                            )
                            note(campaign.id, "ORDER_CANCEL_FAILED", "$clientId: ${outcome.reason}")
                        }
                    }
                }
            }
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
            publish()
        }
    }

    private fun cancelPendingForCampaign(campaignId: String, reason: String) {
        cancelPending(campaignId = campaignId, reason = reason)
    }

    /**
     * §27: operator cancel for one staged order from the campaign card.
     *
     * A cancel that loses the race to a fill is booked as a fill — the slice becomes
     * filled and the position is the ladder's problem — never as a cancellation.
     */
    suspend fun cancelLiveOrder(clientOrderId: String) {
        val record = liveOrderRecords[clientOrderId]
            ?: LiveOrderRecord(clientOrderId, LiveOrderViewState.legOf(clientOrderId), LiveOrderStatus.STAGED)
        val campaign = campaignsOf().firstOrNull { clientOrderId.startsWith(it.id) } ?: return
        if (record.status == LiveOrderStatus.DEFERRED) {
            cancelPendingForCampaign(campaign.id, "Operator cancelled deferred entry")
            return
        }
        if (!hasActiveSession()) {
            note(campaign.id, "CANCEL_NO_SESSION", "Cannot cancel $clientOrderId: no API session")
            return
        }
        val creds = credentials() ?: return
        try {
            val outcome = LiveOrderViewState.cancel(
                coordinator = coordinator,
                symbol = campaign.asset,
                clientOrderId = clientOrderId,
                leg = record.leg,
                apiKey = creds.first,
                secret = creds.second
            )
            liveOrderRecords[clientOrderId] = outcome
            when (outcome.status) {
                LiveOrderStatus.CANCELLED -> {
                    routedClientIds -= clientOrderId
                    note(campaign.id, "ORDER_CANCELLED", "$clientOrderId cancelled at venue")
                }
                LiveOrderStatus.FILLED -> {
                    routedClientIds -= clientOrderId
                    markSliceFilled(campaign, clientOrderId, record.leg)?.let(applyCampaign)
                    note(campaign.id, "FILL_BEATS_CANCEL", "$clientOrderId filled before cancellation")
                }
                LiveOrderStatus.CANCEL_FAILED ->
                    note(campaign.id, "ORDER_CANCEL_FAILED", "$clientOrderId: ${outcome.reason}")
                else -> Unit
            }
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
            publish()
        }
    }

    /** Books a fill the venue reported while we asked to cancel (§27). */
    private fun markSliceFilled(campaign: Campaign, clientOrderId: String, leg: LiveLeg): Campaign? {
        val sliceIndex = campaign.entryLadder.firstOrNull { slice ->
            val id = if (leg == LiveLeg.TAKE_PROFIT) {
                ClientOrderIds.forTakeProfit(campaign.id, slice.sliceIndex)
            } else {
                ClientOrderIds.forSlice(campaign.id, slice.sliceIndex)
            }
            id == clientOrderId
        }?.sliceIndex ?: return null
        val ladder = campaign.entryLadder.map { slice ->
            when {
                slice.sliceIndex != sliceIndex -> slice
                leg == LiveLeg.TAKE_PROFIT ->
                    slice.copy(isFilled = true, isResting = false, isClosedAtTarget = true)
                else -> slice.copy(isFilled = true, isResting = false)
            }
        }
        val filled = ladder.filter { it.isFilled }
        val status = when {
            filled.isEmpty() -> campaign.status
            filled.all { it.isClosedAtTarget } -> CampaignState.COMPLETED
            else -> CampaignState.PARTIALLY_FILLED
        }
        return campaign.copy(entryLadder = ladder, status = status)
    }
}
