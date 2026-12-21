package com.example.offbyone.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import retrofit2.HttpException
import retrofit2.Response

@Serializable
data class ApiEnvelopeDto<T>(
    val ok: Boolean = false,
    val meta: ApiMetaDto? = null,
    val data: T? = null,
    val error: ApiErrorDto? = null
)

@Serializable
data class ApiMetaDto(
    val version: String = "",
    val count: Int = 0,
    @SerialName("generated_ms") val generatedMs: Double? = null
)

@Serializable
data class ApiErrorDto(
    val code: String = "",
    val message: String = ""
)

class ApiException(
    val code: String,
    override val message: String,
    val httpStatus: Int? = null
) : RuntimeException(message)

fun <T> Response<ApiEnvelopeDto<T>>.unwrapOrThrow(json: Json): T {
    if (isSuccessful) {
        val envelope = body()
            ?: throw ApiException(
                code = "EMPTY_RESPONSE",
                message = "Server returned an empty response (HTTP ${code()})",
                httpStatus = code()
            )
        if (!envelope.ok) {
            val code = envelope.error?.code?.takeIf { it.isNotBlank() } ?: "API_ERROR"
            val msg = envelope.error?.message?.takeIf { it.isNotBlank() }
                ?: "API request failed (HTTP ${code()})"
            throw ApiException(code = code, message = msg, httpStatus = code())
        }
        return envelope.data ?: throw ApiException(
            code = "NULL_DATA",
            message = "Server returned ok=true with missing data",
            httpStatus = code()
        )
    }

    val rawError = runCatching { errorBody()?.string() }.getOrNull()
    if (!rawError.isNullOrBlank()) {
        val parsed = runCatching {
            json.decodeFromString<ApiEnvelopeDto<JsonElement>>(rawError)
        }.getOrNull()
        val errCode = parsed?.error?.code?.takeIf { it.isNotBlank() }
        val errMsg = parsed?.error?.message?.takeIf { it.isNotBlank() }
        if (errCode != null || errMsg != null) {
            throw ApiException(
                code = errCode ?: "HTTP_${code()}",
                message = errMsg ?: "HTTP ${code()} ${message()}".trim(),
                httpStatus = code()
            )
        }
    }

    throw ApiException(
        code = "HTTP_${code()}",
        message = "HTTP ${code()} ${message()}".trim(),
        httpStatus = code()
    )
}

private val URL_OR_HOST_REGEX = Regex("""https?://\S+|[\w.-]+\.vercel\.app\S*|dsa-api\S*""", RegexOption.IGNORE_CASE)

/**
 * Formats any network, HTTP, or backend error into a clean user-facing message without exposing
 * hostnames, provider names (such as Vercel), raw URLs, or internal stack details.
 */
fun Throwable?.toUserFriendlyMessage(
    fallback: String = "Couldn't refresh right now. Please try again."
): String {
    if (this == null) return fallback

    return when (this) {
        is UnknownHostException,
        is ConnectException,
        is NoRouteToHostException -> "You appear to be offline. Check your internet connection and try again."

        is SocketTimeoutException,
        is TimeoutCancellationException -> "Connection timed out. Please try again in a moment."

        is SSLException -> "Couldn't establish a secure connection. Check your network and try again."

        is SocketException -> "Network connection was interrupted. Please try again."

        is HttpException -> when (code()) {
            429 -> "Too many requests right now. Please wait a moment and try again."
            in 500..599 -> "Service is temporarily unavailable. Please try again shortly."
            else -> fallback
        }

        is SerializationException -> "Received an unexpected response format. Please try again."

        is ApiException -> {
            val status = httpStatus
            when {
                code == "EMPTY_RESPONSE" || code == "NULL_DATA" || (status != null && status >= 500) ->
                    "Service is temporarily unavailable. Please try again shortly."
                status == 429 ->
                    "Too many requests right now. Please wait a moment and try again."
                else -> sanitizeUserMessage(message, fallback)
            }
        }

        is IOException -> {
            val lower = message.orEmpty().lowercase()
            when {
                lower.contains("unable to resolve host") ||
                    lower.contains("no address associated") ||
                    lower.contains("failed to connect") ||
                    lower.contains("network is unreachable") ||
                    lower.contains("econnrefused") ||
                    lower.contains("enetunreach") ->
                    "You appear to be offline. Check your internet connection and try again."
                lower.contains("timeout") || lower.contains("timed out") ->
                    "Connection timed out. Please try again in a moment."
                else -> sanitizeUserMessage(message, fallback)
            }
        }

        else -> sanitizeUserMessage(message, fallback)
    }
}

private fun sanitizeUserMessage(raw: String?, fallback: String): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return fallback
    val lower = trimmed.lowercase()

    if (lower.contains("unable to resolve host") ||
        lower.contains("no address associated") ||
        lower.contains("failed to connect") ||
        lower.contains("network is unreachable")
    ) {
        return "You appear to be offline. Check your internet connection and try again."
    }
    if (lower.contains("timeout") || lower.contains("timed out")) {
        return "Connection timed out. Please try again in a moment."
    }
    if (lower.contains("vercel") ||
        URL_OR_HOST_REGEX.containsMatchIn(trimmed) ||
        lower.contains("okhttp") ||
        lower.contains("retrofit") ||
        lower.startsWith("http ") ||
        lower.contains("java.") ||
        lower.contains("javax.") ||
        lower.contains("kotlinx.")
    ) {
        return fallback
    }
    return trimmed
        .replace(Regex("""\bAPI\b""", RegexOption.IGNORE_CASE), "service")
        .trim()
        .ifEmpty { fallback }
}
