package dev.daemonlogic.alphapulse.data.remote

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class CoinGlassClientBddSpec {

    private val server = MockWebServer()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun `given CoinGlassClient when read then BASE points at v4`() {
        assertEquals("https://open-api-v4.coinglass.com", CoinGlassClient.BASE)
    }

    @Test
    fun `given a 200 with code 0 when getJson called then body is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"0","msg":"success","data":[]}"""))
        val body = CoinGlassClient.getJson(server.url("/").toString())
        assertTrue(body != null && body.contains("\"code\":\"0\""))
    }

    @Test
    fun `given a 200 with non-zero business code when getJson called then null is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"401","msg":"API key missing."}"""))
        val body = CoinGlassClient.getJson(server.url("/").toString())
        assertNull(body)
    }

    @Test
    fun `given an HTTP 401 when getJson called then null is returned`() {
        server.start()
        server.enqueue(MockResponse().setResponseCode(401))
        val body = CoinGlassClient.getJson(server.url("/").toString())
        assertNull(body)
    }
}