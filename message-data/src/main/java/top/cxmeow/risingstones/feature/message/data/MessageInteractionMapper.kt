package top.cxmeow.risingstones.feature.message.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.*
import top.cxmeow.risingstones.feature.message.domain.*

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" && it != "-" && !it.all { c -> c == '*' } }
private fun JsonObject.number(key: String): Int? = text(key)?.toIntOrNull()
private fun JsonObject.id(key: String): Int? = number(key)?.takeIf { it > 0 }
private fun JsonObject.image(vararg keys: String): String? = keys.firstNotNullOfOrNull { key -> text(key)?.split(',')?.map(String::trim)?.firstOrNull(::reviewedUrl) }
/** Numeric UUIDs remain decimal text, never converted through floating point or Long. */
private fun JsonObject.authorUuid(key: String): String? {
    val primitive = get(key) as? JsonPrimitive ?: return null
    val value = primitive.contentOrNull?.trim() ?: return null
    if (!primitive.isString) return value.takeIf { it.matches(Regex("[1-9][0-9]*")) }
    return value.takeIf { it.isNotEmpty() && it != "-" && !it.all { c -> c == '*' } }
}
private fun JsonObject.author(uuidKey: String, vararg avatarKeys: String): MessageInteractionAuthor? {
    val uuid = authorUuid(uuidKey) ?: return null
    val name = text("character_name") ?: return null
    return MessageInteractionAuthor(uuid, name, listOfNotNull(text("area_name"), text("group_name")).joinToString(" · ").takeIf(String::isNotEmpty), image(*avatarKeys))
}
private fun JsonObject.recruitmentId(channel: MessageRecruitmentChannel): Int? = id(when(channel) {
    MessageRecruitmentChannel.Beginner -> "recruit_ne_id"
    MessageRecruitmentChannel.Duty -> "recruit_fb_id"
    MessageRecruitmentChannel.Guild -> "recruit_guild_id"
    MessageRecruitmentChannel.Other -> "recruit_other_id"
}) ?: id("id")

/** Identity deliberately excludes mutable titles and read timestamps. */
internal fun interactionKey(row: JsonObject, query: MessageQuery): String? = when(query.category) {
    MessageCategory.Mentions -> (row.text("id")?.takeUnless { it == "0" } ?: (row.id("from_id") ?: row.id("from_root_id"))?.let { "$it-${row.text("uuid").orEmpty()}" })?.let { "${row.number("from") ?: 0}-$it" }
    MessageCategory.Likes -> row.number("like_from")?.let { source ->
        val target = listOf("dynamic_id", "posts_comment_id", "posts_id", "rp_comment_id", "rp_id", "glamour_id", "guild_photo_id").firstNotNullOfOrNull { row.text(it) }
        val parts = listOfNotNull(row.text("id") ?: target, row.text(if(source == 9) "favorite_uuid" else "like_uuid"), row.text("created_at"))
        parts.takeIf { it.isNotEmpty() }?.joinToString("-")?.let { "$source-$it" }
    }
    MessageCategory.Recruitment -> (row.text("recruit_response_id") ?: row.recruitmentId(query.recruitmentChannel)?.let { id -> row.text("uuid")?.let { "$id-$it" } })?.let { "${query.recruitmentChannel.name}-$it" }
    else -> null
}

// Preserve the wire model, pagination, report and navigation targets. This optional
// projection only adds the richer actor, subject and channel information used by cards.
internal fun enrichInteractionMessage(message: CommunityMessage, row: JsonObject, query: MessageQuery): CommunityMessage {
    if (interactionKey(row, query) == null) return message
    return when (query.category) {
        MessageCategory.Mentions -> {
            val source = row.number("from")
            val metadata = message.mention ?: return message
            val kind = when (source) {
                1, 2 -> MessageInteractionSubjectKind.Dynamic
                3, 4 -> when (row.number("posts_type")) {
                    1 -> MessageInteractionSubjectKind.Post
                    2 -> MessageInteractionSubjectKind.Guide
                    else -> MessageInteractionSubjectKind.Other
                }
                6 -> MessageInteractionSubjectKind.RolePlayRecruitment
                else -> MessageInteractionSubjectKind.Other
            }
            val subject = MessageInteractionSubject(
                kind, metadata.subjectTitle, metadata.subjectDetail, metadata.subjectCoverUrl,
                deleted = source in listOf(3, 4) && kind == MessageInteractionSubjectKind.Other,
            )
            message.withInteractions(interactionMention = MessageInteractionMention(
                source, row.author("uuid", "avatar"), metadata.place, metadata.mentionedName, subject,
            ))
        }
        MessageCategory.Likes -> {
            val source = row.number("like_from") ?: return message
            val metadata = message.like ?: return message
            val kind = when (source) {
                1 -> MessageInteractionSubjectKind.Dynamic
                2, 4 -> MessageInteractionSubjectKind.Post
                3, 5 -> MessageInteractionSubjectKind.Guide
                7 -> MessageInteractionSubjectKind.RolePlayRecruitment
                8, 9 -> MessageInteractionSubjectKind.Glamour
                else -> null
            }
            val target = MessageLikeTargetKind.entries.firstOrNull { it.name == metadata.target.name }
                ?: MessageLikeTargetKind.Other
            val actorKey = if (metadata.action == MessageLikeAction.Favorite) "favorite_uuid" else "like_uuid"
            message.withInteractions(interactionLike = MessageInteractionLike(
                source, row.author(actorKey, "from_avatar"), metadata.action, target,
                metadata.commentHtml, metadata.commentImageUrl, kind?.let {
                    MessageInteractionSubject(it, metadata.subjectTitle, metadata.subjectDetail, metadata.subjectCoverUrl)
                },
            ))
        }
        MessageCategory.Recruitment -> {
            val channel = query.recruitmentChannel
            val active = row.text("recruit_status") == "1" || row.text("status") == "1"
            val title = when (channel) {
                MessageRecruitmentChannel.Duty -> row.text("fb_name")
                MessageRecruitmentChannel.Guild -> row.text("guild_name")
                else -> null
            } ?: row.text("title").orEmpty()
            val identity = if (channel == MessageRecruitmentChannel.Beginner) when (row.text("identity")) {
                "1" -> MessageResponseIdentity.LookingForNewcomer
                "2" -> MessageResponseIdentity.LookingForMentor
                else -> null
            } else null
            val badge = when (channel) {
                MessageRecruitmentChannel.Beginner -> null
                MessageRecruitmentChannel.Duty -> row.text("fb_type")
                MessageRecruitmentChannel.Guild -> row.text("guild_tag")
                MessageRecruitmentChannel.Other -> row.text("category_name")
            }
            message.withInteractions(recruitment = MessageRecruitmentMetadata(
                row.author("uuid", "response_avatar", "avatar"), row.recruitmentId(channel), title, identity, badge, active,
            ))
        }
        else -> message
    }
}
internal fun interactionDate(value:String?):Instant? {
    if(value==null) return null
    value.toDoubleOrNull()?.let { seconds ->
        if(!seconds.isFinite() || seconds<=0 || seconds*1000>=Long.MAX_VALUE.toDouble()) return null
        return runCatching { Instant.ofEpochMilli((seconds*1000).toLong()) }.getOrNull()
    }
    return runCatching { Instant.parse(value) }.getOrNull() ?: runCatching {
        LocalDateTime.parse(value,DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).atZone(ZoneId.of("Asia/Shanghai")).toInstant()
    }.getOrNull()
}
