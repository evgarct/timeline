package com.evgarct.form.data.hermes

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class HermesRunJobTest {

    /** Answers one request with [status] and returns the request line and headers it received. */
    private fun exchange(status: String): Pair<HermesClient.JobRun, List<String>> {
        val received = mutableListOf<String>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val worker = thread {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                        received += line
                    }
                    socket.getOutputStream().write(
                        "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()
                    )
                }
            }
            val client = HermesClient("http://127.0.0.1:${server.localPort}/agent/", "test-key")
            val result = runBlocking { client.runJob("job1") }
            worker.join(5_000)
            return result to received
        }
    }

    @Test
    fun startsTheJobWithTheChatKey() {
        val (result, request) = exchange("200 OK")
        assertEquals(HermesClient.JobRun.STARTED, result)
        assertEquals("POST /agent/api/jobs/job1/run HTTP/1.1", request.first())
        assertEquals(true, "Authorization: Bearer test-key" in request)
    }

    @Test
    fun aWrongKeyOrJobIsNotRetried() {
        assertEquals(HermesClient.JobRun.REJECTED, exchange("401 Unauthorized").first)
        assertEquals(HermesClient.JobRun.REJECTED, exchange("404 Not Found").first)
    }

    @Test
    fun aRestartingGatewayIsRetried() {
        assertEquals(HermesClient.JobRun.UNREACHABLE, exchange("503 Service Unavailable").first)
    }

    @Test
    fun noConnectionIsRetried() {
        val closedPort = ServerSocket(0).use { it.localPort }
        val client = HermesClient("http://127.0.0.1:$closedPort", "test-key")
        assertEquals(HermesClient.JobRun.UNREACHABLE, runBlocking { client.runJob("job1") })
    }
}
