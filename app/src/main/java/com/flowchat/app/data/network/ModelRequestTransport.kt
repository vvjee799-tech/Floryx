package com.flowchat.app.data.network

import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ProviderConfig
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.HttpStatement
import java.io.EOFException
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

private val ConnectionRetryDelaysMillis = longArrayOf(500, 1_500)

internal fun Throwable.isModelConnectionFailure(): Boolean {
    val causes = generateSequence(this) { it.cause }.take(12).toList()
    return causes.none { it is CancellationException || it is SSLException } &&
        causes.any { it is SocketException || it is UnknownHostException || it is EOFException || it is UnresolvedAddressException }
}

/** Retry a fresh dispatch only when transport fails before the provider sends HTTP headers. */
internal suspend fun <T> executeModelRequest(
    request: ChatRequest,
    provider: ProviderConfig,
    prepare: suspend (ChatRequest) -> HttpStatement,
    handleResponse: suspend (HttpResponse) -> T
): T {
    var prepared = request
    var retries = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        val statement = prepare(prepared)
        var receivedResponse = false
        try {
            return statement.execute { response ->
                receivedResponse = true
                handleResponse(response)
            }
        } catch (failure: Exception) {
            val backoff = ConnectionRetryDelaysMillis.getOrNull(retries) ?: throw failure
            // Even a response with no tokens can have been billed. Never replay it here.
            if (receivedResponse || !failure.isModelConnectionFailure()) throw failure
            delay(backoff)
        }
        // A lost response is ambiguous on the server. Budget every additional dispatch.
        prepared = prepareTaskModelRequest(request, provider)
        retries++
    }
}
