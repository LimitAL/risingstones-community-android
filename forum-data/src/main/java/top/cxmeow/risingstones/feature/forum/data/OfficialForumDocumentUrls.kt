package top.cxmeow.risingstones.feature.forum.data

import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumBilibiliVideo

fun officialForumHttpUrl(raw: String?): URI? {
    val input = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 4096 } ?: return null
    val url = runCatching { URI(if (input.startsWith("//")) "https:$input" else input) }.getOrNull() ?: return null
    if (!url.scheme.equals("https", true) && !url.scheme.equals("http", true)) return null
    return url.takeIf { it.host != null && it.rawUserInfo == null }
}

/** Builds a request to the official player from known identifiers and playback options. */
object OfficialForumBilibiliUrls {
    private const val PLAYER = "player.bilibili.com"
    private const val SITE = "www.bilibili.com"
    private val bv = Regex("BV[0-9A-Za-z]{10}")
    private val positiveInt = Regex("[0-9]+")
    private val time = Regex("[0-9]+(?:\\.[0-9]+)?")

    fun video(url: URI): OfficialForumBilibiliVideo? {
        if (!isPlayer(url) || !url.host.equals(PLAYER, true)) return null
        val params = linkedMapOf<String, String>()
        url.rawQuery.orEmpty().split('&').forEach { parameter ->
            if ('=' in parameter) {
                val pair = runCatching {
                    URLDecoder.decode(parameter.substringBefore('='), "UTF-8").lowercase(Locale.ROOT) to
                        URLDecoder.decode(parameter.substringAfter('='), "UTF-8")
                }.getOrNull() ?: return@forEach
                params.putIfAbsent(pair.first, pair.second)
            }
        }
        val bvid = params["bvid"]?.takeIf(bv::matches)
        val aid = positive(params["aid"])
        val videoId = bvid ?: aid ?: return null
        val idParam = if (bvid != null) "bvid" else "aid"
        val options = buildList {
            positive(params["cid"])?.let { add("cid=$it") }
            (positive(params["p"]) ?: positive(params["page"]))?.let { add("p=$it") }
            params["t"]?.takeIf(time::matches)?.takeIf { it.toDoubleOrNull()?.isFinite() == true }?.let { add("t=$it") }
        }
        val playerQuery = (listOf("$idParam=$videoId", "autoplay=false", "poster=true") + options).joinToString("&")
        val externalQuery = options.filterNot { it.startsWith("cid=") }.joinToString("&")
        val externalId = if (bvid != null) videoId else "av$videoId"
        return OfficialForumBilibiliVideo(
            playerUrl = "https://player.bilibili.com/player.html?$playerQuery",
            externalUrl = "https://www.bilibili.com/video/$externalId" + if (externalQuery.isEmpty()) "" else "?$externalQuery",
        )
    }

    fun permitsNavigation(raw: String): Boolean =
        officialForumHttpUrl(raw)?.let { it.scheme.equals("https", true) && isPlayer(it) } == true

    private fun isPlayer(url: URI): Boolean {
        if (url.port != -1 && url.port != 443) return false
        return when (url.host.lowercase(Locale.ROOT)) {
            PLAYER -> url.rawPath == "/player.html"
            SITE -> url.rawPath == "/blackboard/webplayer/mbplayer.html" || url.rawPath == "/blackboard/html5mobileplayer.html"
            else -> false
        }
    }

    private fun positive(value: String?): String? =
        value?.takeIf(positiveInt::matches)?.toLongOrNull()?.takeIf { it > 0 }?.toString()
}
