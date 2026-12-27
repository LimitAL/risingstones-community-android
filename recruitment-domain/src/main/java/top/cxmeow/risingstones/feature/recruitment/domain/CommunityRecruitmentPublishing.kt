package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant
import java.time.ZoneId

enum class CommunityPublishKind(
    val recruitmentKind: CommunityRecruitmentKind,
    val createPath: String,
    val updatePath: String,
) {
    Beginner(
        CommunityRecruitmentKind.Beginner,
        "api/home/recruit/createNoviceEntertain",
        "api/home/recruit/updateNoviceEntertain",
    ),
    Other(
        CommunityRecruitmentKind.Other,
        "api/home/recruit/createRecruitOther",
        "api/home/recruit/updateRecruitOther",
    ),
    ;

    val fillsMissingUpdatedAt: Boolean
        get() = this == Other

    companion object {
        fun fromKind(kind: CommunityRecruitmentKind): CommunityPublishKind? = when (kind) {
            CommunityRecruitmentKind.Beginner -> Beginner
            CommunityRecruitmentKind.Other -> Other
            CommunityRecruitmentKind.Guild, CommunityRecruitmentKind.RolePlay -> null
        }
    }
}

data class BeginnerActiveHours(
    val startHour: Int? = null,
    val endHour: Int? = null,
) {
    val isEmpty: Boolean
        get() = startHour == null && endHour == null

    val isComplete: Boolean
        get() = startHour != null && endHour != null &&
            startHour in ValidHours && endHour in ValidHours

    val formValue: String?
        get() = if (!isComplete) null else "${label(requireNotNull(startHour))}-${label(requireNotNull(endHour))}"

    companion object {
        val ValidHours: IntRange = 0..24

        fun label(hour: Int): String = if (hour < 10) "0$hour:00" else "$hour:00"

        fun parse(text: String?): BeginnerActiveHours {
            val parts = (text ?: "").split('-')
            if (parts.size != 2) return BeginnerActiveHours()
            fun parseHour(part: String): Int? {
                val pieces = part.split(':')
                if (pieces.size != 2 || pieces[1] != "00") return null
                return pieces[0].toIntOrNull()?.takeIf { it in ValidHours }
            }
            return BeginnerActiveHours(parseHour(parts[0]), parseHour(parts[1]))
        }
    }
}

object CommunityRecruitmentPublishLimits {
    const val Title: Int = 30
    const val ContactInfo: Int = 30
    const val Styles: Int = 7
}

enum class CommunityPublishField {
    Title,
    Identity,
    Category,
    WeekdayTime,
    WeekendTime,
    TargetArea,
    TargetServer,
    Styles,
    Detail,
    Cover,
    ContactInfo,
    DueDays,
    Sharing,
    ;

    companion object {
        fun fromServer(value: String): CommunityPublishField? = when (value) {
            "title" -> Title
            "identity" -> Identity
            "category", "category_id" -> Category
            "weekday_time" -> WeekdayTime
            "weekend_time" -> WeekendTime
            "target_area_id" -> TargetArea
            "target_group_id" -> TargetServer
            "style" -> Styles
            "detail" -> Detail
            "cover_pic" -> Cover
            "contact_info" -> ContactInfo
            "due_day" -> DueDays
            "is_share", "scope" -> Sharing
            else -> null
        }
    }
}

data class CommunityRecruitmentPublishForm(
    val kind: CommunityPublishKind,
    val title: String = "",
    val targetAreaId: Int? = null,
    val targetGroupId: Int = 0,
    val contactInfo: String = "",
    val dueDays: Int = 3,
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
    val identity: BeginnerRecruitmentIdentity? = null,
    val weekdayHours: BeginnerActiveHours = BeginnerActiveHours(),
    val weekendHours: BeginnerActiveHours = BeginnerActiveHours(),
    val styleIds: List<String> = emptyList(),
    val categoryId: String? = null,
) {
    val dueDaysEnum: DutyRecruitmentDueDays?
        get() = DutyRecruitmentDueDays.fromWireValue(dueDays)

    val hasContent: Boolean
        get() = title.isNotBlank() || contactInfo.isNotBlank() || targetAreaId != null ||
            identity != null || !weekdayHours.isEmpty || !weekendHours.isEmpty ||
            styleIds.isNotEmpty() || categoryId != null

    fun selectArea(areaId: Int?): CommunityRecruitmentPublishForm =
        if (areaId == targetAreaId) this else copy(targetAreaId = areaId, targetGroupId = 0)

    fun toggleStyle(id: String): CommunityRecruitmentPublishForm =
        if (id in styleIds) {
            copy(styleIds = styleIds - id)
        } else if (styleIds.size < CommunityRecruitmentPublishLimits.Styles) {
            copy(styleIds = styleIds + id)
        } else {
            this
        }

    fun reconcile(catalog: CommunityRecruitmentFilterCatalog): CommunityRecruitmentPublishForm {
        val knownStyles = catalog.styles.mapTo(hashSetOf()) { it.id }
        val nextStyles = styleIds.filter { it in knownStyles }.distinct()
        val nextCategory = categoryId?.takeIf { id -> catalog.categories.any { it.id == id } }
        val area = targetAreaId?.takeIf { it > 0 }?.let { id ->
            catalog.areas.firstOrNull { it.id.toIntOrNull() == id }
        }
        val nextAreaId = area?.id?.toIntOrNull()
        val nextGroupId = if (area != null && targetGroupId != 0 &&
            area.servers.any { it.id.toIntOrNull() == targetGroupId }
        ) {
            targetGroupId
        } else {
            0
        }
        return copy(
            styleIds = nextStyles,
            categoryId = nextCategory,
            targetAreaId = nextAreaId,
            targetGroupId = nextGroupId,
        )
    }

    fun issues(): Map<CommunityPublishField, DutyPublishIssue> = buildMap {
        fun check(field: CommunityPublishField, text: String, limit: Int) {
            if (text.isBlank()) put(field, DutyPublishIssue.Required)
            else if (text.length > limit) put(field, DutyPublishIssue.TooLong)
        }
        check(CommunityPublishField.Title, title, CommunityRecruitmentPublishLimits.Title)
        if ((targetAreaId ?: 0) <= 0) put(CommunityPublishField.TargetArea, DutyPublishIssue.Required)
        check(CommunityPublishField.ContactInfo, contactInfo, CommunityRecruitmentPublishLimits.ContactInfo)
        when (kind) {
            CommunityPublishKind.Beginner -> {
                if (identity == null) put(CommunityPublishField.Identity, DutyPublishIssue.Required)
                if (!weekdayHours.isComplete) put(CommunityPublishField.WeekdayTime, DutyPublishIssue.Required)
                if (!weekendHours.isComplete) put(CommunityPublishField.WeekendTime, DutyPublishIssue.Required)
                if (styleIds.isEmpty()) put(CommunityPublishField.Styles, DutyPublishIssue.Required)
                else if (styleIds.size > CommunityRecruitmentPublishLimits.Styles) {
                    put(CommunityPublishField.Styles, DutyPublishIssue.TooMany)
                }
            }
            CommunityPublishKind.Other -> {
                if (categoryId.isNullOrBlank()) put(CommunityPublishField.Category, DutyPublishIssue.Required)
            }
        }
        if (dueDays !in listOf(3, 7, 15)) put(CommunityPublishField.DueDays, DutyPublishIssue.Required)
    }

    fun createDraft(
        detailHtml: String,
        coverUrl: String? = null,
        listsImmediately: Boolean,
    ): CommunityRecruitmentCreateDraft? {
        if (issues().isNotEmpty()) return null
        val areaId = targetAreaId?.takeIf { it > 0 } ?: return null
        val content = when (kind) {
            CommunityPublishKind.Beginner -> {
                val resolvedIdentity = identity ?: return null
                val weekday = weekdayHours.formValue ?: return null
                val weekend = weekendHours.formValue ?: return null
                CommunityRecruitmentCreateDraft.Content.Beginner(
                    identity = resolvedIdentity,
                    weekdayTime = weekday,
                    weekendTime = weekend,
                    styleIds = styleIds,
                )
            }
            CommunityPublishKind.Other -> {
                val resolvedCategory = categoryId?.takeIf(String::isNotBlank) ?: return null
                CommunityRecruitmentCreateDraft.Content.Other(
                    categoryId = resolvedCategory,
                    coverUrl = coverUrl?.trim()?.takeIf(String::isNotEmpty),
                )
            }
        }
        return CommunityRecruitmentCreateDraft(
            title = title.trim(),
            targetAreaId = areaId,
            targetGroupId = targetGroupId,
            contactInfo = contactInfo.trim(),
            detailHtml = detailHtml,
            content = content,
            dueDays = dueDays,
            listsImmediately = listsImmediately,
            sharesToDynamics = sharesToDynamics,
            visibility = visibility,
        )
    }

    fun changedFields(from: CommunityRecruitmentPublishForm): Set<CommunityPublishField> = buildSet {
        if (title != from.title) add(CommunityPublishField.Title)
        if (identity != from.identity) add(CommunityPublishField.Identity)
        if (categoryId != from.categoryId) add(CommunityPublishField.Category)
        if (weekdayHours != from.weekdayHours) add(CommunityPublishField.WeekdayTime)
        if (weekendHours != from.weekendHours) add(CommunityPublishField.WeekendTime)
        if (targetAreaId != from.targetAreaId) {
            add(CommunityPublishField.TargetArea)
            add(CommunityPublishField.TargetServer)
        }
        if (targetGroupId != from.targetGroupId) add(CommunityPublishField.TargetServer)
        if (styleIds != from.styleIds) add(CommunityPublishField.Styles)
        if (contactInfo != from.contactInfo) add(CommunityPublishField.ContactInfo)
        if (dueDays != from.dueDays) add(CommunityPublishField.DueDays)
        if (sharesToDynamics != from.sharesToDynamics || visibility != from.visibility) {
            add(CommunityPublishField.Sharing)
        }
    }
}

data class CommunityRecruitmentCreateDraft(
    val title: String,
    val targetAreaId: Int,
    val targetGroupId: Int,
    val contactInfo: String,
    val detailHtml: String,
    val content: Content,
    val dueDays: Int = 3,
    val listsImmediately: Boolean = true,
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
) {
    val kind: CommunityPublishKind
        get() = when (content) {
            is Content.Beginner -> CommunityPublishKind.Beginner
            is Content.Other -> CommunityPublishKind.Other
        }

    sealed interface Content {
        data class Beginner(
            val identity: BeginnerRecruitmentIdentity,
            val weekdayTime: String,
            val weekendTime: String,
            val styleIds: List<String>,
        ) : Content

        data class Other(
            val categoryId: String,
            val coverUrl: String? = null,
        ) : Content
    }
}

class CommunityRecruitmentPublishRejected(
    val field: CommunityPublishField?,
    message: String,
) : Exception(message)

class CommunityRecruitmentPublishUnconfirmedException(
    message: String = "Recruitment creation outcome unconfirmed",
) : IllegalStateException(message)

// MARK: - Guild Recruitment Publishing

object GuildRecruitmentPublishLimits {
    const val Address: Int = 15
    const val ContactInfo: Int = 30
    const val CustomLabel: Int = 7
    const val Labels: Int = 5
    const val FootImages: Int = 3
    val RecruitCountRange: IntRange = 1..999
}

enum class GuildPublishField {
    WeekdayTime,
    WeekendTime,
    RecruitCount,
    Address,
    Labels,
    Detail,
    Cover,
    FootImages,
    ContactInfo,
    DueDays,
    Sharing,
    ;

    companion object {
        fun fromServer(value: String): GuildPublishField? = when (value) {
            "weekday_time" -> WeekdayTime
            "weekend_time" -> WeekendTime
            "target_recruit_num" -> RecruitCount
            "guild_address" -> Address
            "label", "custom_label" -> Labels
            "detail" -> Detail
            "cover_pic" -> Cover
            "foot_pic" -> FootImages
            "contact_info" -> ContactInfo
            "due_day" -> DueDays
            "is_share", "scope" -> Sharing
            else -> null
        }
    }
}

enum class RecruitmentCustomLabelAddResult {
    Added,
    Empty,
    TooLong,
    Duplicate,
    Full,
}

object RecruitmentCustomLabels {
    fun add(
        text: String,
        existing: List<String>,
        otherCount: Int,
        limit: Int,
        maxLength: Int,
    ): Pair<List<String>, RecruitmentCustomLabelAddResult> {
        val label = text.replace(",", "").replace("，", "").trim()
        if (label.isEmpty()) return existing to RecruitmentCustomLabelAddResult.Empty
        if (label.length > maxLength) return existing to RecruitmentCustomLabelAddResult.TooLong
        if (label in existing) return existing to RecruitmentCustomLabelAddResult.Duplicate
        if (existing.size + otherCount >= limit) return existing to RecruitmentCustomLabelAddResult.Full
        return (existing + label) to RecruitmentCustomLabelAddResult.Added
    }

    fun parse(text: String?): List<String> =
        (text ?: "").split(',').map(String::trim).filter(String::isNotEmpty)
}

data class GuildRecruitmentPublishForm(
    val weekdayHours: BeginnerActiveHours = BeginnerActiveHours(),
    val weekendHours: BeginnerActiveHours = BeginnerActiveHours(),
    val recruitCount: Int = 1,
    val address: String = "",
    val labelIds: List<String> = emptyList(),
    val customLabels: List<String> = emptyList(),
    val contactInfo: String = "",
    val dueDays: Int = 3,
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
) {
    val labelCount: Int get() = labelIds.size + customLabels.size

    val hasContent: Boolean
        get() = !weekdayHours.isEmpty || !weekendHours.isEmpty || recruitCount != 1 ||
            address.isNotBlank() || labelIds.isNotEmpty() || customLabels.isNotEmpty() ||
            contactInfo.isNotBlank()

    fun toggleLabel(id: String): GuildRecruitmentPublishForm =
        if (id in labelIds) {
            copy(labelIds = labelIds - id)
        } else if (labelCount < GuildRecruitmentPublishLimits.Labels) {
            copy(labelIds = labelIds + id)
        } else {
            this
        }

    fun addCustomLabel(text: String): Pair<GuildRecruitmentPublishForm, RecruitmentCustomLabelAddResult> {
        val (next, result) = RecruitmentCustomLabels.add(
            text = text,
            existing = customLabels,
            otherCount = labelIds.size,
            limit = GuildRecruitmentPublishLimits.Labels,
            maxLength = GuildRecruitmentPublishLimits.CustomLabel,
        )
        return copy(customLabels = next) to result
    }

    fun removeCustomLabel(text: String): GuildRecruitmentPublishForm =
        copy(customLabels = customLabels - text)

    fun reconcile(labels: List<CommunityRecruitmentFilterOption>): GuildRecruitmentPublishForm {
        val known = labels.mapTo(hashSetOf()) { it.id }
        return copy(labelIds = labelIds.filter { it in known }.distinct())
    }

    fun issues(): Map<GuildPublishField, DutyPublishIssue> = buildMap {
        if (!weekdayHours.isComplete) put(GuildPublishField.WeekdayTime, DutyPublishIssue.Required)
        if (!weekendHours.isComplete) put(GuildPublishField.WeekendTime, DutyPublishIssue.Required)
        if (recruitCount !in GuildRecruitmentPublishLimits.RecruitCountRange) {
            put(GuildPublishField.RecruitCount, DutyPublishIssue.Required)
        }
        if (address.length > GuildRecruitmentPublishLimits.Address) {
            put(GuildPublishField.Address, DutyPublishIssue.TooLong)
        }
        if (labelCount == 0) {
            put(GuildPublishField.Labels, DutyPublishIssue.Required)
        } else if (labelCount > GuildRecruitmentPublishLimits.Labels) {
            put(GuildPublishField.Labels, DutyPublishIssue.TooMany)
        } else if (customLabels.any { it.length > GuildRecruitmentPublishLimits.CustomLabel }) {
            put(GuildPublishField.Labels, DutyPublishIssue.TooLong)
        }
        val trimmedContact = contactInfo.trim()
        if (trimmedContact.isEmpty()) {
            put(GuildPublishField.ContactInfo, DutyPublishIssue.Required)
        } else if (trimmedContact.length > GuildRecruitmentPublishLimits.ContactInfo) {
            put(GuildPublishField.ContactInfo, DutyPublishIssue.TooLong)
        }
        if (dueDays !in listOf(3, 7, 15)) put(GuildPublishField.DueDays, DutyPublishIssue.Required)
    }

    fun submission(
        detailHtml: String,
        coverUrl: String?,
        footImageUrls: List<String> = emptyList(),
        listsImmediately: Boolean = true,
    ): GuildRecruitmentSubmission? {
        if (issues().isNotEmpty()) return null
        val trimmedCover = coverUrl?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val weekday = weekdayHours.formValue ?: return null
        val weekend = weekendHours.formValue ?: return null
        return GuildRecruitmentSubmission(
            weekdayTime = weekday,
            weekendTime = weekend,
            address = address.trim(),
            coverUrl = trimmedCover,
            footImageUrls = footImageUrls.take(GuildRecruitmentPublishLimits.FootImages),
            contactInfo = contactInfo.trim(),
            detailHtml = detailHtml,
            labelIds = labelIds,
            customLabels = customLabels,
            recruitCount = recruitCount,
            dueDays = dueDays,
            listsImmediately = listsImmediately,
            sharesToDynamics = sharesToDynamics,
            visibility = visibility,
        )
    }

    fun changedFields(from: GuildRecruitmentPublishForm): Set<GuildPublishField> = buildSet {
        if (weekdayHours != from.weekdayHours) add(GuildPublishField.WeekdayTime)
        if (weekendHours != from.weekendHours) add(GuildPublishField.WeekendTime)
        if (recruitCount != from.recruitCount) add(GuildPublishField.RecruitCount)
        if (address != from.address) add(GuildPublishField.Address)
        if (labelIds != from.labelIds || customLabels != from.customLabels) add(GuildPublishField.Labels)
        if (contactInfo != from.contactInfo) add(GuildPublishField.ContactInfo)
        if (dueDays != from.dueDays) add(GuildPublishField.DueDays)
        if (sharesToDynamics != from.sharesToDynamics || visibility != from.visibility) {
            add(GuildPublishField.Sharing)
        }
    }
}

data class GuildRecruitmentSubmission(
    val weekdayTime: String,
    val weekendTime: String,
    val address: String,
    val coverUrl: String,
    val footImageUrls: List<String>,
    val contactInfo: String,
    val detailHtml: String,
    val labelIds: List<String>,
    val customLabels: List<String>,
    val recruitCount: Int,
    val dueDays: Int = 3,
    val listsImmediately: Boolean = true,
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
)

data class GuildRecruitmentInfo(
    val id: String,
    val name: String,
    val tag: String? = null,
    val location: String? = null,
    val activeMemberCount: String? = null,
) {
    val displayName: String
        get() = if (tag.isNullOrEmpty()) name else "$name <$tag>"
}

sealed interface GuildMembership {
    data object NoGuild : GuildMembership
    data class Member(val guild: GuildRecruitmentInfo) : GuildMembership
    data class Leader(val guild: GuildRecruitmentInfo) : GuildMembership
}

sealed interface GuildRecruitmentEligibility {
    data object NoGuild : GuildRecruitmentEligibility
    data class NotLeader(val guild: GuildRecruitmentInfo) : GuildRecruitmentEligibility
    data class Eligible(
        val guild: GuildRecruitmentInfo,
        val labels: List<CommunityRecruitmentFilterOption>,
        val existing: GuildRecruitmentEditSeed?,
    ) : GuildRecruitmentEligibility
}

class GuildRecruitmentPublishRejected(
    val field: GuildPublishField?,
    message: String,
) : Exception(message)

// MARK: - RolePlay Recruitment Publishing

object RolePlayRecruitmentPublishLimits {
    const val Name: Int = 20
    const val Address: Int = 20
    const val OpenTime: Int = 20
    const val Profile: Int = 500
    const val CustomLabel: Int = 7
    const val Labels: Int = 4
    const val FootImages: Int = 3
    const val MobileCoverPixelSize: Int = 256
    const val MaximumImageByteCount: Int = 2 * 1_024 * 1_024
}

enum class RolePlayPublishField {
    Cover,
    Name,
    Area,
    Server,
    Address,
    OpenTime,
    FoundedDate,
    Types,
    Labels,
    Profile,
    Detail,
    FootImages,
    Sharing,
    ;

    companion object {
        fun fromServer(value: String): RolePlayPublishField? = when (value) {
            "rp_name" -> Name
            "rp_area_id" -> Area
            "rp_group_id" -> Server
            "address" -> Address
            "cover_pic", "cover_h5_pic" -> Cover
            "open_time" -> OpenTime
            "rp_type" -> Types
            "create_time" -> FoundedDate
            "custom_label" -> Labels
            "profile" -> Profile
            "detail" -> Detail
            "foot_pic" -> FootImages
            "is_share", "scope" -> Sharing
            else -> null
        }
    }
}

data class RecruitmentCalendarDay(
    val year: Int,
    val month: Int,
    val day: Int,
) {
    init {
        require(month in 1..12) { "Invalid month: $month" }
        require(day in 1..31) { "Invalid day: $day" }
    }

    val formValue: String
        get() = "%04d-%02d-%02d".format(year, month, day)

    companion object {
        fun fromInstant(instant: Instant, zoneId: ZoneId = ZoneId.of("Asia/Shanghai")): RecruitmentCalendarDay {
            val date = instant.atZone(zoneId).toLocalDate()
            return RecruitmentCalendarDay(date.year, date.monthValue, date.dayOfMonth)
        }

        fun parse(formValue: String?): RecruitmentCalendarDay? {
            val text = formValue?.trim()?.takeIf { it.length >= 10 } ?: return null
            val parts = text.substring(0, 10).split('-')
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            if (m !in 1..12 || d !in 1..31) return null
            return RecruitmentCalendarDay(y, m, d)
        }
    }
}

data class RolePlayRecruitmentPublishForm(
    val name: String = "",
    val areaId: Int? = null,
    val serverId: Int? = null,
    val address: String = "",
    val openTime: String = "",
    val foundedDate: RecruitmentCalendarDay? = null,
    val typeRawValues: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val profile: String = "",
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
) {
    val hasContent: Boolean
        get() = name.isNotBlank() || address.isNotBlank() || openTime.isNotBlank() ||
            profile.isNotBlank() || areaId != null || foundedDate != null ||
            typeRawValues.isNotEmpty() || labels.isNotEmpty()

    fun selectArea(id: Int?): RolePlayRecruitmentPublishForm =
        if (id == areaId) this else copy(areaId = id, serverId = null)

    fun toggleType(rawValue: String): RolePlayRecruitmentPublishForm =
        if (rawValue in typeRawValues) copy(typeRawValues = typeRawValues - rawValue)
        else copy(typeRawValues = typeRawValues + rawValue)

    fun addLabel(text: String): Pair<RolePlayRecruitmentPublishForm, RecruitmentCustomLabelAddResult> {
        val (next, result) = RecruitmentCustomLabels.add(
            text = text,
            existing = labels,
            otherCount = 0,
            limit = RolePlayRecruitmentPublishLimits.Labels,
            maxLength = RolePlayRecruitmentPublishLimits.CustomLabel,
        )
        return copy(labels = next) to result
    }

    fun removeLabel(text: String): RolePlayRecruitmentPublishForm =
        copy(labels = labels - text)

    fun reconcile(areas: List<CommunityRecruitmentArea>): RolePlayRecruitmentPublishForm {
        val currentAreaId = areaId ?: return this
        val area = areas.firstOrNull { it.id.toIntOrNull() == currentAreaId }
            ?: return copy(areaId = null, serverId = null)
        val nextServer = serverId?.takeIf { sid -> area.servers.any { it.id.toIntOrNull() == sid } }
        return copy(serverId = nextServer)
    }

    fun issues(): Map<RolePlayPublishField, DutyPublishIssue> = buildMap {
        fun check(field: RolePlayPublishField, text: String, limit: Int) {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) put(field, DutyPublishIssue.Required)
            else if (trimmed.length > limit) put(field, DutyPublishIssue.TooLong)
        }
        check(RolePlayPublishField.Name, name, RolePlayRecruitmentPublishLimits.Name)
        if ((areaId ?: 0) <= 0) put(RolePlayPublishField.Area, DutyPublishIssue.Required)
        if ((serverId ?: 0) <= 0) put(RolePlayPublishField.Server, DutyPublishIssue.Required)
        check(RolePlayPublishField.Address, address, RolePlayRecruitmentPublishLimits.Address)
        check(RolePlayPublishField.OpenTime, openTime, RolePlayRecruitmentPublishLimits.OpenTime)
        if (foundedDate == null) put(RolePlayPublishField.FoundedDate, DutyPublishIssue.Required)
        if (typeRawValues.isEmpty()) put(RolePlayPublishField.Types, DutyPublishIssue.Required)
        if (labels.isEmpty()) put(RolePlayPublishField.Labels, DutyPublishIssue.Required)
        else if (labels.size > RolePlayRecruitmentPublishLimits.Labels) {
            put(RolePlayPublishField.Labels, DutyPublishIssue.TooMany)
        } else if (labels.any { it.length > RolePlayRecruitmentPublishLimits.CustomLabel }) {
            put(RolePlayPublishField.Labels, DutyPublishIssue.TooLong)
        }
        check(RolePlayPublishField.Profile, profile, RolePlayRecruitmentPublishLimits.Profile)
    }

    fun submission(
        detailHtml: String,
        coverUrl: String?,
        mobileCoverUrl: String? = null,
        footImageUrls: List<String> = emptyList(),
        listsImmediately: Boolean = true,
    ): RolePlayRecruitmentSubmission? {
        if (issues().isNotEmpty()) return null
        val resolvedAreaId = areaId?.takeIf { it > 0 } ?: return null
        val resolvedServerId = serverId?.takeIf { it > 0 } ?: return null
        val resolvedFounded = foundedDate ?: return null
        val resolvedCover = coverUrl?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val orderedTypes = RolePlayRecruitmentType.entries.map { it.wireValue }.filter { it in typeRawValues }
        return RolePlayRecruitmentSubmission(
            name = name.trim(),
            areaId = resolvedAreaId,
            serverId = resolvedServerId,
            address = address.trim(),
            coverUrl = resolvedCover,
            mobileCoverUrl = mobileCoverUrl?.trim()?.takeIf(String::isNotEmpty),
            openTime = openTime.trim(),
            typeRawValues = orderedTypes,
            foundedDate = resolvedFounded,
            detailHtml = detailHtml,
            labels = labels,
            profile = profile.trim(),
            footImageUrls = footImageUrls.take(RolePlayRecruitmentPublishLimits.FootImages),
            listsImmediately = listsImmediately,
            sharesToDynamics = sharesToDynamics,
            visibility = visibility,
        )
    }

    fun changedFields(from: RolePlayRecruitmentPublishForm): Set<RolePlayPublishField> = buildSet {
        if (name != from.name) add(RolePlayPublishField.Name)
        if (areaId != from.areaId) {
            add(RolePlayPublishField.Area)
            add(RolePlayPublishField.Server)
        }
        if (serverId != from.serverId) add(RolePlayPublishField.Server)
        if (address != from.address) add(RolePlayPublishField.Address)
        if (openTime != from.openTime) add(RolePlayPublishField.OpenTime)
        if (foundedDate != from.foundedDate) add(RolePlayPublishField.FoundedDate)
        if (typeRawValues != from.typeRawValues) add(RolePlayPublishField.Types)
        if (labels != from.labels) add(RolePlayPublishField.Labels)
        if (profile != from.profile) add(RolePlayPublishField.Profile)
        if (sharesToDynamics != from.sharesToDynamics || visibility != from.visibility) {
            add(RolePlayPublishField.Sharing)
        }
    }
}

data class RolePlayRecruitmentSubmission(
    val name: String,
    val areaId: Int,
    val serverId: Int,
    val address: String,
    val coverUrl: String,
    val mobileCoverUrl: String? = null,
    val openTime: String,
    val typeRawValues: List<String>,
    val foundedDate: RecruitmentCalendarDay,
    val detailHtml: String,
    val labels: List<String>,
    val profile: String,
    val footImageUrls: List<String>,
    val listsImmediately: Boolean = true,
    val sharesToDynamics: Boolean = false,
    val visibility: DutyPublishVisibility = DutyPublishVisibility.Everyone,
)

class RolePlayRecruitmentPublishRejected(
    val field: RolePlayPublishField?,
    message: String,
) : Exception(message)

// MARK: - Recruitment Image Upload

enum class RecruitmentImageCategory {
    Beginner,
    Other,
    Guild,
    RolePlay,
}

class RecruitmentImageUploadInput(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is RecruitmentImageUploadInput &&
            mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String =
        "RecruitmentImageUploadInput(mimeType=$mimeType, size=${bytes.size})"
}

sealed class RecruitmentImageUploadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class EmptyImage :
        RecruitmentImageUploadException("Recruitment image payload must not be empty")

    class ImageTooLarge(val actualBytes: Int, val maxBytes: Int) :
        RecruitmentImageUploadException(
            "Recruitment image exceeds maximum size of $maxBytes bytes (actual $actualBytes)",
        )

    class UnsupportedMimeType(val mimeType: String) :
        RecruitmentImageUploadException("Unsupported recruitment image MIME type: $mimeType")

    class AuthenticationRequired(cause: Throwable? = null) :
        RecruitmentImageUploadException("Rising Stones authentication is required", cause)

    class IdentityConflict(
        val code: Int,
        val serverMessage: String? = null,
        cause: Throwable? = null,
    ) : RecruitmentImageUploadException(
        serverMessage ?: "Rising Stones session conflict (code $code)",
        cause,
    )

    class Rejected(
        val code: Int?,
        val serverMessage: String?,
    ) : RecruitmentImageUploadException(
        serverMessage?.takeIf(String::isNotBlank) ?: "Recruitment image upload rejected (code $code)",
    )

    class UploadFailed(cause: Throwable? = null) :
        RecruitmentImageUploadException("Recruitment image upload failed", cause)
}

interface RecruitmentImageUploadService {
    suspend fun uploadImage(
        input: RecruitmentImageUploadInput,
        category: RecruitmentImageCategory,
    ): String
}
