package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant
import java.time.ZoneId

enum class DutyRecruitmentPosition(val wireValue: String) {
    Tank("T"), MainTank("MT"), SubTank("ST"), Healer("H"), Healer1("H1"), Healer2("H2"),
    Damage1("D1"), Damage2("D2"), Damage3("D3"), Damage4("D4");

    companion object {
        fun optionsForTeamComposition(teamComposition: String): List<DutyRecruitmentPosition> =
            when (teamComposition.trim()) {
                "满编小队", "团队" -> listOf(MainTank, SubTank, Healer1, Healer2, Damage1, Damage2, Damage3, Damage4)
                "轻锐小队" -> listOf(Tank, Healer, Damage1, Damage2)
                else -> emptyList()
            }

        fun options(dutyType: String) = if (dutyType.trim() == "多变迷宫") {
            listOf(Tank, Healer, Damage1, Damage2)
        } else {
            listOf(MainTank, SubTank, Healer1, Healer2, Damage1, Damage2, Damage3, Damage4)
        }
    }
}

fun dutyRecruitmentTeamCompositionForType(type: String): String = when (type.trim()) {
    "绝境战", "零式" -> "满编小队"
    "多变迷宫" -> "轻锐小队"
    "诛灭战" -> "团队"
    else -> ""
}

data class DutyRecruitmentListQuery(
    val page: Int = 1,
    val limit: Int = 20,
    val dutyName: String = "",
    val dutyType: String = "",
    val position: DutyRecruitmentPosition? = null,
)

data class DutyRecruitmentListPage(
    val items: List<DutyRecruitmentSummary>,
    val totalCount: Int,
    val currentPage: Int,
)

data class DutyRecruitmentLabel(val id: String, val name: String, val weight: Int)
data class DutyRecruitmentJob(val id: String, val name: String, val iconUrl: String?, val roleType: String?)

data class DutyRecruitmentRoleCounts(
    val mt: Int = 0,
    val st: Int = 0,
    val h1: Int = 0,
    val h2: Int = 0,
    val h: Int = 0,
    val t: Int = 0,
    val d1: Int = 0,
    val d2: Int = 0,
    val d3: Int = 0,
    val d4: Int = 0,
) {
    fun nonEmptyEntries(): List<Pair<String, Int>> = listOf(
        "MT" to mt, "ST" to st, "H1" to h1, "H2" to h2, "H" to h, "T" to t,
        "D1" to d1, "D2" to d2, "D3" to d3, "D4" to d4,
    ).filter { it.second > 0 }
}

data class DutyRecruitmentSummary @JvmOverloads constructor(
    val id: Int,
    val uuid: String?,
    val avatarUrl: String?,
    val characterName: String,
    val areaName: String,
    val groupName: String,
    val targetAreaName: String,
    val dutyType: String,
    val dutyName: String,
    val teamComposition: String,
    val progress: String,
    val schedule: String,
    val strategy: String,
    val beginTime: Instant?,
    val endTime: Instant?,
    val responseCount: Int,
    val status: Int,
    val labels: List<DutyRecruitmentLabel>,
    val jobs: List<DutyRecruitmentJob>,
    val requiredJobCodes: List<String>,
    val roleCounts: DutyRecruitmentRoleCounts,
    val updatedAt: Instant?,
    val polishTime: Instant? = null,
) {
    /** Official web displays status 1 as listed and 0/-1/-2 as unlisted. */
    val isListed: Boolean get() = status == 1

    fun isPolishedToday(
        zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
        now: Instant = Instant.now(),
    ): Boolean = polishTime?.let {
        it.atZone(zoneId).toLocalDate() == now.atZone(zoneId).toLocalDate()
    } ?: false

    fun copy(
        id: Int,
        uuid: String?,
        avatarUrl: String?,
        characterName: String,
        areaName: String,
        groupName: String,
        targetAreaName: String,
        dutyType: String,
        dutyName: String,
        teamComposition: String,
        progress: String,
        schedule: String,
        strategy: String,
        beginTime: Instant?,
        endTime: Instant?,
        responseCount: Int,
        status: Int,
        labels: List<DutyRecruitmentLabel>,
        jobs: List<DutyRecruitmentJob>,
        requiredJobCodes: List<String>,
        roleCounts: DutyRecruitmentRoleCounts,
        updatedAt: Instant?,
    ): DutyRecruitmentSummary = DutyRecruitmentSummary(
        id, uuid, avatarUrl, characterName, areaName, groupName, targetAreaName,
        dutyType, dutyName, teamComposition, progress, schedule, strategy,
        beginTime, endTime, responseCount, status, labels, jobs, requiredJobCodes,
        roleCounts, updatedAt, polishTime,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: DutyRecruitmentSummary,
            id: Int,
            uuid: String?,
            avatarUrl: String?,
            characterName: String?,
            areaName: String?,
            groupName: String?,
            targetAreaName: String?,
            dutyType: String?,
            dutyName: String?,
            teamComposition: String?,
            progress: String?,
            schedule: String?,
            strategy: String?,
            beginTime: Instant?,
            endTime: Instant?,
            responseCount: Int,
            status: Int,
            labels: List<DutyRecruitmentLabel>?,
            jobs: List<DutyRecruitmentJob>?,
            requiredJobCodes: List<String>?,
            roleCounts: DutyRecruitmentRoleCounts?,
            updatedAt: Instant?,
            mask: Int,
            marker: Any?,
        ): DutyRecruitmentSummary = source.copy(
            id = if (mask and (1 shl 0) != 0) source.id else id,
            uuid = if (mask and (1 shl 1) != 0) source.uuid else uuid,
            avatarUrl = if (mask and (1 shl 2) != 0) source.avatarUrl else avatarUrl,
            characterName = if (mask and (1 shl 3) != 0) source.characterName else requireNotNull(characterName),
            areaName = if (mask and (1 shl 4) != 0) source.areaName else requireNotNull(areaName),
            groupName = if (mask and (1 shl 5) != 0) source.groupName else requireNotNull(groupName),
            targetAreaName = if (mask and (1 shl 6) != 0) source.targetAreaName else requireNotNull(targetAreaName),
            dutyType = if (mask and (1 shl 7) != 0) source.dutyType else requireNotNull(dutyType),
            dutyName = if (mask and (1 shl 8) != 0) source.dutyName else requireNotNull(dutyName),
            teamComposition = if (mask and (1 shl 9) != 0) source.teamComposition else requireNotNull(teamComposition),
            progress = if (mask and (1 shl 10) != 0) source.progress else requireNotNull(progress),
            schedule = if (mask and (1 shl 11) != 0) source.schedule else requireNotNull(schedule),
            strategy = if (mask and (1 shl 12) != 0) source.strategy else requireNotNull(strategy),
            beginTime = if (mask and (1 shl 13) != 0) source.beginTime else beginTime,
            endTime = if (mask and (1 shl 14) != 0) source.endTime else endTime,
            responseCount = if (mask and (1 shl 15) != 0) source.responseCount else responseCount,
            status = if (mask and (1 shl 16) != 0) source.status else status,
            labels = if (mask and (1 shl 17) != 0) source.labels else requireNotNull(labels),
            jobs = if (mask and (1 shl 18) != 0) source.jobs else requireNotNull(jobs),
            requiredJobCodes = if (mask and (1 shl 19) != 0) source.requiredJobCodes else requireNotNull(requiredJobCodes),
            roleCounts = if (mask and (1 shl 20) != 0) source.roleCounts else requireNotNull(roleCounts),
            updatedAt = if (mask and (1 shl 21) != 0) source.updatedAt else updatedAt,
        )
    }
}

data class DutyRecruitmentDetail(
    val summary: DutyRecruitmentSummary,
    val targetGroupName: String?,
    val teamDetail: String,
    val recruitRequirements: String,
    val strategyDescription: String,
    val contactInfo: String,
    val dueDay: Int,
    val createdAt: Instant?,
    val lastResponseTime: Instant?,
    val isResponded: Boolean,
    val isShare: Boolean,
    val relation: Int?,
    val createdBy: String?,
)

data class DutyRecruitmentDutyConfig(
    val id: String,
    val dutyType: String,
    val dutyName: String,
    val teamComposition: String,
    val weight: Int,
)

/** 响应对象原始组名及其有效职业行，行顺序与来源一致；不由roleType推断。 */
data class DutyRecruitmentJobGroup(val name: String, val jobs: List<DutyRecruitmentJob>)

data class DutyRecruitmentCatalogs @JvmOverloads constructor(
    val jobs: Map<String, DutyRecruitmentJob> = emptyMap(),
    val duties: List<DutyRecruitmentDutyConfig> = emptyList(),
    /** null为旧快照未提供分组；空列表为来源已解析但没有有效非空组。 */
    val jobGroups: List<DutyRecruitmentJobGroup>? = null,
) {
    /** 保留旧Kotlin默认构造描述符和原两个默认参数的mask。 */
    @Suppress("UNUSED_PARAMETER")
    constructor(jobs: Map<String, DutyRecruitmentJob>?, duties: List<DutyRecruitmentDutyConfig>?,
        mask: Int, marker: kotlin.jvm.internal.DefaultConstructorMarker?) :
        this(if (mask and 1 != 0) emptyMap() else requireNotNull(jobs),
            if (mask and 2 != 0) emptyList() else requireNotNull(duties), null)

    /** 旧JVM两字段copy保留新增的来源事实。 */
    fun copy(jobs: Map<String, DutyRecruitmentJob>, duties: List<DutyRecruitmentDutyConfig>): DutyRecruitmentCatalogs =
        DutyRecruitmentCatalogs(jobs, duties, jobGroups)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(source: DutyRecruitmentCatalogs, jobs: Map<String, DutyRecruitmentJob>?,
            duties: List<DutyRecruitmentDutyConfig>?, mask: Int, marker: Any?): DutyRecruitmentCatalogs =
            source.copy(if (mask and 1 != 0) source.jobs else requireNotNull(jobs),
                if (mask and 2 != 0) source.duties else requireNotNull(duties))
    }
    val dutyTypes: List<String>
        get() = duties.map { it.dutyType }.distinct()
    fun dutyNames(type: String) = duties.filter { type.isBlank() || it.dutyType == type }
        .sortedByDescending(DutyRecruitmentDutyConfig::weight).map { it.dutyName }.distinct()
}

enum class CommunityRecruitmentKind(val listEndpoint: String, val detailEndpoint: String) {
    Beginner("api/home/recruit/recruitNeList", "api/home/recruit/getNeDetail"),
    Guild("api/home/recruit/recruitGuildList", "api/home/recruit/getRecruitGuildDetail"),
    Other("api/home/recruit/recruitOtherList", "api/home/recruit/getOtherDetail"),
    RolePlay("api/home/recruit/recruitRpList", "api/home/recruit/getRpDetail");

    val requiresAuthentication: Boolean get() = this == Guild
}

data class CommunityRecruitmentQuery(
    val kind: CommunityRecruitmentKind,
    val page: Int = 1,
    val limit: Int = 20,
    val keyword: String = "",
    val areaId: String = "",
    val groupId: String = "",
    val styleIds: List<String> = emptyList(),
    val identity: String = "",
    val guildLabelIds: List<String> = emptyList(),
    val activeMemberCounts: String = "",
    val categoryIds: List<String> = emptyList(),
    val rolePlayTypes: List<String> = emptyList(),
    val rolePlayStatus: String = "",
    val order: String = "",
) {
    val rolePlayOrder: RolePlayRecruitmentOrder?
        get() = RolePlayRecruitmentOrder.fromWireValue(order)

    val rolePlayActivityStatus: RolePlayRecruitmentActivityStatus?
        get() = RolePlayRecruitmentActivityStatus.fromWireValue(rolePlayStatus)

    fun withOrder(order: RolePlayRecruitmentOrder): CommunityRecruitmentQuery =
        copy(order = order.wireValue)

    fun withActivityStatus(status: RolePlayRecruitmentActivityStatus?): CommunityRecruitmentQuery =
        copy(rolePlayStatus = status?.wireValue.orEmpty())
}

data class CommunityRecruitmentPage(
    val items: List<CommunityRecruitmentSummary>,
    val totalCount: Int,
    val currentPage: Int,
)

enum class BeginnerRecruitmentIdentity(val wireValue: Int) { Mentor(1), Newcomer(2) }
data class BeginnerRecruitmentStyle(val name: String, val iconUrl: String?)

data class BeginnerRecruitmentCard(
    val publisherName: String,
    val publisherServer: String?,
    val identity: BeginnerRecruitmentIdentity?,
    val title: String,
    val description: String?,
    val styles: List<BeginnerRecruitmentStyle>,
    val targetServer: String?,
    val weekdayTime: String?,
    val weekendTime: String?,
    val isResponded: Boolean,
    val recruiterContactInfo: String?,
)

data class GuildRecruitmentCard @JvmOverloads constructor(
    val guildName: String,
    val guildTag: String?,
    val server: String?,
    val weekdayTime: String?,
    val weekendTime: String?,
    val activeMembers: String?,
    val recruitmentTarget: String?,
    val labels: List<String>,
    val coverUrl: String?,
    val guildId: String? = null,
    val isResponded: Boolean = false,
    val recruiterContactInfo: String? = null,
) {
    fun copy(
        guildName: String,
        guildTag: String?,
        server: String?,
        weekdayTime: String?,
        weekendTime: String?,
        activeMembers: String?,
        recruitmentTarget: String?,
        labels: List<String>,
        coverUrl: String?,
    ): GuildRecruitmentCard = GuildRecruitmentCard(
        guildName, guildTag, server, weekdayTime, weekendTime, activeMembers,
        recruitmentTarget, labels, coverUrl, guildId, isResponded, recruiterContactInfo,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: GuildRecruitmentCard,
            guildName: String?,
            guildTag: String?,
            server: String?,
            weekdayTime: String?,
            weekendTime: String?,
            activeMembers: String?,
            recruitmentTarget: String?,
            labels: List<String>?,
            coverUrl: String?,
            mask: Int,
            marker: Any?,
        ): GuildRecruitmentCard = source.copy(
            guildName = if (mask and 1 != 0) source.guildName else requireNotNull(guildName),
            guildTag = if (mask and 2 != 0) source.guildTag else guildTag,
            server = if (mask and 4 != 0) source.server else server,
            weekdayTime = if (mask and 8 != 0) source.weekdayTime else weekdayTime,
            weekendTime = if (mask and 16 != 0) source.weekendTime else weekendTime,
            activeMembers = if (mask and 32 != 0) source.activeMembers else activeMembers,
            recruitmentTarget = if (mask and 64 != 0) source.recruitmentTarget else recruitmentTarget,
            labels = if (mask and 128 != 0) source.labels else requireNotNull(labels),
            coverUrl = if (mask and 256 != 0) source.coverUrl else coverUrl,
        )
    }
}

data class OtherRecruitmentCard @JvmOverloads constructor(
    val categoryName: String,
    val title: String,
    val description: String?,
    val publisherName: String,
    val publisherServer: String?,
    val publisherAvatarUrl: String?,
    val coverUrl: String?,
    val targetServer: String?,
    val responseCount: Int?,
    val isResponded: Boolean = false,
    val recruiterContactInfo: String? = null,
) {
    fun copy(
        categoryName: String,
        title: String,
        description: String?,
        publisherName: String,
        publisherServer: String?,
        publisherAvatarUrl: String?,
        coverUrl: String?,
        targetServer: String?,
        responseCount: Int?,
    ): OtherRecruitmentCard = OtherRecruitmentCard(
        categoryName, title, description, publisherName, publisherServer, publisherAvatarUrl,
        coverUrl, targetServer, responseCount, isResponded, recruiterContactInfo,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: OtherRecruitmentCard,
            categoryName: String?,
            title: String?,
            description: String?,
            publisherName: String?,
            publisherServer: String?,
            publisherAvatarUrl: String?,
            coverUrl: String?,
            targetServer: String?,
            responseCount: Int?,
            mask: Int,
            marker: Any?,
        ): OtherRecruitmentCard = source.copy(
            categoryName = if (mask and 1 != 0) source.categoryName else requireNotNull(categoryName),
            title = if (mask and 2 != 0) source.title else requireNotNull(title),
            description = if (mask and 4 != 0) source.description else description,
            publisherName = if (mask and 8 != 0) source.publisherName else requireNotNull(publisherName),
            publisherServer = if (mask and 16 != 0) source.publisherServer else publisherServer,
            publisherAvatarUrl = if (mask and 32 != 0) source.publisherAvatarUrl else publisherAvatarUrl,
            coverUrl = if (mask and 64 != 0) source.coverUrl else coverUrl,
            targetServer = if (mask and 128 != 0) source.targetServer else targetServer,
            responseCount = if (mask and 256 != 0) source.responseCount else responseCount,
        )
    }
}

enum class RolePlayRecruitmentType(val wireValue: String) { None("0"), Light("1"), Medium("2"), Heavy("3") }

enum class RolePlayRecruitmentActivityStatus(val wireValue: String) {
    Upcoming("0"),
    Active("1"),
    Inactive("-1"),
    ;

    companion object {
        fun fromWireValue(value: String): RolePlayRecruitmentActivityStatus? =
            entries.firstOrNull { it.wireValue == value }
    }
}

enum class RolePlayRecruitmentOrder(val wireValue: String) {
    Default(""),
    Hottest("hottest"),
    ScoreDescending("scoreDesc"),
    Latest("latest"),
    Earliest("earliest"),
    ;

    companion object {
        fun fromWireValue(value: String): RolePlayRecruitmentOrder? =
            entries.firstOrNull { it.wireValue == value }
    }
}

data class RolePlayRecruitmentCard @JvmOverloads constructor(
    val name: String,
    val types: List<RolePlayRecruitmentType>,
    val profile: String?,
    val openTime: String?,
    val labels: List<String>,
    val coverUrl: String?,
    val isStarred: Boolean? = null,
) {
    fun copy(
        name: String,
        types: List<RolePlayRecruitmentType>,
        profile: String?,
        openTime: String?,
        labels: List<String>,
        coverUrl: String?,
    ): RolePlayRecruitmentCard = RolePlayRecruitmentCard(
        name, types, profile, openTime, labels, coverUrl, isStarred,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RolePlayRecruitmentCard,
            name: String?,
            types: List<RolePlayRecruitmentType>?,
            profile: String?,
            openTime: String?,
            labels: List<String>?,
            coverUrl: String?,
            mask: Int,
            marker: Any?,
        ): RolePlayRecruitmentCard = source.copy(
            name = if (mask and 1 != 0) source.name else requireNotNull(name),
            types = if (mask and 2 != 0) source.types else requireNotNull(types),
            profile = if (mask and 4 != 0) source.profile else profile,
            openTime = if (mask and 8 != 0) source.openTime else openTime,
            labels = if (mask and 16 != 0) source.labels else requireNotNull(labels),
            coverUrl = if (mask and 32 != 0) source.coverUrl else coverUrl,
        )
    }
}

data class StarredRolePlayRecruitment(
    val summary: CommunityRecruitmentSummary,
    val isListed: Boolean,
)

data class CommunityRecruitmentSummary(
    val id: Int,
    val kind: CommunityRecruitmentKind,
    val title: String,
    val authorName: String?,
    val avatarUrl: String?,
    val sourceLocation: String?,
    val targetLocation: String?,
    val summary: String?,
    val coverUrl: String?,
    val footerImageUrls: List<String> = emptyList(),
    val activityCount: Int? = null,
    val updatedAt: Instant? = null,
    val beginner: BeginnerRecruitmentCard? = null,
    val guild: GuildRecruitmentCard? = null,
    val other: OtherRecruitmentCard? = null,
    val rolePlay: RolePlayRecruitmentCard? = null,
)

enum class CommunityRecruitmentInformationKind {
    Identity, Style, GuildTag, ActiveMembers, TargetMembers, RolePlayType, ActivityStatus,
    Address, ActivityCount, WeekdaySchedule, WeekendSchedule, CreatedAt, OpenTime, StarCount,
}
data class CommunityRecruitmentInformation(val kind: CommunityRecruitmentInformationKind, val value: String)
enum class CommunityRecruitmentContentKind { Description, Profile, Requirements, Schedule }
data class CommunityRecruitmentContent(
    val kind: CommunityRecruitmentContentKind,
    val text: String,
    val html: String,
    val imageUrls: List<String> = emptyList(),
)
data class CommunityRecruitmentDetail(
    val summary: CommunityRecruitmentSummary,
    val information: List<CommunityRecruitmentInformation>,
    val content: List<CommunityRecruitmentContent>,
)

data class RolePlayRecruitmentMember(
    val id: Int,
    val name: String,
    val identity: String?,
    val avatarUrl: String?,
    val description: String?,
    val detailImageUrls: List<String>,
)
data class RolePlayRecruitmentSubcomment(
    val id: String,
    val authorName: String,
    val avatarUrl: String?,
    val replyTargetName: String?,
    val content: String,
    val imageUrls: List<String>,
    /** Original mask_content markup retained for the iOS-style rich renderer. */
    val contentHtml: String = "",
)
data class RolePlayRecruitmentReview @JvmOverloads constructor(
    val id: String,
    val authorName: String,
    val avatarUrl: String?,
    val location: String?,
    val content: String,
    val score: String?,
    val likeCount: Int,
    val isLiked: Boolean,
    val createdAt: Instant?,
    val imageUrls: List<String>,
    val childCount: Int,
    val childPreviewReplies: List<RolePlayRecruitmentSubcomment> = emptyList(),
    /** Original mask_content markup retained for the iOS-style rich renderer. */
    val contentHtml: String = "",
    /** Nullable raw count from server when present; null if omitted in payload or legacy callers. */
    val sourceLikeCount: Int? = null,
) {
    /** Nullable compat helper mirroring iOS `RolePlayRecruitmentReview.likeCount: Int?`. */
    val likeCountOrNull: Int? get() = sourceLikeCount

    fun withChildPreviewReplies(replies: List<RolePlayRecruitmentSubcomment>): RolePlayRecruitmentReview =
        copy(childPreviewReplies = replies)

    fun withLikeResult(value: Int): RolePlayRecruitmentReview {
        val nextIsLiked = value == 1
        val change = if (nextIsLiked == isLiked) 0 else if (nextIsLiked) 1 else -1
        val nextCount = (likeCount + change).coerceAtLeast(0)
        return copy(likeCount = nextCount, isLiked = nextIsLiked, sourceLikeCount = nextCount)
    }

    @Suppress("UNUSED_PARAMETER")
    constructor(
        id: String,
        authorName: String,
        avatarUrl: String?,
        location: String?,
        content: String,
        score: String?,
        likeCount: Int,
        isLiked: Boolean,
        createdAt: Instant?,
        imageUrls: List<String>,
        childCount: Int,
        childPreviewReplies: List<RolePlayRecruitmentSubcomment>,
        contentHtml: String,
        mask: Int,
        marker: kotlin.jvm.internal.DefaultConstructorMarker?,
    ) : this(
        id = id,
        authorName = authorName,
        avatarUrl = avatarUrl,
        location = location,
        content = content,
        score = score,
        likeCount = likeCount,
        isLiked = isLiked,
        createdAt = createdAt,
        imageUrls = imageUrls,
        childCount = childCount,
        childPreviewReplies = if (mask and (1 shl 11) != 0) emptyList() else childPreviewReplies,
        contentHtml = if (mask and (1 shl 12) != 0) "" else contentHtml,
        sourceLikeCount = null,
    )

    fun copy(
        id: String,
        authorName: String,
        avatarUrl: String?,
        location: String?,
        content: String,
        score: String?,
        likeCount: Int,
        isLiked: Boolean,
        createdAt: Instant?,
        imageUrls: List<String>,
        childCount: Int,
        childPreviewReplies: List<RolePlayRecruitmentSubcomment>,
        contentHtml: String,
    ): RolePlayRecruitmentReview = RolePlayRecruitmentReview(
        id, authorName, avatarUrl, location, content, score, likeCount, isLiked,
        createdAt, imageUrls, childCount, childPreviewReplies, contentHtml,
        if (sourceLikeCount != null && likeCount != this.likeCount) likeCount else sourceLikeCount,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RolePlayRecruitmentReview,
            id: String?,
            authorName: String?,
            avatarUrl: String?,
            location: String?,
            content: String?,
            score: String?,
            likeCount: Int,
            isLiked: Boolean,
            createdAt: Instant?,
            imageUrls: List<String>?,
            childCount: Int,
            childPreviewReplies: List<RolePlayRecruitmentSubcomment>?,
            contentHtml: String?,
            mask: Int,
            marker: Any?,
        ): RolePlayRecruitmentReview = source.copy(
            id = if (mask and (1 shl 0) != 0) source.id else requireNotNull(id),
            authorName = if (mask and (1 shl 1) != 0) source.authorName else requireNotNull(authorName),
            avatarUrl = if (mask and (1 shl 2) != 0) source.avatarUrl else avatarUrl,
            location = if (mask and (1 shl 3) != 0) source.location else location,
            content = if (mask and (1 shl 4) != 0) source.content else requireNotNull(content),
            score = if (mask and (1 shl 5) != 0) source.score else score,
            likeCount = if (mask and (1 shl 6) != 0) source.likeCount else likeCount,
            isLiked = if (mask and (1 shl 7) != 0) source.isLiked else isLiked,
            createdAt = if (mask and (1 shl 8) != 0) source.createdAt else createdAt,
            imageUrls = if (mask and (1 shl 9) != 0) source.imageUrls else requireNotNull(imageUrls),
            childCount = if (mask and (1 shl 10) != 0) source.childCount else childCount,
            childPreviewReplies = if (mask and (1 shl 11) != 0) source.childPreviewReplies else requireNotNull(childPreviewReplies),
            contentHtml = if (mask and (1 shl 12) != 0) source.contentHtml else requireNotNull(contentHtml),
        )
    }
}

data class RolePlayRecruitmentReviewPage @JvmOverloads constructor(
    val items: List<RolePlayRecruitmentReview>,
    val page: Int,
    val hasMore: Boolean,
    val totalCount: Int? = null,
) {
    fun copy(
        items: List<RolePlayRecruitmentReview>,
        page: Int,
        hasMore: Boolean,
    ): RolePlayRecruitmentReviewPage = RolePlayRecruitmentReviewPage(items, page, hasMore, totalCount)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RolePlayRecruitmentReviewPage,
            items: List<RolePlayRecruitmentReview>?,
            page: Int,
            hasMore: Boolean,
            mask: Int,
            marker: Any?,
        ): RolePlayRecruitmentReviewPage = source.copy(
            items = if (mask and 1 != 0) source.items else requireNotNull(items),
            page = if (mask and 2 != 0) source.page else page,
            hasMore = if (mask and 4 != 0) source.hasMore else hasMore,
        )
    }
}
data class RolePlayRecruitmentSubcommentPage(val items: List<RolePlayRecruitmentSubcomment>, val page: Int, val hasMore: Boolean)
data class RolePlayRecruitmentRating(val counts: List<Int>) {
    val totalCount: Int get() = counts.sum()
    val averageScore: Double get() = if (totalCount == 0) 0.0 else
        counts.mapIndexed { index, count -> (index + 1) * count }.sum().toDouble() / totalCount
}

data class CommunityRecruitmentFilterOption(val id: String, val name: String)
data class CommunityRecruitmentServer(val id: String, val name: String)
data class CommunityRecruitmentArea(val id: String, val name: String, val servers: List<CommunityRecruitmentServer>)
data class CommunityRecruitmentFilterCatalog(
    val styles: List<CommunityRecruitmentFilterOption> = emptyList(),
    val guildLabels: List<CommunityRecruitmentFilterOption> = emptyList(),
    val categories: List<CommunityRecruitmentFilterOption> = emptyList(),
    val areas: List<CommunityRecruitmentArea> = emptyList(),
)

sealed class DutyRecruitmentException(message: String) : Exception(message) {
    data object AuthenticationRequired : DutyRecruitmentException("Rising Stones identity is required")
    data object MissingPayload : DutyRecruitmentException("The recruitment service returned no data")
    data class Business(val code: Int, val reason: String?) :
        DutyRecruitmentException(reason ?: "The recruitment service is unavailable ($code)")
}

interface DutyRecruitmentService {
    /** Current verified identity for authenticated recruitment reads; write permission is separate. */
    val hasCommunityIdentity: Boolean
    suspend fun fetchDutyRecruitments(query: DutyRecruitmentListQuery): DutyRecruitmentListPage
    suspend fun fetchDutyRecruitmentDetail(id: Int): DutyRecruitmentDetail
    suspend fun respondToDutyRecruitment(id: Int, contactInfo: String): String?
    suspend fun respondToBeginnerRecruitment(id: Int, contactInfo: String): String?
    suspend fun fetchCatalogs(): DutyRecruitmentCatalogs
    suspend fun fetchCommunityRecruitments(query: CommunityRecruitmentQuery): CommunityRecruitmentPage
    suspend fun fetchCommunityRecruitmentDetail(id: Int, kind: CommunityRecruitmentKind): CommunityRecruitmentDetail
    suspend fun fetchCommunityFilterCatalog(kind: CommunityRecruitmentKind): CommunityRecruitmentFilterCatalog
    suspend fun fetchRolePlayMembers(id: Int): List<RolePlayRecruitmentMember>
    suspend fun fetchRolePlayReviews(id: Int, page: Int, limit: Int): RolePlayRecruitmentReviewPage
    suspend fun fetchRolePlaySubcomments(rootParentId: String, page: Int, limit: Int): RolePlayRecruitmentSubcommentPage
    suspend fun fetchRolePlayRating(id: Int): RolePlayRecruitmentRating
    suspend fun likeRolePlayReview(id: String): Int
}
