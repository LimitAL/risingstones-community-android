package top.cxmeow.risingstones.feature.glamour.data

import java.net.URI
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem

internal object GlamourJsonHelpers {
    private val ShanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val DateFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
    )

    fun q(name: String, value: Any?) =
        RisingStonesApiQueryItem(name, value?.toString().orEmpty())

    fun JsonObject.element(vararg names: String): JsonElement? =
        names.firstNotNullOfOrNull { this[it]?.takeUnless { value -> value is JsonNull } }

    fun JsonObject.stringValue(vararg names: String): String? =
        (element(*names) as? JsonPrimitive)?.let { primitive ->
            if (primitive.isString) {
                primitive.contentOrNull
            } else if (primitive.booleanOrNull == null) {
                primitive.contentOrNull
            } else {
                null
            }
        }

    fun JsonObject.flexibleText(vararg names: String): String? =
        (element(*names) as? JsonPrimitive)?.takeIf { it.booleanOrNull == null }?.contentOrNull

    fun JsonObject.intValue(vararg names: String): Int? =
        element(*names).asFlexibleInt()

    fun JsonObject.longValue(vararg names: String): Long? {
        val primitive = element(*names) as? JsonPrimitive ?: return null
        if (primitive.booleanOrNull != null) return null
        return primitive.longOrNull ?: primitive.contentOrNull?.trim()?.toLongOrNull()
            ?: primitive.doubleOrNull?.toLong()
    }

    fun JsonObject.objectValue(vararg names: String): JsonObject? =
        element(*names) as? JsonObject

    fun JsonObject.arrayValue(vararg names: String): List<JsonElement> =
        (element(*names) as? JsonArray).orEmpty()

    fun JsonObject.intArray(vararg names: String): List<Int> =
        arrayValue(*names).mapNotNull { it.asFlexibleInt() }

    /**
     * Decodes `job_ids`, `race_ids`, and `gender_ids` across arrays of numbers/strings/`{id}` objects,
     * JSON-stringified arrays like `"[2]"`, CSV strings, or single numbers.
     */
    fun JsonObject.flexibleIntList(json: Json, vararg names: String): List<Int> =
        element(*names).asFlexibleIntList(json)

    fun JsonElement?.asFlexibleInt(): Int? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive.booleanOrNull != null) return null
        return primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
            ?: primitive.doubleOrNull?.toInt()
    }

    fun JsonElement?.asFlexibleIntList(json: Json): List<Int> = when (this) {
        null, JsonNull -> emptyList()
        is JsonArray -> decodeIntListArray(this)
        is JsonPrimitive -> {
            if (isString) {
                parseIntListString(content, json)
            } else {
                listOfNotNull(asFlexibleInt())
            }
        }
        else -> emptyList()
    }

    private fun decodeIntListArray(array: JsonArray): List<Int> =
        array.mapNotNull { item ->
            when (item) {
                is JsonObject -> item.intValue("id")
                else -> item.asFlexibleInt()
            }
        }

    private fun parseIntListString(raw: String, json: Json): List<Int> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val parsedArray = runCatching { json.parseToJsonElement(trimmed) as? JsonArray }.getOrNull()
        if (parsedArray != null) {
            return decodeIntListArray(parsedArray)
        }
        return trimmed.split(',', '，').mapNotNull { token ->
            token.trim { it == '[' || it == ']' || it == '"' || it.isWhitespace() }
                .toIntOrNull()
        }
    }

    fun httpsOnlyUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        return trimmed
    }

    fun parseDate(value: String?): Instant? {
        val text = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        runCatching { return Instant.parse(text) }
        runCatching { return OffsetDateTime.parse(text).toInstant() }
        for (formatter in DateFormatters) {
            runCatching {
                return LocalDateTime.parse(text, formatter).atZone(ShanghaiZone).toInstant()
            }
        }
        return null
    }

    fun parseFashionDate(value: String?): Instant? {
        val text = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        text.toDoubleOrNull()?.let { number ->
            if (!number.isFinite() || number <= 0.0) return null
            val millis = if (number > 1e12) number.toLong() else (number * 1000.0).toLong()
            return Instant.ofEpochMilli(millis)
        }
        return parseDate(text)
    }
}
