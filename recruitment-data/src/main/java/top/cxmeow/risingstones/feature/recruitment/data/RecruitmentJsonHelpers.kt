package top.cxmeow.risingstones.feature.recruitment.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentStyle
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentSummary
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentJob
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentLabel
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentRoleCounts
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentSummary
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.OtherRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentType
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem

internal object RecruitmentJsonHelpers {
    private val ShanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val DateTimeSecondsFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val DateTimeMinutesFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val HtmlImageRegex = Regex(
        """<img[^>]+src=[\"']([^\"']+)[\"']""",
        RegexOption.IGNORE_CASE,
    )
    const val DefaultOtherRecruitmentCover: String =
        "https://static.web.sdo.com/jijiamobile/pic/ff14/ffstones/default_recruit_cover.jpg"

    fun q(name: String, value: Any?): RisingStonesApiQueryItem =
        RisingStonesApiQueryItem(name, value?.toString().orEmpty())

    fun JsonObject.element(vararg names: String): JsonElement? =
        names.firstNotNullOfOrNull { this[it]?.takeUnless { value -> value is JsonNull } }

    fun JsonObject.text(vararg names: String): String? =
        (element(*names) as? JsonPrimitive)?.contentOrNull

    fun JsonObject.exactText(vararg names: String): String =
        (element(*names) as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun JsonObject.string(vararg names: String): String? =
        (element(*names) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    fun JsonObject.int(vararg names: String): Int? =
        (element(*names) as? JsonPrimitive)?.flexInt()

    fun JsonPrimitive.flexInt(): Int? =
        intOrNull ?: contentOrNull?.toIntOrNull() ?: doubleOrNull?.toInt()

    fun JsonObject.obj(vararg names: String): JsonObject? =
        element(*names) as? JsonObject

    fun JsonObject.array(vararg names: String): List<JsonElement> =
        (element(*names) as? JsonArray).orEmpty()

    fun JsonObject.requiredArray(vararg names: String): List<JsonElement> =
        element(*names) as? JsonArray ?: throw DutyRecruitmentException.MissingPayload

    fun JsonObject.stringArray(vararg names: String): List<String> = array(*names).mapNotNull {
        (it as? JsonPrimitive)?.contentOrNull
    }

    fun JsonObject.idList(vararg names: String): List<String> {
        val el = element(*names) ?: return emptyList()
        if (el is JsonArray) {
            return el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        }
        return (el as? JsonPrimitive)?.contentOrNull.orEmpty()
            .split(',')
            .map(String::trim)
            .filter(String::isNotEmpty)
    }

    fun JsonObject.instant(vararg names: String): Instant? = element(*names).toInstantOrNull()

    fun JsonElement?.toInstantOrNull(): Instant? {
        val primitive = this as? JsonPrimitive ?: return null
        val numeric = primitive.contentOrNull?.toLongOrNull()
        if (numeric != null) {
            return if (numeric > 10_000_000_000L) Instant.ofEpochMilli(numeric) else Instant.ofEpochSecond(numeric)
        }
        val text = primitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) ?: return null
        runCatching { return Instant.parse(text) }
        runCatching { return OffsetDateTime.parse(text).toInstant() }
        runCatching {
            return LocalDateTime.parse(text, DateTimeSecondsFormatter).atZone(ShanghaiZone).toInstant()
        }
        runCatching {
            return LocalDateTime.parse(text, DateTimeMinutesFormatter).atZone(ShanghaiZone).toInstant()
        }
        return null
    }

    fun String?.imageUrls(): List<String> = this.orEmpty().split(',').map(String::trim)
        .filter { it.startsWith("http://") || it.startsWith("https://") }.distinct()

    fun String.htmlImageUrls(): List<String> = HtmlImageRegex.findAll(this)
        .map { it.groupValues[1].trim() }
        .filter { it.startsWith("http://") || it.startsWith("https://") }
        .distinct()
        .toList()

    fun String.plainText(): String = replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("\\s+"), " ").trim()

    fun location(area: String?, group: String?): String? =
        listOfNotNull(area, group).filter(String::isNotBlank).joinToString(" · ").takeIf(String::isNotBlank)

    fun JsonObject.dutySummary(): DutyRecruitmentSummary? {
        val id = int("id") ?: return null
        val user = obj("user_info", "userInfo")
        return DutyRecruitmentSummary(
            id = id,
            uuid = text("uuid"),
            avatarUrl = text("avatar") ?: user?.text("avatar"),
            characterName = text("character_name", "characterName") ?: "—",
            areaName = text("area_name", "areaName") ?: "—",
            groupName = text("group_name", "groupName") ?: "—",
            targetAreaName = text("target_area_name", "targetAreaName")
                ?: text("area_name", "areaName") ?: "—",
            dutyType = text("fb_type", "fbType").orEmpty(),
            dutyName = text("fb_name", "fbName").orEmpty(),
            teamComposition = text("team_composition", "teamComposition").orEmpty(),
            progress = text("progress").orEmpty(),
            schedule = text("fb_time", "fbTime").orEmpty(),
            strategy = text("strategy").orEmpty(),
            beginTime = instant("begin_time", "beginTime"),
            endTime = instant("end_time", "endTime"),
            responseCount = int("response_num", "responseNum") ?: 0,
            status = int("status") ?: 0,
            labels = labels(),
            jobs = array("job_info", "jobInfo").mapNotNull { (it as? JsonObject)?.job() },
            requiredJobCodes = stringArray("need_job", "needJob"),
            roleCounts = roleCounts(),
            updatedAt = instant("sort_updated_time", "sortUpdatedTime", "updated_at", "updatedAt", "created_at", "createdAt"),
            polishTime = instant("polish_time", "polishTime"),
        )
    }

    fun JsonObject.labels(): List<DutyRecruitmentLabel> {
        val fallback = stringArray("label")
        val mapped = array("label_info", "labelInfo").mapIndexedNotNull { index, value ->
            val item = value as? JsonObject ?: return@mapIndexedNotNull null
            val name = item.text("name") ?: return@mapIndexedNotNull null
            DutyRecruitmentLabel(item.text("id") ?: fallback.getOrNull(index) ?: name, name, item.int("weight") ?: 0)
        }
        return (mapped.ifEmpty { fallback.map { DutyRecruitmentLabel(it, it, 0) } })
            .distinctBy { "${it.id}|${it.name}" }
    }

    fun JsonObject.job(): DutyRecruitmentJob? {
        val name = text("value") ?: return null
        return DutyRecruitmentJob(
            id = text("id") ?: listOfNotNull(name, text("job_pic_url", "jobPicUrl"), text("job_type", "jobType")).joinToString("|"),
            name = name,
            iconUrl = text("job_pic_url", "jobPicUrl"),
            roleType = text("job_type", "jobType"),
        )
    }

    fun JsonObject.roleCounts() = DutyRecruitmentRoleCounts(
        int("MT") ?: 0, int("ST") ?: 0, int("H1") ?: 0, int("H2") ?: 0,
        int("H") ?: 0, int("T") ?: 0, int("D1") ?: 0, int("D2") ?: 0,
        int("D3") ?: 0, int("D4") ?: 0,
    )

    fun JsonObject.communitySummary(kind: CommunityRecruitmentKind): CommunityRecruitmentSummary? {
        val id = int("id") ?: return null
        return when (kind) {
            CommunityRecruitmentKind.Beginner -> {
                val author = text("character_name") ?: return null
                val card = BeginnerRecruitmentCard(
                    publisherName = author,
                    publisherServer = location(text("area_name"), text("group_name")),
                    identity = when (int("identity")) { 1 -> BeginnerRecruitmentIdentity.Mentor; 2 -> BeginnerRecruitmentIdentity.Newcomer; else -> null },
                    title = text("title") ?: "—",
                    description = text("detail_mask")?.plainText(),
                    styles = beginnerStyles(),
                    targetServer = targetLocation(),
                    weekdayTime = text("weekday_time"),
                    weekendTime = text("weekend_time"),
                    isResponded = (int("is_response") ?: 0) != 0,
                    recruiterContactInfo = null,
                )
                CommunityRecruitmentSummary(
                    id, kind, card.title, author, text("avatar"), card.publisherServer, card.targetServer,
                    card.description, null, activityCount = int("response_num"),
                    updatedAt = instant("updated_at", "sort_updated_time", "created_at"),
                    beginner = card,
                )
            }
            CommunityRecruitmentKind.Guild -> {
                val name = text("guild_name") ?: return null
                val baseLabels = array("labelInfo").mapNotNull { (it as? JsonObject)?.text("name") }
                val customLabel = text("custom_label")?.trim()?.takeIf(String::isNotEmpty)
                val labels = if (customLabel != null) baseLabels + customLabel else baseLabels
                val card = GuildRecruitmentCard(
                    guildName = name,
                    guildTag = text("guild_tag"),
                    server = location(text("area_name"), text("group_name")),
                    weekdayTime = text("weekday_time"),
                    weekendTime = text("weekend_time"),
                    activeMembers = text("active_member_num"),
                    recruitmentTarget = text("target_recruit_num"),
                    labels = labels.distinct(),
                    coverUrl = text("cover_pic"),
                    guildId = text("guild_id"),
                    isResponded = (int("is_response") ?: 0) != 0,
                    recruiterContactInfo = null,
                )
                CommunityRecruitmentSummary(id, kind, name, text("character_name"), null, card.server, targetLocation(), null, card.coverUrl, guild = card)
            }
            CommunityRecruitmentKind.Other -> {
                val category = text("category_name") ?: return null
                val title = text("title") ?: return null
                val author = text("character_name") ?: return null
                val cover = text("cover_pic")?.trim()?.takeIf(String::isNotEmpty) ?: DefaultOtherRecruitmentCover
                val card = OtherRecruitmentCard(
                    categoryName = category,
                    title = title,
                    description = text("detail_mask")?.plainText(),
                    publisherName = author,
                    publisherServer = location(text("area_name"), text("group_name")),
                    publisherAvatarUrl = text("avatar"),
                    coverUrl = cover,
                    targetServer = targetLocation(),
                    responseCount = int("response_num"),
                    isResponded = (int("is_response") ?: 0) != 0,
                    recruiterContactInfo = null,
                )
                CommunityRecruitmentSummary(
                    id, kind, title, author, card.publisherAvatarUrl, card.publisherServer, card.targetServer,
                    card.description, cover, activityCount = card.responseCount,
                    updatedAt = instant("updated_at", "sort_updated_time"), other = card,
                )
            }
            CommunityRecruitmentKind.RolePlay -> {
                val name = text("rp_name") ?: return null
                val card = RolePlayRecruitmentCard(
                    name = name,
                    types = rolePlayTypes(),
                    profile = text("profile"),
                    openTime = text("open_time"),
                    labels = text("custom_label").orEmpty().split(',').map(String::trim).filter(String::isNotEmpty),
                    coverUrl = text("cover_pic"),
                    isStarred = int("is_star")?.let { it == 1 },
                )
                CommunityRecruitmentSummary(
                    id, kind, name, text("character_name"), null,
                    location(text("area_name"), text("group_name")),
                    location(text("rp_area_name"), text("rp_group_name")), text("profile"), card.coverUrl,
                    rolePlay = card,
                )
            }
        }
    }

    fun JsonObject.communityDetailSummary(kind: CommunityRecruitmentKind): CommunityRecruitmentSummary? {
        val base = communitySummary(kind) ?: return null
        val user = obj("userInfo", "user_info")
        val contact = text("contact_info_mask")
        return base.copy(
            avatarUrl = base.avatarUrl ?: user?.text("avatar"),
            footerImageUrls = text("foot_pic").imageUrls(),
            activityCount = int("response_num") ?: base.activityCount,
            updatedAt = instant("updated_at") ?: base.updatedAt,
            beginner = base.beginner?.copy(recruiterContactInfo = contact),
            guild = base.guild?.copy(recruiterContactInfo = contact),
            other = base.other?.copy(responseCount = int("response_num"), recruiterContactInfo = contact),
        )
    }

    fun JsonObject.beginnerStyles(): List<BeginnerRecruitmentStyle> = array("styleInfo").mapNotNull {
        val item = it as? JsonObject ?: return@mapNotNull null
        BeginnerRecruitmentStyle(item.text("style") ?: return@mapNotNull null, item.text("pic_url"))
    }

    fun JsonObject.rolePlayTypes(): List<RolePlayRecruitmentType> = array("rp_type").mapNotNull {
        when ((it as? JsonPrimitive)?.contentOrNull) {
            "0" -> RolePlayRecruitmentType.None
            "1" -> RolePlayRecruitmentType.Light
            "2" -> RolePlayRecruitmentType.Medium
            "3" -> RolePlayRecruitmentType.Heavy
            else -> null
        }
    }

    fun JsonObject.targetLocation(): String? {
        val area = text("target_area_name")?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val group = text("target_group_name")?.trim()?.takeIf(String::isNotEmpty)
        return if (group != null) "$area · $group" else "$area 全部服务器"
    }

    fun JsonObject.communityAuthorUuid(): String? {
        val direct = (this["uuid"] as? JsonPrimitive)?.takeIf { it.isString }
            ?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
        if (direct != null) return direct
        val userInfo = obj("userInfo", "user_info") ?: return null
        return (userInfo["uuid"] as? JsonPrimitive)?.takeIf { it.isString }
            ?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
    }
}
