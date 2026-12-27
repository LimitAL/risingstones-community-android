package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// MARK: - Editing Context & Seeds

data class RecruitmentEditContext(
    val recruitmentId: Int,
    val updatedAt: String? = null,
    val status: Int = 0,
    val dueDay: String = "3",
    val authorUuid: String? = null,
) {
    val isListed: Boolean get() = status == 1
    val statusFormValue: String get() = if (isListed) "1" else "0"

    fun isAuthoredBy(selfUuid: String?): Boolean {
        val author = authorUuid?.trim().orEmpty()
        val self = selfUuid?.trim().orEmpty()
        return author.isNotEmpty() && author == self
    }

    companion object {
        private val ShanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")
        private val StandardFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun fallbackUpdatedAt(now: Instant = Instant.now()): String =
            StandardFormatter.format(now.atZone(ShanghaiZone))

        fun fallbackRolePlayUpdatedAt(now: Instant = Instant.now()): String {
            val zdt = now.atZone(ShanghaiZone)
            val hh = if (zdt.hour < 10) "0${zdt.hour}" else zdt.hour.toString()
            val mm = if (zdt.minute < 10) "0${zdt.minute}" else zdt.minute.toString()
            val ss = if (zdt.second < 10) "0${zdt.second}" else zdt.second.toString()
            return "${zdt.year}-${zdt.monthValue}-${zdt.dayOfMonth} $hh:$mm:$ss"
        }
    }
}

data class DutyRecruitmentEditSeed(
    val context: RecruitmentEditContext,
    val form: DutyRecruitmentPublishForm,
    val clearedClosedArea: Boolean = false,
) {
    fun isEditableBy(selfUuid: String?): Boolean = context.isAuthoredBy(selfUuid)
}

data class DutyRecruitmentUpdateDraft(
    val context: RecruitmentEditContext,
    val content: DutyRecruitmentCreateDraft,
)

data class CommunityRecruitmentEditSeed(
    val kind: CommunityPublishKind,
    val context: RecruitmentEditContext,
    val form: CommunityRecruitmentPublishForm,
    val detailHtml: String,
    val coverUrl: String? = null,
    val targetAreaName: String? = null,
    val targetGroupName: String? = null,
    val clearedClosedArea: Boolean = false,
) {
    fun isEditableBy(selfUuid: String?): Boolean = context.isAuthoredBy(selfUuid)
}

data class CommunityRecruitmentUpdateDraft(
    val context: RecruitmentEditContext,
    val content: CommunityRecruitmentCreateDraft,
) {
    val kind: CommunityPublishKind get() = content.kind
}

data class GuildRecruitmentEditSeed(
    val context: RecruitmentEditContext,
    val form: GuildRecruitmentPublishForm,
    val detailHtml: String,
    val coverUrl: String? = null,
    val footImageUrls: List<String> = emptyList(),
)

data class RolePlayRecruitmentEditSeed(
    val context: RecruitmentEditContext,
    val form: RolePlayRecruitmentPublishForm,
    val detailHtml: String,
    val coverUrl: String? = null,
    val mobileCoverUrl: String? = null,
    val footImageUrls: List<String> = emptyList(),
) {
    fun isEditableBy(selfUuid: String?): Boolean = context.isAuthoredBy(selfUuid)
}

class RecruitmentUpdateUnconfirmedException(
    message: String = "Recruitment update outcome unconfirmed",
) : IllegalStateException(message)

// MARK: - My Recruitments & Responses

data class RecruitmentResponseRecord(
    val id: String,
    val uuid: String?,
    val characterName: String,
    val areaName: String?,
    val groupName: String?,
    val avatarUrl: String?,
    val contactInfo: String?,
    val respondedAt: Instant?,
) {
    val location: String?
        get() = listOfNotNull(areaName, groupName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(" · ")
            .takeIf(String::isNotEmpty)
}

data class RecruitmentResponsePage(
    val items: List<RecruitmentResponseRecord>,
    val currentPage: Int,
    val reachedEnd: Boolean,
)

data class MyCommunityRecruitment(
    val id: Int,
    val kind: CommunityRecruitmentKind,
    val title: String,
    val status: Int,
    val typeName: String? = null,
    val identity: BeginnerRecruitmentIdentity? = null,
    val targetLocation: String? = null,
    val endTime: Instant? = null,
    val responseCount: Int? = null,
    val coverUrl: String? = null,
    val rolePlayTypes: List<RolePlayRecruitmentType> = emptyList(),
    val polishTime: Instant? = null,
    val embeddedResponses: List<RecruitmentResponseRecord> = emptyList(),
) {
    val isListed: Boolean get() = status == 1

    fun isPolishedToday(
        zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
        now: Instant = Instant.now(),
    ): Boolean = polishTime?.let {
        it.atZone(zoneId).toLocalDate() == now.atZone(zoneId).toLocalDate()
    } ?: false
}

data class MyCommunityRecruitmentPage(
    val items: List<MyCommunityRecruitment>,
    val currentPage: Int,
    val reachedEnd: Boolean,
)

data class UserCommunityRecruitmentPage(
    val items: List<CommunityRecruitmentSummary>,
    val currentPage: Int,
    val reachedEnd: Boolean,
)

// MARK: - RP Management (Activities & Members)

object RolePlayManagementLimits {
    const val ActivityName: Int = 20
    const val MemberName: Int = 20
    const val MemberIdentity: Int = 10
    const val MemberDetail: Int = 400
    const val MemberManageLimit: Int = 50
}

enum class RolePlayActivityValidationError {
    NameRequired,
    NameTooLong,
    CoverRequired,
    InvalidTimeRange,
}

class RolePlayActivityValidationException(
    val error: RolePlayActivityValidationError,
) : IllegalArgumentException("Invalid RP activity input: $error")

data class RolePlayActivityDraft(
    val id: Int? = null,
    val rpId: Int,
    val name: String,
    val coverUrl: String,
    val beginTime: Instant,
    val endTime: Instant,
    val detail: String = "",
    val status: Int = 1,
) {
    val formattedBeginTime: String get() = formatTimestamp(beginTime)
    val formattedEndTime: String get() = formatTimestamp(endTime)

    companion object {
        private val ShanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")
        private val Formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun formatTimestamp(instant: Instant, zoneId: ZoneId = ShanghaiZone): String =
            Formatter.format(instant.atZone(zoneId))
    }
}

data class RolePlayActivityFormInput(
    val name: String = "",
    val coverUrl: String = "",
    val beginTime: Instant = Instant.now(),
    val endTime: Instant = Instant.now().plusSeconds(7200),
    val detail: String = "",
    val listsImmediately: Boolean = true,
) {
    fun validationError(): RolePlayActivityValidationError? {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return RolePlayActivityValidationError.NameRequired
        if (trimmedName.length > RolePlayManagementLimits.ActivityName) {
            return RolePlayActivityValidationError.NameTooLong
        }
        if (coverUrl.isBlank()) return RolePlayActivityValidationError.CoverRequired
        if (!endTime.isAfter(beginTime)) return RolePlayActivityValidationError.InvalidTimeRange
        return null
    }

    fun toDraftOrNull(rpId: Int, existingId: Int? = null): RolePlayActivityDraft? {
        if (validationError() != null) return null
        return RolePlayActivityDraft(
            id = existingId,
            rpId = rpId,
            name = name.trim(),
            coverUrl = coverUrl.trim(),
            beginTime = beginTime,
            endTime = endTime,
            detail = detail.trim(),
            status = if (listsImmediately) 1 else 0,
        )
    }

    fun toDraftOrThrow(rpId: Int, existingId: Int? = null): RolePlayActivityDraft {
        validationError()?.let { throw RolePlayActivityValidationException(it) }
        return requireNotNull(toDraftOrNull(rpId, existingId))
    }
}

enum class RolePlayMemberValidationError {
    NameRequired,
    NameTooLong,
    IdentityTooLong,
    DetailTooLong,
    AvatarRequired,
}

class RolePlayMemberValidationException(
    val error: RolePlayMemberValidationError,
) : IllegalArgumentException("Invalid RP member input: $error")

data class RolePlayMemberDraft(
    val id: Int? = null,
    val rpId: Int,
    val name: String,
    val avatarUrl: String,
    val identity: String = "",
    val detailImageUrl: String = "",
    val detail: String = "",
    val updatedAt: String? = null,
)

data class RolePlayMemberFormInput(
    val name: String = "",
    val identity: String = "",
    val detail: String = "",
    val avatarUrl: String = "",
    val detailImageUrl: String = "",
) {
    fun validationError(): RolePlayMemberValidationError? {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return RolePlayMemberValidationError.NameRequired
        if (trimmedName.length > RolePlayManagementLimits.MemberName) {
            return RolePlayMemberValidationError.NameTooLong
        }
        if (identity.trim().length > RolePlayManagementLimits.MemberIdentity) {
            return RolePlayMemberValidationError.IdentityTooLong
        }
        if (detail.trim().length > RolePlayManagementLimits.MemberDetail) {
            return RolePlayMemberValidationError.DetailTooLong
        }
        if (avatarUrl.isBlank()) return RolePlayMemberValidationError.AvatarRequired
        return null
    }

    fun toDraftOrNull(
        rpId: Int,
        existingId: Int? = null,
        updatedAt: String? = null,
    ): RolePlayMemberDraft? {
        if (validationError() != null) return null
        return RolePlayMemberDraft(
            id = existingId,
            rpId = rpId,
            name = name.trim(),
            avatarUrl = avatarUrl.trim(),
            identity = identity.trim(),
            detailImageUrl = detailImageUrl.trim(),
            detail = detail.trim(),
            updatedAt = updatedAt,
        )
    }

    fun toDraftOrThrow(
        rpId: Int,
        existingId: Int? = null,
        updatedAt: String? = null,
    ): RolePlayMemberDraft {
        validationError()?.let { throw RolePlayMemberValidationException(it) }
        return requireNotNull(toDraftOrNull(rpId, existingId, updatedAt))
    }
}

// MARK: - Optional Service Capabilities

interface DutyRecruitmentEditingService {
    suspend fun fetchDutyRecruitmentEditSeed(id: Int): DutyRecruitmentEditSeed
    suspend fun updateDutyRecruitment(draft: DutyRecruitmentUpdateDraft): String?
}

interface CommunityRecruitmentPublishingService {
    suspend fun createCommunityRecruitment(draft: CommunityRecruitmentCreateDraft): DutyRecruitmentCreateResult
    suspend fun fetchCommunityRecruitmentEditSeed(kind: CommunityPublishKind, id: Int): CommunityRecruitmentEditSeed
    suspend fun updateCommunityRecruitment(draft: CommunityRecruitmentUpdateDraft): String?
    suspend fun fetchGuildMembership(): GuildMembership
    suspend fun fetchGuildRecruitmentEligibility(): GuildRecruitmentEligibility
    suspend fun saveGuildRecruitment(
        submission: GuildRecruitmentSubmission,
        existing: RecruitmentEditContext? = null,
    ): DutyRecruitmentCreateResult
    suspend fun fetchRolePlayRecruitmentAreas(): List<CommunityRecruitmentArea>
    suspend fun createRolePlayRecruitment(submission: RolePlayRecruitmentSubmission): DutyRecruitmentCreateResult
    suspend fun fetchRolePlayRecruitmentEditSeed(id: Int): RolePlayRecruitmentEditSeed
    suspend fun updateRolePlayRecruitment(
        submission: RolePlayRecruitmentSubmission,
        context: RecruitmentEditContext,
    ): String?
}

interface DutyRecruitmentPolishAndResponseService {
    suspend fun polishDutyRecruitment(id: Int)
    suspend fun oneKeyPolishRecruitments(): String?
    suspend fun fetchDutyRecruitmentResponses(id: Int, page: Int, limit: Int): RecruitmentResponsePage
}

interface CommunityRecruitmentManagementService {
    suspend fun fetchMyCommunityRecruitments(
        kind: CommunityRecruitmentKind,
        page: Int,
        limit: Int,
        ownerUuid: String? = null,
    ): MyCommunityRecruitmentPage
    suspend fun unlistCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int)
    suspend fun relistCommunityRecruitment(
        kind: CommunityRecruitmentKind,
        id: Int,
        options: DutyRecruitmentRelistOptions,
    )
    suspend fun deleteCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int)
    suspend fun polishCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int)
    suspend fun fetchCommunityRecruitmentResponses(
        kind: CommunityRecruitmentKind,
        id: Int,
        page: Int,
        limit: Int,
    ): RecruitmentResponsePage
}

interface RecruitmentProfileAndInteractionService {
    suspend fun fetchUserDutyRecruitments(uuid: String, page: Int, limit: Int): MyDutyRecruitmentPage
    suspend fun fetchUserCommunityRecruitments(
        uuid: String,
        kind: CommunityRecruitmentKind,
        page: Int,
        limit: Int,
    ): UserCommunityRecruitmentPage
    suspend fun respondToGuildRecruitment(id: Int, contactInfo: String): String?
    suspend fun respondToOtherRecruitment(id: Int, contactInfo: String): String?
    suspend fun toggleRolePlayStar(id: Int): Boolean
    suspend fun fetchStarredRolePlayRecruitments(): List<StarredRolePlayRecruitment>
}

interface RolePlayManagementService {
    suspend fun createRolePlayActivity(draft: RolePlayActivityDraft): Int?
    suspend fun updateRolePlayActivity(draft: RolePlayActivityDraft)
    suspend fun shelveRolePlayActivity(id: Int, isListed: Boolean)
    suspend fun deleteRolePlayActivity(id: Int)
    suspend fun createRolePlayMember(draft: RolePlayMemberDraft): Int?
    suspend fun updateRolePlayMember(draft: RolePlayMemberDraft)
    suspend fun deleteRolePlayMember(id: Int)
    suspend fun sortRolePlayMembers(rpId: Int, memberIds: List<Int>)
    suspend fun fetchRolePlayMyReviews(id: Int, page: Int, limit: Int): RolePlayRecruitmentReviewPage
}
