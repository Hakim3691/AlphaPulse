package dev.daemonlogic.alphapulse.data.remote

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BinanceFuturesClientBddSpec {

    private val server = MockWebServer()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
        BinanceFuturesClient.resetCooldown()
    }

    @Test
    fun `given a 200 response when getJson called then body is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        val body = BinanceFuturesClient.getJson(server.url("/").toString())
        assertTrue(body != null && body.contains("\"ok\":true"))
    }

    @Test
    fun `given a 429 response when getJson called then null and cooldown is set`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "2"))
        BinanceFuturesClient.resetCooldown()
        val body = BinanceFuturesClient.getJson(server.url("/").toString())
        assertNull(body)
        assertTrue(BinanceFuturesClient.isInCooldown())
    }

    @Test
    fun `given a 418 response when getJson called then null and long cooldown is set`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(418))
        BinanceFuturesClient.resetCooldown()
        val before = System.currentTimeMillis()
        val body = BinanceFuturesClient.getJson(server.url("/").toString())
        assertNull(body)
        assertTrue(BinanceFuturesClient.cooldownUntilMs - before >= 30_000L)
    }

    @Test
    fun `given cooldown active when getJson called then null without network`() {
        BinanceFuturesClient.resetCooldown()
        BinanceFuturesClient.cooldownUntilMs = System.currentTimeMillis() + 60_000L
        // no server started
        val body = BinanceFuturesClient.getJson("http://127.0.0.1:1/")
        assertNull(body)
    }

    @Test
    fun `given a 500 then 200 when getJson called then retry succeeds`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        BinanceFuturesClient.resetCooldown()
        val body = BinanceFuturesClient.getJson(server.url("/").toString())
        assertTrue(body != null && body.contains("\"ok\":true"))
    }
}