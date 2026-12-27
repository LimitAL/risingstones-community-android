package top.cxmeow.risingstones.feature.recruitment.domain

enum class RecruitmentDraftKind(val keyPrefix: String) {
    Duty("duty"),
    Beginner("beginner"),
    Guild("guild"),
    Other("other"),
    RolePlay("rolePlay"),
    ;

    fun storageKey(identityScope: String): String = "$keyPrefix|$identityScope"
}

sealed interface RecruitmentDraft {
    val kind: RecruitmentDraftKind
    val isEmpty: Boolean
}

data class DutyRecruitmentDraft(
    val form: DutyRecruitmentPublishForm = DutyRecruitmentPublishForm(),
) : RecruitmentDraft {
    override val kind: RecruitmentDraftKind get() = RecruitmentDraftKind.Duty
    override val isEmpty: Boolean get() = !form.hasContent
}

data class CommunityRecruitmentPublishDraft(
    val form: CommunityRecruitmentPublishForm,
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val pendingImageCount: Int = 0,
) : RecruitmentDraft {
    override val kind: RecruitmentDraftKind
        get() = when (form.kind) {
            CommunityPublishKind.Beginner -> RecruitmentDraftKind.Beginner
            CommunityPublishKind.Other -> RecruitmentDraftKind.Other
        }

    override val isEmpty: Boolean
        get() = !form.hasContent && detailHtml.isBlank() && documentJson.isNullOrBlank() &&
            coverUrl == null && !isCoverPending && pendingImageCount == 0
}

data class GuildRecruitmentPublishDraft(
    val form: GuildRecruitmentPublishForm = GuildRecruitmentPublishForm(),
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val footImageUrls: List<String> = emptyList(),
    val pendingFootImageCount: Int = 0,
    val pendingImageCount: Int = 0,
) : RecruitmentDraft {
    override val kind: RecruitmentDraftKind get() = RecruitmentDraftKind.Guild

    override val isEmpty: Boolean
        get() = !form.hasContent && detailHtml.isBlank() && documentJson.isNullOrBlank() &&
            coverUrl == null && !isCoverPending && footImageUrls.isEmpty() &&
            pendingFootImageCount == 0 && pendingImageCount == 0
}

data class RolePlayRecruitmentPublishDraft(
    val form: RolePlayRecruitmentPublishForm = RolePlayRecruitmentPublishForm(),
    val detailHtml: String = "",
    val documentJson: String? = null,
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val mobileCoverUrl: String? = null,
    val mobileCoverIsCustom: Boolean = false,
    val footImageUrls: List<String> = emptyList(),
    val pendingFootImageCount: Int = 0,
    val pendingImageCount: Int = 0,
) : RecruitmentDraft {
    override val kind: RecruitmentDraftKind get() = RecruitmentDraftKind.RolePlay

    override val isEmpty: Boolean
        get() = !form.hasContent && detailHtml.isBlank() && documentJson.isNullOrBlank() &&
            coverUrl == null && !isCoverPending && mobileCoverUrl == null &&
            !mobileCoverIsCustom && footImageUrls.isEmpty() &&
            pendingFootImageCount == 0 && pendingImageCount == 0
}

class RecruitmentDraftUnreadableException(
    message: String = "Saved recruitment draft could not be decoded",
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

interface RecruitmentDraftCodec {
    fun encode(draft: RecruitmentDraft): String
    fun decode(kind: RecruitmentDraftKind, encoded: String): RecruitmentDraft
}

interface RecruitmentDraftStore {
    suspend fun load(kind: RecruitmentDraftKind, identityScope: String): RecruitmentDraft?
    suspend fun save(draft: RecruitmentDraft, identityScope: String)
    suspend fun delete(kind: RecruitmentDraftKind, identityScope: String)
}
