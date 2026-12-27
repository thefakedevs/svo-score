package ru.lavafrai.svogame.score.shop

import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object NetworkHttpClient {
    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .executor(NetworkDispatchers.executor)
        .build()

    data class Response(
        val statusCode: Int,
        val body: String,
    ) {
        fun isSuccess(): Boolean = statusCode in 200..299
    }

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String = "",
        contentType: String? = null,
    ): Response {
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(30))
            .method(
                method,
                if (body.isEmpty()) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body),
            )

        headers.forEach { (name, value) -> builder.header(name, value) }
        if (contentType != null && body.isNotEmpty() && headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
            builder.header("Content-Type", contentType)
        }

        val future = client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                future.cancel(true)
            }
            future.whenComplete { response, error ->
                if (error != null) {
                    continuation.resumeWithException(error)
                } else {
                    continuation.resume(Response(response.statusCode(), response.body()))
                }
            }
        }
    }
}
