package ru.musixai.app.core.data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealtimeTest {
    private val sockets = AtomicInteger()

    /** `says` is what a connection does once it has been greeted; the turn's id comes with the answer to POST. */
    private fun server(says: (Int, WebSocket) -> Unit) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/api/v2/ws" -> MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    val n = sockets.incrementAndGet()
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if ("auth" !in text) return
                        webSocket.send("""{"type":"ready","seq":1}""")
                        says(n, webSocket)
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
                }).build()
                "/api/v2/assistant/turns/t1" -> MockResponse(200, body = """{"status":"done"}""")
                else -> MockResponse(200, body = "{}")
            }
        }
        start()
    }

    @Test
    fun `closed by the server for an expired token the live channel comes back by itself`() = runBlocking {
        val h = Harness(server { n, ws -> if (n == 1) ws.close(4401, null) })
        val live = Realtime(h.api, h.sessions, SyncEngine(h.api, h.db), h.scope)
        live.start()
        withTimeout(10_000) { while (sockets.get() < 2) kotlinx.coroutines.delay(50) }
        live.stop()
        h.close()
    }

    @Test
    fun `what a quick turn says before its id is known is not lost`() = runBlocking {
        lateinit var socket: WebSocket
        val h = Harness(server { _, ws -> socket = ws })
        val live = Realtime(h.api, h.sessions, SyncEngine(h.api, h.db), h.scope)
        val said = mutableListOf<String>()
        live.start()
        withTimeout(10_000) { while (sockets.get() < 1) kotlinx.coroutines.delay(50) }
        kotlinx.coroutines.delay(300)
        withTimeout(10_000) {
            AssistantRepository(h.api, live).awaitTurn({
                for (t in listOf("t0", "t1")) socket.send("""{"type":"assistant.stage","turnId":"$t","frame":{"stage":"plan","human":"line of $t"}}""")
                socket.send("""{"type":"assistant.done","turnId":"t1","status":"done"}""")
                kotlinx.coroutines.delay(400)
                "t1"
            }) { f: JsonObject -> said += f["human"]!!.jsonPrimitive.content }
        }
        assertEquals(listOf("line of t1"), said)
        live.stop()
        h.close()
    }
}
