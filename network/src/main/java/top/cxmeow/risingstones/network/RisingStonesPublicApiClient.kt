package top.cxmeow.risingstones.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl

data class RisingStonesApiQueryItem(
    val name: String,
    val value: String?,
)

data class RisingStonesApiRequest(
    val path: String,
    val method: RisingStonesHttpMethod = RisingStonesHttpMethod.Get,
    val query: List<RisingStonesApiQueryItem> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String = "application/json; charset=utf-8",
) {
    override fun toString(): String =
        "RisingStonesApiRequest(" +
            "path=$path, method=$method, queryNames=${query.map(RisingStonesApiQueryItem::name)}, " +
            "headerNames=${headers.keys}, bodySize=${body?.size ?: 0}, contentType=$contentType)"

    companion object {
        fun formPost(
            path: String,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            fields: List<Pair<String, String?>> = emptyList(),
            headers: Map<String, String> = emptyMap(),
        ): RisingStonesApiRequest = RisingStonesApiRequest(
            path = path,
            method = RisingStonesHttpMethod.Post,
            query = query,
            headers = headers,
            body = RisingStonesFormEncoding.encodeBody(fields),
            contentType = RisingStonesFormEncoding.FormUrlEncodedContentType,
        )

        fun jsonDelete(
            path: String,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            body: ByteArray? = null,
            headers: Map<String, String> = emptyMap(),
        ): RisingStonesApiRequest = RisingStonesApiRequest(
            path = path,
            method = RisingStonesHttpMethod.Delete,
            query = query,
            headers = headers,
            body = body,
            contentType = RisingStonesFormEncoding.JsonContentType,
        )

        fun jsonDelete(
            path: String,
            body: JsonElement,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            headers: Map<String, String> = emptyMap(),
            json: Json = RisingStonesDefaultJson,
        ): RisingStonesApiRequest = jsonDelete(
            path = path,
            query = query,
            body = json.encodeToString(JsonElement.serializer(), body).encodeToByteArray(),
            headers = headers,
        )

        fun jsonDelete(
            path: String,
            jsonBody: String,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            headers: Map<String, String> = emptyMap(),
        ): RisingStonesApiRequest = jsonDelete(
            path = path,
            query = query,
            body = jsonBody.encodeToByteArray(),
            headers = headers,
        )

        fun jsonPost(
            path: String,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            body: ByteArray? = null,
            headers: Map<String, String> = emptyMap(),
        ): RisingStonesApiRequest = RisingStonesApiRequest(
            path = path,
            method = RisingStonesHttpMethod.Post,
            query = query,
            headers = headers,
            body = body,
            contentType = RisingStonesFormEncoding.JsonContentType,
        )

        fun jsonPost(
            path: String,
            body: JsonElement,
            query: List<RisingStonesApiQueryItem> = emptyList(),
            headers: Map<String, String> = emptyMap(),
            json: Json = RisingStonesDefaultJson,
        ): RisingStonesApiRequest = jsonPost(
            path = path,
            query = query,
            body = json.encodeToString(JsonElement.serializer(), body).encodeToByteArray(),
            headers = headers,
        )
    }
}

class RisingStonesEndpointException(cause: Throwable?) :
    Exception("No configured Rising Stones endpoint is available", cause)

class RisingStonesPublicApiClient(
    private val transport: RisingStonesHttpClient,
    baseUrls: List<String> = listOf(OfficialRisingStonesEndpoints.ApiBaseUrl),
) {
    private val baseUrls = baseUrls.map(String::trim).filter(String::isNotEmpty)

    init {
        require(this.baseUrls.isNotEmpty()) { "At least one Rising Stones base URL is required" }
    }

    suspend fun execute(request: RisingStonesApiRequest): RisingStonesHttpResponse {
        var lastError: Throwable? = null
        for (baseUrl in baseUrls) {
            try {
                return transport.execute(
                    RisingStonesHttpRequest(
                        url = buildUrl(baseUrl, request),
                        method = request.method,
                        headers = request.headers,
                        body = request.body,
                        contentType = request.contentType,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // A failed write may already have reached the server. Never replay on another host.
                if (request.method != RisingStonesHttpMethod.Get && request.method != RisingStonesHttpMethod.Head) {
                    throw RisingStonesEndpointException(error)
                }
                lastError = error
            }
        }
        throw RisingStonesEndpointException(lastError)
    }

    suspend fun executeAbsolute(request: RisingStonesHttpRequest): RisingStonesHttpResponse =
        transport.execute(request)
}

private fun buildUrl(baseUrl: String, request: RisingStonesApiRequest): String {
    val builder = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
    request.path.trimStart('/').takeIf(String::isNotEmpty)?.let(builder::addPathSegments)
    request.query.forEach { builder.addQueryParameter(it.name, it.value) }
    return builder.build().toString()
}
