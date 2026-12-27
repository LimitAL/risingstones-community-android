package top.cxmeow.risingstones.network

import java.util.Locale
import java.util.UUID

/**
 * RFC 3986 form encoding matching Rising Stones web client (`qs`):
 * only unreserved characters `A-Z a-z 0-9 - . _ ~` stay unescaped (`space -> %20`, `+ -> %2B`).
 */
object RisingStonesFormEncoding {
    const val FormUrlEncodedContentType: String = "application/x-www-form-urlencoded; charset=UTF-8"
    const val JsonContentType: String = "application/json; charset=UTF-8"

    private val HexDigits = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F',
    )

    fun encodeComponent(value: String): String {
        if (value.isEmpty()) return value
        val bytes = value.encodeToByteArray()
        val builder = StringBuilder(bytes.size)
        for (rawByte in bytes) {
            val code = rawByte.toInt() and 0xFF
            if (isUnreserved(code)) {
                builder.append(code.toChar())
            } else {
                builder.append('%')
                builder.append(HexDigits[code ushr 4])
                builder.append(HexDigits[code and 0x0F])
            }
        }
        return builder.toString()
    }

    fun encodeBody(fields: List<Pair<String, String?>>): ByteArray =
        fields.joinToString("&") { (name, value) ->
            val encodedName = encodeComponent(name)
            if (value == null) encodedName else "$encodedName=${encodeComponent(value)}"
        }.encodeToByteArray()

    fun encodeBody(vararg fields: Pair<String, String?>): ByteArray =
        encodeBody(fields.asList())

    fun encodeQueryItems(fields: List<RisingStonesApiQueryItem>): ByteArray =
        encodeBody(fields.map { it.name to it.value })

    private fun isUnreserved(byteCode: Int): Boolean =
        (byteCode in 'A'.code..'Z'.code) ||
            (byteCode in 'a'.code..'z'.code) ||
            (byteCode in '0'.code..'9'.code) ||
            byteCode == '-'.code ||
            byteCode == '.'.code ||
            byteCode == '_'.code ||
            byteCode == '~'.code
}

/**
 * Generates and attaches `tempsuid` identifiers expected by Rising Stones endpoints.
 */
object RisingStonesTempSuid {
    const val ParameterName: String = "tempsuid"

    fun newTempSuid(): String = UUID.randomUUID().toString().lowercase(Locale.ROOT)
}

fun List<RisingStonesApiQueryItem>.withTempSuid(
    tempSuid: String = RisingStonesTempSuid.newTempSuid(),
): List<RisingStonesApiQueryItem> =
    if (any { it.name == RisingStonesTempSuid.ParameterName }) {
        this
    } else {
        this + RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)
    }

fun List<Pair<String, String?>>.withTempSuidField(
    tempSuid: String = RisingStonesTempSuid.newTempSuid(),
): List<Pair<String, String?>> =
    if (any { it.first == RisingStonesTempSuid.ParameterName }) {
        this
    } else {
        this + (RisingStonesTempSuid.ParameterName to tempSuid)
    }

fun RisingStonesApiRequest.withTempSuidQuery(
    tempSuid: String = RisingStonesTempSuid.newTempSuid(),
): RisingStonesApiRequest = copy(query = query.withTempSuid(tempSuid))
