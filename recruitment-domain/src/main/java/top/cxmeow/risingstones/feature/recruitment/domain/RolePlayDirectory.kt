package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant

/** Optional, read-only access to a role-play recruitment's members and activities. */
interface RolePlayDirectoryService : DutyRecruitmentService {
    suspend fun fetchRolePlayMemberPage(query: RolePlayMemberQuery): RolePlayMemberPage
    suspend fun fetchRolePlayMemberDetail(id: Int): RolePlayMemberDetail
    suspend fun fetchRolePlayActivities(recruitmentId: Int): List<RolePlayActivity>
    suspend fun fetchRolePlayActivityDetail(id: Int): RolePlayActivityDetail
    suspend fun fetchRolePlayActivityPage(query: RolePlayActivityQuery): RolePlayActivityPage {
        val items = fetchRolePlayActivities(query.recruitmentId)
        return RolePlayActivityPage(
            items = items,
            totalCount = items.size,
            page = query.page.coerceAtLeast(1),
            hasMore = false,
        )
    }
}

data class RolePlayActivityQuery(
    val recruitmentId: Int,
    val page: Int = 1,
    val limit: Int = 20,
)

data class RolePlayActivityPage(
    val items: List<RolePlayActivity>,
    val totalCount: Int,
    val page: Int,
    val hasMore: Boolean,
)

data class RolePlayMemberQuery(
    val recruitmentId: Int,
    val page: Int = 1,
    val limit: Int = 10,
    /** Opaque first-page value to send unchanged with subsequent pages. */
    val pageTime: String? = null,
)

data class RolePlayMemberPage(
    val items: List<RolePlayRecruitmentMember>,
    val page: Int,
    val hasMore: Boolean,
    val pageTime: String?,
)

data class RolePlayMemberDetail @JvmOverloads constructor(
    val id: Int,
    /** Null when the response does not identify its parent recruitment. */
    val recruitmentId: Int?,
    val name: String,
    val identity: String?,
    val avatarUrl: String?,
    /** Plain text; markup-looking text and entities must remain literal. */
    val description: String?,
    val detailImageUrl: String?,
    val updatedAt: String? = null,
) {
    fun copy(
        id: Int,
        recruitmentId: Int?,
        name: String,
        identity: String?,
        avatarUrl: String?,
        description: String?,
        detailImageUrl: String?,
    ): RolePlayMemberDetail = RolePlayMemberDetail(
        id, recruitmentId, name, identity, avatarUrl, description, detailImageUrl, updatedAt,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RolePlayMemberDetail,
            id: Int,
            recruitmentId: Int?,
            name: String?,
            identity: String?,
            avatarUrl: String?,
            description: String?,
            detailImageUrl: String?,
            mask: Int,
            marker: Any?,
        ): RolePlayMemberDetail = source.copy(
            id = if (mask and 1 != 0) source.id else id,
            recruitmentId = if (mask and 2 != 0) source.recruitmentId else recruitmentId,
            name = if (mask and 4 != 0) source.name else requireNotNull(name),
            identity = if (mask and 8 != 0) source.identity else identity,
            avatarUrl = if (mask and 16 != 0) source.avatarUrl else avatarUrl,
            description = if (mask and 32 != 0) source.description else description,
            detailImageUrl = if (mask and 64 != 0) source.detailImageUrl else detailImageUrl,
        )
    }
}

enum class RolePlayActivityPhase { Upcoming, Active, Ended }

data class RolePlayActivity @JvmOverloads constructor(
    val id: Int,
    val recruitmentId: Int?,
    val name: String,
    val coverUrl: String?,
    /** Original date value. A timezone must not be inferred from local date text. */
    val beginTime: String?,
    val endTime: String?,
    /** Publication state: 0 is hidden, 1 is published; unknown values are retained. */
    val status: Int?,
    /** Activity state: 0 is upcoming, 1 is ongoing; unknown values are retained. */
    val activityStatus: Int?,
    val beginTimeInstant: Instant? = null,
    val endTimeInstant: Instant? = null,
    val detail: String? = null,
) {
    val isListed: Boolean get() = status != 0

    fun phase(at: Instant = Instant.now()): RolePlayActivityPhase {
        beginTimeInstant?.let { if (at.isBefore(it)) return RolePlayActivityPhase.Upcoming }
        endTimeInstant?.let { if (at.isAfter(it)) return RolePlayActivityPhase.Ended }
        return RolePlayActivityPhase.Active
    }

    fun copy(
        id: Int,
        recruitmentId: Int?,
        name: String,
        coverUrl: String?,
        beginTime: String?,
        endTime: String?,
        status: Int?,
        activityStatus: Int?,
    ): RolePlayActivity = RolePlayActivity(
        id, recruitmentId, name, coverUrl, beginTime, endTime, status, activityStatus,
        beginTimeInstant, endTimeInstant, detail,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RolePlayActivity,
            id: Int,
            recruitmentId: Int?,
            name: String?,
            coverUrl: String?,
            beginTime: String?,
            endTime: String?,
            status: Int?,
            activityStatus: Int?,
            mask: Int,
            marker: Any?,
        ): RolePlayActivity = source.copy(
            id = if (mask and 1 != 0) source.id else id,
            recruitmentId = if (mask and 2 != 0) source.recruitmentId else recruitmentId,
            name = if (mask and 4 != 0) source.name else requireNotNull(name),
            coverUrl = if (mask and 8 != 0) source.coverUrl else coverUrl,
            beginTime = if (mask and 16 != 0) source.beginTime else beginTime,
            endTime = if (mask and 32 != 0) source.endTime else endTime,
            status = if (mask and 64 != 0) source.status else status,
            activityStatus = if (mask and 128 != 0) source.activityStatus else activityStatus,
        )
    }
}

data class RolePlayActivityDetail(
    val activity: RolePlayActivity,
    /** Original official markup for consumers that supply their own renderer. */
    val contentHtml: String,
    val bodyBlocks: List<RolePlayActivityBodyBlock>,
    /** The basic native blocks cannot fully represent all supplied markup. */
    val hasUnsupportedContent: Boolean,
)

sealed interface RolePlayActivityBodyBlock {
    /** Basic formatting and HTTPS links, with executable attributes removed. */
    data class Html(val contentHtml: String) : RolePlayActivityBodyBlock
    data class Image(
        val url: String,
        val alternativeText: String? = null,
        val linkUrl: String? = null,
    ) : RolePlayActivityBodyBlock
}
