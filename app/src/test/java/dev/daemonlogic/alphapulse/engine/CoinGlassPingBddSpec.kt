package dev.daemonlogic.alphapulse.engine

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class CoinGlassPingBddSpec {

    private val server = MockWebServer()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun `given a 200 with code 0 when probed then latency is measured`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"0","msg":"success","data":[]}"""))
        val ms = kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.defaultLatencyProbe(server.url("/").toString(), "secret-key")
        }
        assertTrue("measured latency must be < sentinel", ms < HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS)
        val request = server.takeRequest()
        assertEquals("secret-key", request.getHeader("CG-API-KEY"))
    }

    @Test
    fun `given a 200 with non-zero code 401 when probed then AUTH_ERROR sentinel is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"401","msg":"API key missing."}"""))
        val ms = runBlockingProbe(server.url("/").toString())
        assertEquals(HardwareDiagnosticsProvider.AUTH_ERROR_LATENCY_MS, ms)
    }

    @Test
    fun `given a 200 with code 429 when probed then RATE_LIMITED sentinel is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"429","msg":"rate limited"}"""))
        val ms = runBlockingProbe(server.url("/").toString())
        assertEquals(HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS, ms)
    }

    @Test
    fun `given an HTTP 429 when probed then RATE_LIMITED sentinel is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(429))
        val ms = runBlockingProbe(server.url("/").toString())
        assertEquals(HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS, ms)
    }

    @Test
    fun `given an HTTP 401 when probed then AUTH_ERROR sentinel is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(401))
        val ms = runBlockingProbe(server.url("/").toString())
        assertEquals(HardwareDiagnosticsProvider.AUTH_ERROR_LATENCY_MS, ms)
    }

    @Test
    fun `given a connection failure when probed then UNREACHABLE sentinel is returned`() {
        // port with no server
        val ms = kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.defaultLatencyProbe("http://127.0.0.1:1/", "")
        }
        assertEquals(HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS, ms)
    }

    @Test
    fun `given primary ping url when read then it points at coinglass v4 supported coins`() {
        assertEquals(
            "https://open-api-v4.coinglass.com/api/futures/supported-coins",
            HardwareDiagnosticsProvider.COINGLASS_PING_URL
        )
    }

    private fun runBlockingProbe(url: String): Long {
        return kotlinx.coroutines.runBlocking {
            HardwareDiagnosticsProvider.defaultLatencyProbe(url, "")
        }
    }
}
