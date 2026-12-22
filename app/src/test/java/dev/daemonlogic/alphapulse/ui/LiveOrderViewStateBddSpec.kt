package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.data.model.BoardRole
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignFamily
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.LadderSlice
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.model.OrderType
import dev.daemonlogic.alphapulse.data.model.StopLogic
import dev.daemonlogic.alphapulse.data.model.TakeProfitTarget
import dev.daemonlogic.alphapulse.data.remote.BinanceSignedClient
import dev.daemonlogic.alphapulse.engine.ClientOrderIds
import dev.daemonlogic.alphapulse.engine.LiveOrderCoordinator
import dev.daemonlogic.alphapulse.engine.SignedOrderPort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live-order view state the operator sees, specified as Given/When/Then.
 *
 * These scenarios pin the projection from coordinator results onto the campaign
 * card — entry and take-profit ids with their statuses, the rejection reason for a
 * refused order, and what a user-initiated cancel reports when the order filled
 * first.
 *
 * Spec Ref: §22 Order Staging, §27 Invalidation/Cancellation, §33 Guardrails
 */
class LiveOrderViewStateBddSpec {

    private val apiKey = "key".toCharArray()
    private val secret = "secret".toCharArray()

    /** Only cancel and open-order reads are exercised here. */
    private class FakePort(
        var cancelResult: BinanceSignedClient.OrderResult =
            BinanceSignedClient.OrderResult(true, 5L, null, "CANCELED", null),
        var openOrders: List<BinanceSignedClient.OpenOrder> = emptyList(),
        /** Ids the venue already executed: the cancel is refused and they are gone. */
        val filledIds: Set<String> = emptySet()
    ) : SignedOrderPort {
        val cancelled = mutableListOf<String>()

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
        ) = BinanceSignedClient.OrderResult(false, null, null, null, "not used")

        override suspend fun cancelOrder(
            symbol: String,
            clientOrderId: String,
            apiKey: CharArray,
            secret: CharArray
        ): BinanceSignedClient.OrderResult {
            cancelled += clientOrderId
            return if (clientOrderId in filledIds) {
                BinanceSignedClient.OrderResult(false, null, null, null, "Unknown order sent.")
            } else {
                cancelResult
            }
        }

        override suspend fun cancelAllOpenOrders(symbol: String, apiKey: CharArray, secret: CharArray) = true

        override suspend fun fetchOpenOrders(
            symbol: String,
            apiKey: CharArray,
            secret: CharArray
        ): List<BinanceSignedClient.OpenOrder> = openOrders

        override suspend fun createListenKey(apiKey: CharArray): String? = "listen-key"

        override suspend fun keepAliveListenKey(apiKey: CharArray): Boolean = true
    }

    @Test
    fun `given a campaign with staged entry and take-profit, when the live view is built, then both ids and statuses render`() {
        // Given: both legs were accepted by the venue and are resting.
        val campaign = campaign(slices = 1, status = CampaignState.STAGED)
        val entryId = ClientOrderIds.forSlice("BTCUSDT_LONG", 1)
        val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)
        val records = mapOf(
            entryId to LiveOrderRecord(entryId, LiveLeg.ENTRY, LiveOrderStatus.RESTING),
            tpId to LiveOrderRecord(tpId, LiveLeg.TAKE_PROFIT, LiveOrderStatus.RESTING)
        )

        // When:
        val view = LiveOrderViewState.project(listOf(campaign), records, setOf(entryId, tpId))
            .getValue("BTCUSDT_LONG")

        // Then: one row per slice, each leg carrying its own id, price and status, and
        // the campaign reports the state the operator needs to see.
        val slice = view.slices.single()
        assertEquals("BTCUSDT_LONG", view.campaignId)
        assertEquals(CampaignState.STAGED, view.status)
        assertEquals(entryId, slice.entry.clientOrderId)
        assertEquals(LiveLeg.ENTRY, slice.entry.leg)
        assertEquals(LiveOrderStatus.RESTING, slice.entry.status)
        assertEquals(150.0, slice.entry.price!!, 1e-9)
        assertEquals(tpId, slice.takeProfit.clientOrderId)
        assertEquals(LiveLeg.TAKE_PROFIT, slice.takeProfit.leg)
        assertEquals(LiveOrderStatus.RESTING, slice.takeProfit.status)
        assertEquals(154.5, slice.takeProfit.price!!, 1e-9)
        assertEquals(setOf(entryId, tpId), view.cancellable)
    }

    @Test
    fun `given a completed campaign, when the live view is built, then the closed exit reads as closed at target`() {
        // Given: the take-profit executed and reconcile marked the slice closed.
        val campaign = campaign(
            slices = 1,
            filledSlices = setOf(1),
            closedSlices = setOf(1),
            status = CampaignState.COMPLETED
        )
        val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)

        // When:
        val view = LiveOrderViewState.project(listOf(campaign), emptyMap(), emptySet()).getValue("BTCUSDT_LONG")

        // Then: the entry reads filled, the exit reads closed at target, the campaign is
        // completed, and nothing is offered for cancellation.
        assertEquals(LiveOrderStatus.FILLED, view.slices.single().entry.status)
        assertEquals(LiveOrderStatus.CLOSED_AT_TARGET, view.slices.single().takeProfit.status)
        assertEquals(CampaignState.COMPLETED, view.status)
        assertTrue(view.cancellable.isEmpty())
        assertEquals(tpId, view.slices.single().takeProfit.clientOrderId)
    }

    @Test
    fun `given the operator cancels a staged exit, when the cancel is routed, then it reaches the coordinator for that exact client id`() =
        runBlocking {
            // Given:
            val port = FakePort()
            val coordinator = LiveOrderCoordinator(port)
            val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 2)

            // When:
            val record = LiveOrderViewState.cancel(
                coordinator = coordinator,
                symbol = "BTCUSDT",
                clientOrderId = tpId,
                leg = LiveLeg.TAKE_PROFIT,
                apiKey = apiKey,
                secret = secret
            )

            // Then: the exact id was sent, and the UI records a cancellation.
            assertEquals(listOf(tpId), port.cancelled)
            assertEquals(tpId, record.clientOrderId)
            assertEquals(LiveLeg.TAKE_PROFIT, record.leg)
            assertEquals(LiveOrderStatus.CANCELLED, record.status)
        }

    @Test
    fun `given an exit that filled before the cancel, when the cancel is routed, then the UI reports a fill not a cancellation`() =
        runBlocking {
            // Given: the cancel is refused and the order is no longer on the book.
            val port = FakePort(
                cancelResult = BinanceSignedClient.OrderResult(
                    false, null, null, null, "Unknown order sent."
                ),
                openOrders = emptyList()
            )
            val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)

            // When:
            val record = LiveOrderViewState.cancel(
                coordinator = LiveOrderCoordinator(port),
                symbol = "BTCUSDT",
                clientOrderId = tpId,
                leg = LiveLeg.TAKE_PROFIT,
                apiKey = apiKey,
                secret = secret
            )

            // Then: a fill, stated as such — never a silent no-op or a cancel error.
            assertEquals(LiveOrderStatus.FILLED, record.status)
            assertEquals("Filled before cancellation", record.reason)
            assertEquals(tpId, record.clientOrderId)
        }

    @Test
    fun `given a rejected exit with a reason, when the live view is built, then the reason is shown against that id`() {
        // Given: the kill switch blocked staging, and the refusal was recorded by id.
        val campaign = campaign(slices = 1, status = CampaignState.PLANNED)
        val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)
        val entryId = ClientOrderIds.forSlice("BTCUSDT_LONG", 1)
        val records = mapOf(
            entryId to LiveOrderRecord(entryId, LiveLeg.ENTRY, LiveOrderStatus.REJECTED, "Kill-Switch engaged"),
            tpId to LiveOrderRecord(tpId, LiveLeg.TAKE_PROFIT, LiveOrderStatus.REJECTED, "Kill-Switch engaged")
        )

        // When:
        val view = LiveOrderViewState.project(listOf(campaign), records, emptySet()).getValue("BTCUSDT_LONG")

        // Then: each refused leg carries its reason, is not offered for cancellation and
        // does not read as resting.
        assertEquals(LiveOrderStatus.REJECTED, view.slices.single().takeProfit.status)
        assertEquals("Kill-Switch engaged", view.slices.single().takeProfit.reason)
        assertEquals("Kill-Switch engaged", view.slices.single().entry.reason)
        assertTrue(view.cancellable.isEmpty())
        assertNull(view.slices.single().entry.status.takeIf { it == LiveOrderStatus.RESTING })
    }

    /** A cancel that fails for a real reason leaves the order's status untouched. */
    @Test
    fun `given a cancel the venue refused, when the cancel is routed, then the reason is reported and no fill is claimed`() =
        runBlocking {
            // Given: the cancel fails while the order is still open.
            val port = FakePort(
                cancelResult = BinanceSignedClient.OrderResult(false, null, null, null, "Order would trigger immediately."),
                openOrders = listOf(
                    BinanceSignedClient.OpenOrder(
                        orderId = 3L,
                        symbol = "BTCUSDT",
                        clientOrderId = "BTCUSDT_LONG_1_tp",
                        price = 0.0,
                        origQty = 1.0,
                        executedQty = 0.0,
                        status = "NEW",
                        type = "TAKE_PROFIT_MARKET",
                        side = "SELL"
                    )
                )
            )

            // When:
            val record = LiveOrderViewState.cancel(
                coordinator = LiveOrderCoordinator(port),
                symbol = "BTCUSDT",
                clientOrderId = "BTCUSDT_LONG_1_tp",
                leg = LiveLeg.TAKE_PROFIT,
                apiKey = apiKey,
                secret = secret
            )

            // Then: not a fill, not a cancellation — the real reason.
            assertFalse(record.status == LiveOrderStatus.FILLED)
            assertFalse(record.status == LiveOrderStatus.CANCELLED)
            assertTrue(record.reason!!.contains("Order would trigger immediately."))
        }

    @Test
    fun `given routed orders, when the kill switch cancels them, then each id is recorded and none stays cancellable`() =
        runBlocking {
            // Given: a two-slice campaign whose entry, exit and a second exit are all
            // at the venue; the second exit already executed.
            val campaign = campaign(slices = 2, status = CampaignState.STAGED)
            val entryId = ClientOrderIds.forSlice("BTCUSDT_LONG", 1)
            val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)
            val filledTpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 2)
            val secondEntryId = ClientOrderIds.forSlice("BTCUSDT_LONG", 2)
            val port = FakePort(filledIds = setOf(filledTpId))
            val routed = listOf(entryId, tpId, secondEntryId, filledTpId)

            // When: the kill switch cancels everything this session routed.
            val records = LiveOrderViewState.cancelAll(
                coordinator = LiveOrderCoordinator(port),
                symbol = "BTCUSDT",
                clientOrderIds = routed,
                apiKey = apiKey,
                secret = secret
            )

            // Then: every id has a record — cancelled, or a fill when it beat the cancel.
            assertEquals(routed.toSet(), port.cancelled.toSet())
            assertEquals(LiveOrderStatus.CANCELLED, records.getValue(entryId).status)
            assertEquals(LiveOrderStatus.CANCELLED, records.getValue(tpId).status)
            assertEquals(LiveOrderStatus.CANCELLED, records.getValue(secondEntryId).status)
            assertEquals(LiveOrderStatus.FILLED, records.getValue(filledTpId).status)
            assertEquals(LiveOrderViewState.FILLED_BEFORE_CANCEL, records.getValue(filledTpId).reason)
            // And nothing is still offered for cancellation on the board.
            val view = LiveOrderViewState.project(listOf(campaign), records, emptySet())
                .getValue("BTCUSDT_LONG")
            assertTrue(view.cancellable.isEmpty())
        }

    @Test
    fun `given a reconcile result, when records are derived from it, then resting vanished and closed ids read correctly`() {
        // Given: one entry still resting, one entry gone from the book, and one exit
        // that reconcile resolved as a close at target.
        val campaign = campaign(slices = 2, status = CampaignState.PARTIALLY_FILLED)
        val entryId = ClientOrderIds.forSlice("BTCUSDT_LONG", 1)
        val tpId = ClientOrderIds.forTakeProfit("BTCUSDT_LONG", 1)
        val vanishedId = ClientOrderIds.forSlice("BTCUSDT_LONG", 2)
        val result = LiveOrderCoordinator.ReconcileResult(
            campaigns = emptyList(),
            openClientOrderIds = setOf(entryId),
            vanishedClientOrderIds = setOf(vanishedId),
            closedClientOrderIds = setOf(tpId)
        )

        // When:
        val records = LiveOrderViewState.reconcileRecords(result)

        // Then: each id carries what the venue actually said, and a vanished order is
        // not silently left looking cancellable.
        assertEquals(LiveOrderStatus.RESTING, records.getValue(entryId).status)
        assertEquals(LiveLeg.ENTRY, records.getValue(entryId).leg)
        assertEquals(LiveOrderStatus.CLOSED_AT_TARGET, records.getValue(tpId).status)
        assertEquals(LiveLeg.TAKE_PROFIT, records.getValue(tpId).leg)
        assertEquals(LiveOrderStatus.VANISHED, records.getValue(vanishedId).status)
        assertEquals("No longer resting at venue", records.getValue(vanishedId).reason)

        val view = LiveOrderViewState.project(listOf(campaign), records, result.openClientOrderIds)
            .getValue("BTCUSDT_LONG")
        assertEquals(setOf(entryId), view.cancellable)
        assertEquals(LiveOrderStatus.VANISHED, view.slices[1].entry.status)
        assertFalse(view.slices[1].entry.isCancellable)
    }

    private fun campaign(
        slices: Int,
        filledSlices: Set<Int> = emptySet(),
        closedSlices: Set<Int> = emptySet(),
        status: CampaignState = CampaignState.STAGED
    ): Campaign {
        val ladder = (1..slices).map { i ->
            val filled = i in filledSlices
            LadderSlice(
                sliceIndex = i,
                price = 151.0 - i,
                qty = 10.0,
                notionalUsd = 1000.0,
                orderType = OrderType.PASSIVE_LIMIT,
                isFilled = filled,
                isResting = !filled,
                isClosedAtTarget = i in closedSlices
            )
        }
        return Campaign(
            id = "BTCUSDT_LONG",
            asset = "BTCUSDT",
            family = CampaignFamily.SUPPORT_LONG,
            regime = MarketRegime.BULLISH_CONTINUATION,
            role = BoardRole.PRIMARY,
            priorityScore = 80.0,
            sizeBudgetUsd = 1000.0,
            sizeMultiplier = 1.0,
            entryLadder = ladder,
            stopLogic = StopLogic(45, 70, 145.0),
            targets = listOf(TakeProfitTarget("Forecast 1h", 154.5, 50)),
            invalidationScore = 10,
            topReasons = emptyList(),
            status = status
        )
    }
}
