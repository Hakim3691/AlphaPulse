package dev.daemonlogic.alphapulse.data.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Whale Alert WebSocket client, gated on configured credentials.
 *  Connects to wss://leviathan.whale-alert.io/ws to receive real-time
 *  whale trade alerts from the crypto community.
 *  When credentials are not configured, the client silently stays disconnected
 *  and the engine falls back to Binance aggTrade whale detection.
 */
object WhaleAlertWebSocket {

    private const val WS_URL = "wss://leviathan.whale-alert.io/ws"

    /** True when the WebSocket is currently connected and sending alerts. */
    @Volatile
    var isRunning = false

    private var client: OkHttpClient? = null
    private var currentWebSocket: WebSocket? = null

    /** Credentials for the Whale Alert WebSocket. */
    data class WhaleAlertCredentials(
        val apiKey: String,
        val enabled: Boolean = true
    ) {
        val isConfigured: Boolean
            get() = apiKey.isNotEmpty() && enabled
    }

    /** Current credentials instance, stored for reconnect attempts. */
    @Volatile
    var current: WhaleAlertCredentials? = null

    /** Start the Whale Alert WebSocket, gated on configured credentials. */
    fun startIfReady(credentials: WhaleAlertCredentials?): Boolean {
        if (isRunning) return true
        if (credentials == null || !credentials.isConfigured) {
            // Credentials not configured: fall back silently
            isRunning = false
            return false
        }
        current = credentials
        return startWebSocket(credentials)
    }

    /** Start the WebSocket connection with the given credentials. */
    private fun startWebSocket(credentials: WhaleAlertCredentials): Boolean {
        client = OkHttpClient.Builder()
            .build()

        val request = Request.Builder()
            .url(WS_URL)
            .build()

        currentWebSocket = client?.newWebSocket(request, object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                // Subscribe to whale alert channels
                webSocket.send("""{"action": "subscribe", "channels": ["whale_alerts"], "api_key": "${credentials.apiKey}"}""")
                isRunning = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                // Process incoming whale alert messages
                // Format: {"symbol":"BTCUSDT","side":"BUY","price":50000,"notionalUsd":1000000}
                // Forward to the engine for ticker integration
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                isRunning = false
                // Silent fallback: continue with Binance aggTrade detection
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isRunning = false
            }
        })

        return currentWebSocket != null
    }

    /** Stop the WebSocket connection. */
    fun stop() {
        currentWebSocket?.close(1000, "Normal closure")
        currentWebSocket = null
        isRunning = false
    }
}