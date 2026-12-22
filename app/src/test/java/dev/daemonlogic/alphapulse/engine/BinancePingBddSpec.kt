package dev.daemonlogic.alphapulse.engine

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class BinancePingBddSpec {

    private val server = MockWebServer()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun `given primary ping url when read then it points at binance futures ping`() {
        assertEquals(
            "https://fapi.binance.com/fapi/v1/ping",
            HardwareDiagnosticsProvider.BINANCE_FAPI_PING_URL
        )
    }

    @Test
    fun `given backup ping url when read then it is a reachable binance ping endpoint`() {
        assertEquals(
            "https://api.binance.com/api/v3/ping",
            HardwareDiagnosticsProvider.BINANCE_FAPI_PING_URL_BACKUP
        )
    }

    @Test
    fun `given a 200 when probed then latency is measured`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val ms = kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.defaultLatencyProbe(server.url("/").toString())
        }
        assertTrue("measured latency must be < sentinel", ms < HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS)
    }

    @Test
    fun `given a connection failure when probed then UNREACHABLE sentinel is returned`() {
        val ms = kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.defaultLatencyProbe("http://127.0.0.1:1/")
        }
        assertEquals(HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS, ms)
    }

    @Test
    fun `given primary fails and backup succeeds when probed then backup latency is used`() {
        val primaryServer = MockWebServer()
        val backupServer = MockWebServer()
        try {
            primaryServer.start()
            backupServer.start()
            primaryServer.enqueue(MockResponse().setResponseCode(500))
            backupServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            val (ms, host) = kotlinx.coroutines.runBlocking {
                HardwareDiagnosticsProvider.probeBinancePing(
                    probe = { url -> HardwareDiagnosticsProvider.defaultLatencyProbe(url) },
                    urls = listOf(primaryServer.url("/").toString(), backupServer.url("/").toString())
                )
            }
            assertTrue("measured latency must be < sentinel", ms < HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS)
            assertEquals(backupServer.url("/").toString(), host)
        } finally {
            runCatching { primaryServer.shutdown() }
            runCatching { backupServer.shutdown() }
        }
    }

    @Test
    fun `given both endpoints fail when probed then UNREACHABLE sentinel is returned`() {
        val (ms, _) = kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.probeBinancePing(
                probe = { _ -> HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS },
                urls = listOf("http://127.0.0.1:1/", "http://127.0.0.1:2/")
            )
        }
        assertEquals(HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS, ms)
    }
}