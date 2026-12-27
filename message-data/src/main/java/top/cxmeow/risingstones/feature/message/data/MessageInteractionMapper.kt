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

internal fun enrichInteractionMessage(message: CommunityMessage, row: JsonObject, query: MessageQuery): CommunityMessage {
    val date = interactionDate(row.text("created_at"))
    return when(query.category) {
        MessageCategory.Mentions -> {
            val source = row.number("from")
            val postType = row.number("posts_type")
            val postId = row.id("from_root_id") ?: row.id("from_id")
            val target = when(source) {
                1 -> row.id("from_id")?.let { MessageTarget(MessageTargetKind.Dynamic,it) }
                2 -> row.id("from_root_id")?.let { MessageTarget(MessageTargetKind.Dynamic,it) }
                3,4 -> postId?.let { id -> when(postType) { 1 -> MessageTarget(MessageTargetKind.Post,id); 2 -> MessageTarget(MessageTargetKind.Guide,id); else -> null } }
                6 -> row.id("rp_id")?.let { MessageTarget(MessageTargetKind.RolePlayRecruitment,it) }
                else -> null
            }
            val subject = when(source) {
                1,2 -> MessageInteractionSubject(MessageInteractionSubjectKind.Dynamic,row.text("dynamic_content"),row.text("dynamic_author_name"),row.image("dynamic_pic_url","dynamic_avator"))
                3,4 -> if(postType !in listOf(1,2)) MessageInteractionSubject(MessageInteractionSubjectKind.Other,null,null,null,deleted=true)
                    else MessageInteractionSubject(if(postType==2) MessageInteractionSubjectKind.Guide else MessageInteractionSubjectKind.Post,row.text("posts_title"),join(row.text("part_name"),row.text("posts_author_name")),row.image("posts_cover_pic"))
                6 -> MessageInteractionSubject(MessageInteractionSubjectKind.RolePlayRecruitment,row.text("rp_name"),null,null)
                else -> MessageInteractionSubject(MessageInteractionSubjectKind.Other,null,null,null)
            }
            val content = row.text("content").orEmpty()
            message.copy(createdAt=date,target=target,contentHtml=content,imageUrls=emptyList(),contextHtml="",mention=MessageMentionMetadata(source,row.author("uuid","avatar"),if(source in listOf(2,4)) MessageMentionPlace.Comment else MessageMentionPlace.Content,if(content.contains("at-text")) null else row.text("at_character_name"),subject))
        }
        MessageCategory.Likes -> {
            val source = requireNotNull(row.number("like_from"))
            val comment = source in listOf(4,5,7)
            val subject = when(source) {
                1 -> MessageInteractionSubject(MessageInteractionSubjectKind.Dynamic,row.text("dynamic_content"),row.text("dynamic_character_name"),row.image("pic_url","dynamic_avatar"))
                2,4 -> MessageInteractionSubject(MessageInteractionSubjectKind.Post,row.text("title"),join(row.text("part_name"),row.text("posts_character_name")),null)
                3,5 -> MessageInteractionSubject(MessageInteractionSubjectKind.Guide,row.text("title"),row.text("part_name"),row.image("cover_pic"))
                7 -> MessageInteractionSubject(MessageInteractionSubjectKind.RolePlayRecruitment,row.text("rp_name"),null,null)
                8,9 -> MessageInteractionSubject(MessageInteractionSubjectKind.Glamour,row.text("title"),row.text("desc"),row.image("main_image"))
                else -> null
            }
            val kind = when(source) { 1 -> MessageLikeTargetKind.Dynamic; 2 -> MessageLikeTargetKind.Post; 3 -> MessageLikeTargetKind.Guide; 4,5,7 -> MessageLikeTargetKind.Comment; 6 -> MessageLikeTargetKind.Photo; 8,9 -> MessageLikeTargetKind.Glamour; else -> MessageLikeTargetKind.Other }
            val metadata = MessageLikeMetadata(source,row.author(if(source==9) "favorite_uuid" else "like_uuid","from_avatar"),if(source==9) MessageLikeAction.Favorite else MessageLikeAction.Like,kind,if(comment) row.text("mask_content") else null,if(comment) row.image("comment_pic") else null,subject)
            message.copy(createdAt=date,target=message.target.takeIf { subject != null },contentHtml="",contextHtml="",imageUrls=emptyList(),like=metadata)
        }
        MessageCategory.Recruitment -> {
            val channel=query.recruitmentChannel
            val id=row.recruitmentId(channel)
            val active=row.text("recruit_status")=="1" || row.text("status")=="1"
            val title=when(channel) { MessageRecruitmentChannel.Duty -> row.text("fb_name") ?: row.text("title"); MessageRecruitmentChannel.Guild -> row.text("guild_name") ?: row.text("title"); else -> row.text("title") }.orEmpty()
            val identity=if(channel==MessageRecruitmentChannel.Beginner) when(row.text("identity")) { "1" -> MessageResponseIdentity.LookingForNewcomer; "2" -> MessageResponseIdentity.LookingForMentor; else -> null } else null
            val badge=when(channel) { MessageRecruitmentChannel.Beginner -> null; MessageRecruitmentChannel.Duty -> row.text("fb_type"); MessageRecruitmentChannel.Guild -> row.text("guild_tag"); MessageRecruitmentChannel.Other -> row.text("category_name") }
            message.copy(createdAt=date,title=title,contactInformation=row.text("contact_info_mask"),contentHtml="",contextHtml="",imageUrls=emptyList(),target=if(active && id!=null) MessageTarget(MessageTargetKind.Recruitment,id,channel) else null,recruitment=MessageRecruitmentMetadata(row.author("uuid","response_avatar","avatar"),id,title,identity,badge,active))
        }
        else -> message
    }
}
private fun join(vararg values:String?):String? = values.filterNotNull().joinToString(" · ").takeIf(String::isNotEmpty)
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
