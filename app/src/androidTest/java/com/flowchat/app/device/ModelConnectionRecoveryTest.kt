package com.flowchat.app.device

import com.flowchat.app.data.network.KtorOpenAiCompatibleClient
import com.flowchat.app.data.network.TaskModelRequestBudget
import com.flowchat.app.data.network.budgetedStreamChat
import com.flowchat.app.di.AppModule
import com.flowchat.app.domain.model.ChatDelta
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ChatRequestMessage
import com.flowchat.app.domain.model.ProviderConfig
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

/** An Android TCP reset against a loopback provider with zero external requests. */
class ModelConnectionRecoveryTest {
    @Test fun modelContinuesOnAFreshConnectionAfterAnEarlyReset() = runBlocking {
        val host = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 2, host).use { server ->
            server.soTimeout = 8_000
            val peer = async(Dispatchers.IO) {
                server.accept().use { it.setSoLinger(true, 0) }
                server.accept().use { socket ->
                    socket.soTimeout = 3_000
                    val input = socket.getInputStream().bufferedReader()
                    check(input.readLine().startsWith("POST /v1/chat/completions "))
                    val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val contentLength = headers.first { it.startsWith("Content-Length:", ignoreCase = true) }
                        .substringAfter(':').trim().toInt()
                    repeat(contentLength) { check(input.read() != -1) }

                    val body = "data: {\"choices\":[{\"delta\":{\"content\":\"recovered\"},\"finish_reason\":\"stop\"}]}\n\n"
                    val reply = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
                        "Content-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                    socket.getOutputStream().apply { write(reply.toByteArray()); flush() }
                }
            }
            val provider = ProviderConfig(displayName = "Loopback", baseUrl = "http://127.0.0.1:${server.localPort}/v1", defaultModel = "fixture")
            val request = ChatRequest(provider.defaultModel, listOf(ChatRequestMessage("user", "fixture")), 0.0, 1.0, 80)
            val json = AppModule.provideJson()
            var reservations = 0
            val budget = TaskModelRequestBudget { attempt, _ ->
                reservations++
                attempt
            }
            AppModule.provideHttpClient(json).use { http ->
                withTimeout(12_000) {
                    val stream = KtorOpenAiCompatibleClient(http, json).budgetedStreamChat(request, provider, null)
                    assertEquals(listOf(ChatDelta.Content("recovered"), ChatDelta.Done), withContext(budget) { stream.toList() })
                }
            }
            peer.await()
            assertEquals(2, reservations)
        }
    }
}
