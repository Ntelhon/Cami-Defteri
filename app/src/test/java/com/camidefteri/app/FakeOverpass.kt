package com.camidefteri.app

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.URLDecoder
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * A fake Overpass server. /api/status answers [status]; /api/interpreter answers with
 * [route] (by decoded query text) or, failing that, the next queued response.
 */
class FakeOverpass {
    val server = MockWebServer()
    var status = "Rate limit: 2\n2 slots available now.\n"
    val queue = ConcurrentLinkedQueue<MockResponse>()
    var route: (String) -> MockResponse? = { null }
    val queries = ConcurrentLinkedQueue<String>()
    var statusRequests = 0

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> { statusRequests++; MockResponse().setBody(status) }
                else -> {
                    val q = URLDecoder.decode(request.body.readUtf8().removePrefix("data="), "UTF-8")
                    queries += q
                    route(q) ?: queue.poll() ?: MockResponse().setResponseCode(500).setBody("no response queued")
                }
            }
        }
        server.start()
    }

    val url: String get() = server.url("/api/interpreter").toString()

    fun enqueue(r: MockResponse) { queue += r }

    fun shutdown() = server.shutdown()
}
