package top.cxmeow.risingstones.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal val RisingStonesDefaultJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Detects authentication failures in Rising Stones API responses.
 *
 * Official `1xxxx` business codes (such as `10001`, `10003`, `10004`, `10005`, `10403`) must
 * never be classified numerically as authentication failures because they are shared with
 * non-authentication business responses (e.g. validation errors, missing content, rate limits).
 * Detection relies on HTTP `401`/`403` and the official authentication-failure keywords.
 */
object RisingStonesAuthFailureDetector {
    val AuthenticationFailureHttpCodes: Set<Int> = setOf(401, 403)

    val AuthenticationFailureKeywords: List<String> = listOf(
        "未登录",
        "请先登录",
        "登录失效",
        "登录过期",
        "授权失效",
        "凭据失效",
        "token失效",
        "token expired",
        "unauthorized",
        "not logged",
        "login expired",
        "session expired",
    )

    fun isAuthenticationFailure(code: Int?, message: String?): Boolean {
        if (RisingStonesResponsePolicy.accepts(code) ||
            RisingStonesResponsePolicy.isIdentityConflict(code)
        ) {
            return false
        }
        if (code != null && code in AuthenticationFailureHttpCodes) {
            return true
        }
        val normalized = message?.lowercase() ?: return false
        return AuthenticationFailureKeywords.any(normalized::contains)
    }

    fun isAuthenticationFailure(envelope: JsonObject): Boolean =
        isAuthenticationFailure(
            code = envelope.risingStonesCode(),
            message = envelope.risingStonesMessage(),
        )

    fun isAuthenticationFailureBody(
        body: ByteArray,
        json: Json = RisingStonesDefaultJson,
    ): Boolean {
        val obj = parseJsonObject(body, json) ?: return false
        return isAuthenticationFailure(obj)
    }

    fun isHttpAuthenticationFailure(statusCode: Int): Boolean =
        statusCode in AuthenticationFailureHttpCodes

    fun isAuthenticationFailure(
        error: Throwable,
        json: Json = RisingStonesDefaultJson,
    ): Boolean =
        error.causeChain().any { cause ->
            when (cause) {
                is RisingStonesHttpException.ServerResponse ->
                    isHttpAuthenticationFailure(cause.statusCode) ||
                        isAuthenticationFailureBody(cause.responseBody, json)
                is RisingStonesApiException ->
                    isAuthenticationFailure(cause.code, cause.message)
                else -> false
            }
        }
}

/**
 * Detects `10105` identity-conflict responses ("account logged in on another device").
 */
object RisingStonesIdentityConflictDetector {
    fun isIdentityConflict(code: Int?): Boolean =
        RisingStonesResponsePolicy.isIdentityConflict(code)

    fun isIdentityConflict(envelope: JsonObject): Boolean =
        isIdentityConflict(envelope.risingStonesCode())

    fun isIdentityConflictBody(
        body: ByteArray,
        json: Json = RisingStonesDefaultJson,
    ): Boolean {
        val obj = parseJsonObject(body, json) ?: return false
        return isIdentityConflict(obj)
    }

    fun isIdentityConflict(
        error: Throwable,
        json: Json = RisingStonesDefaultJson,
    ): Boolean =
        error.causeChain().any { cause ->
            when (cause) {
                is RisingStonesHttpException.ServerResponse ->
                    isIdentityConflictBody(cause.responseBody, json)
                is RisingStonesApiException ->
                    isIdentityConflict(cause.code)
                else -> false
            }
        }
}

internal fun JsonObject.risingStonesCode(): Int? {
    val primitive = (this["code"]?.takeUnless { it is JsonNull }) as? JsonPrimitive ?: return null
    return primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
}

internal fun JsonObject.risingStonesMessage(): String? {
    for (key in listOf("msg", "message")) {
        val primitive = (this[key]?.takeUnless { it is JsonNull }) as? JsonPrimitive ?: continue
        val text = primitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
        if (text != null) return text
    }
    return null
}

private fun parseJsonObject(body: ByteArray, json: Json): JsonObject? {
    if (body.isEmpty()) return null
    return runCatching {
        json.parseToJsonElement(body.decodeToString()) as? JsonObject
    }.getOrNull()
}

internal fun Throwable.causeChain(): Sequence<Throwable> =
    generateSequence(this) { it.cause }
