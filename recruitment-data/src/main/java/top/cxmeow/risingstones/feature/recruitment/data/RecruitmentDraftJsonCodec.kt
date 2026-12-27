package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerActiveHours
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishVisibility
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyTeamComposition
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentCalendarDay
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftCodec
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftKind
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftStore
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftUnreadableException
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishForm

class RecruitmentDraftJsonCodec(
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) : RecruitmentDraftCodec {

    override fun encode(draft: RecruitmentDraft): String = when (draft) {
        is DutyRecruitmentDraft -> json.encodeToString(draft.form.toDto())
        is CommunityRecruitmentPublishDraft -> json.encodeToString(draft.toDto())
        is GuildRecruitmentPublishDraft -> json.encodeToString(draft.toDto())
        is RolePlayRecruitmentPublishDraft -> json.encodeToString(draft.toDto())
    }

    override fun decode(kind: RecruitmentDraftKind, encoded: String): RecruitmentDraft = try {
        when (kind) {
            RecruitmentDraftKind.Duty ->
                DutyRecruitmentDraft(json.decodeFromString<DutyDraftDto>(encoded).toDomain())
            RecruitmentDraftKind.Beginner ->
                json.decodeFromString<CommunityDraftDto>(encoded).toDomain(CommunityPublishKind.Beginner)
            RecruitmentDraftKind.Other ->
                json.decodeFromString<CommunityDraftDto>(encoded).toDomain(CommunityPublishKind.Other)
            RecruitmentDraftKind.Guild ->
                json.decodeFromString<GuildDraftDto>(encoded).toDomain()
            RecruitmentDraftKind.RolePlay ->
                json.decodeFromString<RolePlayDraftDto>(encoded).toDomain()
        }
    } catch (error: SerializationException) {
        throw RecruitmentDraftUnreadableException(cause = error)
    } catch (error: IllegalArgumentException) {
        throw RecruitmentDraftUnreadableException(cause = error)
    }
}

class KeyValueRecruitmentDraftStore(
    private val readValue: suspend (key: String) -> String?,
    private val writeValue: suspend (key: String, value: String?) -> Unit,
    private val codec: RecruitmentDraftCodec = RecruitmentDraftJsonCodec(),
) : RecruitmentDraftStore {
    override suspend fun load(kind: RecruitmentDraftKind, identityScope: String): RecruitmentDraft? {
        val raw = readValue(kind.storageKey(identityScope)) ?: return null
        return codec.decode(kind, raw)
    }

    override suspend fun save(draft: RecruitmentDraft, identityScope: String) {
        val key = draft.kind.storageKey(identityScope)
        if (draft.isEmpty) {
            writeValue(key, null)
            return
        }
        writeValue(key, codec.encode(draft))
    }

    override suspend fun delete(kind: RecruitmentDraftKind, identityScope: String) {
        writeValue(kind.storageKey(identityScope), null)
    }
}

class InMemoryRecruitmentDraftStore(
    private val codec: RecruitmentDraftCodec = RecruitmentDraftJsonCodec(),
) : RecruitmentDraftStore {
    private val mutex = Mutex()
    private val entries = mutableMapOf<String, String>()

    override suspend fun load(kind: RecruitmentDraftKind, identityScope: String): RecruitmentDraft? {
        val raw = mutex.withLock { entries[kind.storageKey(identityScope)] } ?: return null
        return codec.decode(kind, raw)
    }

    override suspend fun save(draft: RecruitmentDraft, identityScope: String) {
        val key = draft.kind.storageKey(identityScope)
        if (draft.isEmpty) {
            mutex.withLock { entries.remove(key) }
            return
        }
        val encoded = codec.encode(draft)
        mutex.withLock { entries[key] = encoded }
    }

    override suspend fun delete(kind: RecruitmentDraftKind, identityScope: String) {
        mutex.withLock { entries.remove(kind.storageKey(identityScope)) }
    }
}

@Serializable
private data class DutyDraftDto(
    val dutyType: String = "绝境战",
    val dutyName: String = "",
    val customDutyName: String = "",
    val targetAreaId: Int? = null,
    val customComposition: String = DutyTeamComposition.FullParty.wireValue,
    val occupiedJobs: Map<String, String> = emptyMap(),
    val neededJobIds: List<String> = emptyList(),
    val labelIds: List<String> = emptyList(),
    val customLabels: List<String> = emptyList(),
    val texts: Map<String, String> = emptyMap(),
    val dueDays: Int = 3,
    val sharesToDynamics: Boolean = false,
    val visibility: String = DutyPublishVisibility.Everyone.wireValue,
)

@Serializable
private data class ActiveHoursDto(
    val startHour: Int? = null,
    val endHour: Int? = null,
)

@Serializable
private data class CommunityDraftDto(
    val kind: String = CommunityPublishKind.Beginner.name,
    val title: String = "",
    val targetAreaId: Int? = null,
    val targetGroupId: Int = 0,
    val contactInfo: String = "",
    val dueDays: Int = 3,
    val sharesToDynamics: Boolean = false,
    val visibility: String = DutyPublishVisibility.Everyone.wireValue,
    val identity: Int? = null,
    val weekdayHours: ActiveHoursDto = ActiveHoursDto(),
    val weekendHours: ActiveHoursDto = ActiveHoursDto(),
    val styleIds: List<String> = emptyList(),
    val categoryId: String? = null,
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val pendingImageCount: Int = 0,
)

@Serializable
private data class GuildDraftDto(
    val weekdayHours: ActiveHoursDto = ActiveHoursDto(),
    val weekendHours: ActiveHoursDto = ActiveHoursDto(),
    val recruitCount: Int = 1,
    val address: String = "",
    val labelIds: List<String> = emptyList(),
    val customLabels: List<String> = emptyList(),
    val contactInfo: String = "",
    val dueDays: Int = 3,
    val sharesToDynamics: Boolean = false,
    val visibility: String = DutyPublishVisibility.Everyone.wireValue,
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val footImageUrls: List<String> = emptyList(),
    val pendingFootImageCount: Int = 0,
    val pendingImageCount: Int = 0,
)

@Serializable
private data class CalendarDayDto(
    val year: Int,
    val month: Int,
    val day: Int,
)

@Serializable
private data class RolePlayDraftDto(
    val name: String = "",
    val areaId: Int? = null,
    val serverId: Int? = null,
    val address: String = "",
    val openTime: String = "",
    val foundedDate: CalendarDayDto? = null,
    val typeRawValues: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val profile: String = "",
    val sharesToDynamics: Boolean = false,
    val visibility: String = DutyPublishVisibility.Everyone.wireValue,
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val mobileCoverUrl: String? = null,
    val mobileCoverIsCustom: Boolean = false,
    val footImageUrls: List<String> = emptyList(),
    val pendingFootImageCount: Int = 0,
    val pendingImageCount: Int = 0,
)

private fun DutyRecruitmentPublishForm.toDto() = DutyDraftDto(
    dutyType = dutyType,
    dutyName = dutyName,
    customDutyName = customDutyName,
    targetAreaId = targetAreaId,
    customComposition = customComposition.wireValue,
    occupiedJobs = occupiedJobs,
    neededJobIds = neededJobIds,
    labelIds = labelIds,
    customLabels = customLabels,
    texts = texts.mapKeys { it.key.name },
    dueDays = dueDays,
    sharesToDynamics = sharesToDynamics,
    visibility = visibility.wireValue,
)

private fun DutyDraftDto.toDomain() = DutyRecruitmentPublishForm(
    dutyType = dutyType,
    dutyName = dutyName,
    customDutyName = customDutyName,
    targetAreaId = targetAreaId,
    customComposition = DutyTeamComposition.entries.firstOrNull { it.wireValue == customComposition }
        ?: DutyTeamComposition.FullParty,
    occupiedJobs = occupiedJobs,
    neededJobIds = neededJobIds,
    labelIds = labelIds,
    customLabels = customLabels,
    texts = texts.mapNotNull { (key, value) ->
        DutyPublishField.entries.firstOrNull { it.name == key }?.let { it to value }
    }.toMap(),
    dueDays = dueDays,
    sharesToDynamics = sharesToDynamics,
    visibility = DutyPublishVisibility.fromWireValue(visibility) ?: DutyPublishVisibility.Everyone,
)

private fun BeginnerActiveHours.toDto() = ActiveHoursDto(startHour, endHour)
private fun ActiveHoursDto.toDomain() = BeginnerActiveHours(startHour, endHour)

private fun CommunityRecruitmentPublishDraft.toDto() = CommunityDraftDto(
    kind = form.kind.name,
    title = form.title,
    targetAreaId = form.targetAreaId,
    targetGroupId = form.targetGroupId,
    contactInfo = form.contactInfo,
    dueDays = form.dueDays,
    sharesToDynamics = form.sharesToDynamics,
    visibility = form.visibility.wireValue,
    identity = form.identity?.wireValue,
    weekdayHours = form.weekdayHours.toDto(),
    weekendHours = form.weekendHours.toDto(),
    styleIds = form.styleIds,
    categoryId = form.categoryId,
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    pendingImageCount = pendingImageCount,
)

private fun CommunityDraftDto.toDomain(forcedKind: CommunityPublishKind) = CommunityRecruitmentPublishDraft(
    form = CommunityRecruitmentPublishForm(
        kind = forcedKind,
        title = title,
        targetAreaId = targetAreaId,
        targetGroupId = targetGroupId,
        contactInfo = contactInfo,
        dueDays = dueDays,
        sharesToDynamics = sharesToDynamics,
        visibility = DutyPublishVisibility.fromWireValue(visibility) ?: DutyPublishVisibility.Everyone,
        identity = identity?.let { raw -> BeginnerRecruitmentIdentity.entries.firstOrNull { it.wireValue == raw } },
        weekdayHours = weekdayHours.toDomain(),
        weekendHours = weekendHours.toDomain(),
        styleIds = styleIds,
        categoryId = categoryId,
    ),
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    pendingImageCount = pendingImageCount,
)

private fun GuildRecruitmentPublishDraft.toDto() = GuildDraftDto(
    weekdayHours = form.weekdayHours.toDto(),
    weekendHours = form.weekendHours.toDto(),
    recruitCount = form.recruitCount,
    address = form.address,
    labelIds = form.labelIds,
    customLabels = form.customLabels,
    contactInfo = form.contactInfo,
    dueDays = form.dueDays,
    sharesToDynamics = form.sharesToDynamics,
    visibility = form.visibility.wireValue,
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    footImageUrls = footImageUrls,
    pendingFootImageCount = pendingFootImageCount,
    pendingImageCount = pendingImageCount,
)

private fun GuildDraftDto.toDomain() = GuildRecruitmentPublishDraft(
    form = GuildRecruitmentPublishForm(
        weekdayHours = weekdayHours.toDomain(),
        weekendHours = weekendHours.toDomain(),
        recruitCount = recruitCount,
        address = address,
        labelIds = labelIds,
        customLabels = customLabels,
        contactInfo = contactInfo,
        dueDays = dueDays,
        sharesToDynamics = sharesToDynamics,
        visibility = DutyPublishVisibility.fromWireValue(visibility) ?: DutyPublishVisibility.Everyone,
    ),
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    footImageUrls = footImageUrls,
    pendingFootImageCount = pendingFootImageCount,
    pendingImageCount = pendingImageCount,
)

private fun RolePlayRecruitmentPublishDraft.toDto() = RolePlayDraftDto(
    name = form.name,
    areaId = form.areaId,
    serverId = form.serverId,
    address = form.address,
    openTime = form.openTime,
    foundedDate = form.foundedDate?.let { CalendarDayDto(it.year, it.month, it.day) },
    typeRawValues = form.typeRawValues,
    labels = form.labels,
    profile = form.profile,
    sharesToDynamics = form.sharesToDynamics,
    visibility = form.visibility.wireValue,
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    mobileCoverUrl = mobileCoverUrl,
    mobileCoverIsCustom = mobileCoverIsCustom,
    footImageUrls = footImageUrls,
    pendingFootImageCount = pendingFootImageCount,
    pendingImageCount = pendingImageCount,
)

private fun RolePlayDraftDto.toDomain() = RolePlayRecruitmentPublishDraft(
    form = RolePlayRecruitmentPublishForm(
        name = name,
        areaId = areaId,
        serverId = serverId,
        address = address,
        openTime = openTime,
        foundedDate = foundedDate?.let { RecruitmentCalendarDay(it.year, it.month, it.day) },
        typeRawValues = typeRawValues,
        labels = labels,
        profile = profile,
        sharesToDynamics = sharesToDynamics,
        visibility = DutyPublishVisibility.fromWireValue(visibility) ?: DutyPublishVisibility.Everyone,
    ),
    detailHtml = detailHtml,
    documentJson = documentJson,
    coverUrl = coverUrl,
    isCoverPending = isCoverPending,
    mobileCoverUrl = mobileCoverUrl,
    mobileCoverIsCustom = mobileCoverIsCustom,
    footImageUrls = footImageUrls,
    pendingFootImageCount = pendingFootImageCount,
    pendingImageCount = pendingImageCount,
)
