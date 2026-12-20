package dev.chungjungsoo.gptmobile.util

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder

internal fun platformTimeoutSecondsToSocketTimeoutMillis(timeoutSeconds: Int): Long? = when {
    timeoutSeconds <= 0 -> null
    else -> timeoutSeconds * 1_000L
}

internal fun HttpRequestBuilder.applyPlatformStreamingTimeout(timeoutSeconds: Int) {
    val socketTimeout = platformTimeoutSecondsToSocketTimeoutMillis(timeoutSeconds)
    timeout {
        this.requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        this.socketTimeoutMillis = socketTimeout ?: HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }
}

internal fun formatPlatformTimeout(timeoutSeconds: Int, offLabel: String): String = when {
    timeoutSeconds <= 0 -> offLabel
    else -> "$timeoutSeconds sec"
}
