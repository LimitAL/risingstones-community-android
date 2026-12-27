package top.cxmeow.risingstones.feature.safety.domain

/**
 * Rising Stones report content type (`from` field on `api/home/reportAppeal/report`).
 *
 * Matches the official `basic.d` enumeration (values `1..15`). Glamour (`glamour/report`)
 * and Adventure Review (`adventureReview/report`) use dedicated endpoints and drafts.
 */
enum class RisingStonesReportContentKind(val wireValue: Int) {
    Dynamic(1),
    Post(2),
    Guide(3),
    GuildPhoto(4),
    User(5),
    DynamicComment(6),
    PostComment(7),
    GuideComment(8),
    GuildPhotoComment(9),
    BeginnerRecruitment(10),
    DutyRecruitment(11),
    GuildRecruitment(12),
    RolePlayRecruitment(13),
    OtherRecruitment(14),
    RolePlayComment(15),
    ;

    val isComment: Boolean
        get() = when (this) {
            DynamicComment,
            PostComment,
            GuideComment,
            GuildPhotoComment,
            RolePlayComment -> true
            else -> false
        }

    val isRecruitment: Boolean
        get() = wireValue in BeginnerRecruitment.wireValue..OtherRecruitment.wireValue

    companion object {
        fun fromWireValue(value: Int): RisingStonesReportContentKind? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * Official report category (`getCategoryList`). Names are returned directly by the server.
 */
data class RisingStonesReportCategory(
    val id: Int,
    val name: String,
)

/**
 * Target content or user to be reported via `api/home/reportAppeal/report`.
 */
data class RisingStonesReportTarget(
    val contentId: String,
    val reportedUuid: String? = null,
    val kind: RisingStonesReportContentKind,
    val excerpt: String = "",
) {
    init {
        val normalizedContentId = contentId.trim()
        require(normalizedContentId.isNotEmpty() && normalizedContentId != "0") {
            "Report target contentId must not be blank or zero"
        }
    }

    val hasAuthor: Boolean
        get() = !reportedUuid.isNullOrBlank()

    val targetId: String
        get() = "${kind.wireValue}:${contentId.trim()}"

    companion object {
        const val EXCERPT_LIMIT: Int = 120
    }
}

/**
 * Community report draft submitted to `POST api/home/reportAppeal/report`.
 */
data class RisingStonesReportDraft(
    val target: RisingStonesReportTarget,
    val categoryId: Int,
    val note: String = "",
    val evidenceImageUrls: List<String> = emptyList(),
    val isCancelFollow: Boolean = false,
    val isShield: Boolean = false,
) {
    init {
        require(categoryId > 0) { "Report categoryId must be positive" }
        require(note.length <= NOTE_LIMIT) {
            "Report note must be at most $NOTE_LIMIT characters"
        }
        require(evidenceImageUrls.size <= EVIDENCE_IMAGE_LIMIT) {
            "Report evidence images must be at most $EVIDENCE_IMAGE_LIMIT"
        }
        require(evidenceImageUrls.all(String::isNotBlank)) {
            "Report evidence image URLs must not be blank"
        }
    }

    companion object {
        const val NOTE_LIMIT: Int = 200
        const val EVIDENCE_IMAGE_LIMIT: Int = 9
    }
}

/**
 * Glamour report draft submitted to `POST api/home/glamour/report` with fixed `from=1`.
 * Anonymous glamour submissions omit `reported_uuid` and cannot be shielded.
 */
data class RisingStonesGlamourReportDraft(
    val glamourId: String,
    val categoryId: Int,
    val reportedUuid: String? = null,
    val note: String = "",
    val evidenceImageUrls: List<String> = emptyList(),
    val isCancelFollow: Boolean = false,
    val isShield: Boolean = false,
) {
    init {
        val normalizedId = glamourId.trim()
        require(normalizedId.isNotEmpty() && normalizedId != "0") {
            "Glamour ID must not be blank or zero"
        }
        require(categoryId > 0) { "Report categoryId must be positive" }
        require(note.length <= NOTE_LIMIT) {
            "Glamour report note must be at most $NOTE_LIMIT characters"
        }
        require(evidenceImageUrls.size <= EVIDENCE_IMAGE_LIMIT) {
            "Glamour report evidence images must be at most $EVIDENCE_IMAGE_LIMIT"
        }
        require(evidenceImageUrls.all(String::isNotBlank)) {
            "Glamour report evidence image URLs must not be blank"
        }
    }

    val hasAuthor: Boolean
        get() = !reportedUuid.isNullOrBlank()

    companion object {
        const val FIXED_FROM_VALUE: Int = 1
        const val NOTE_LIMIT: Int = 200
        const val EVIDENCE_IMAGE_LIMIT: Int = 9
    }
}

/**
 * Adventure Review comment/reply report draft submitted to `POST api/home/adventureReview/report`.
 */
data class RisingStonesAdventureReviewReportDraft(
    val commentId: String,
    val categoryId: Int,
    val note: String = "",
    val evidenceImageUrls: List<String> = emptyList(),
    val isCancelFollow: Boolean = false,
    val isShield: Boolean = false,
    val hasAuthor: Boolean = true,
) {
    init {
        val normalizedId = commentId.trim()
        require(normalizedId.isNotEmpty() && normalizedId != "0") {
            "Adventure review commentId must not be blank or zero"
        }
        require(categoryId > 0) { "Report categoryId must be positive" }
        require(note.length <= NOTE_LIMIT) {
            "Adventure review report note must be at most $NOTE_LIMIT characters"
        }
        require(evidenceImageUrls.size <= EVIDENCE_IMAGE_LIMIT) {
            "Adventure review report evidence images must be at most $EVIDENCE_IMAGE_LIMIT"
        }
        require(evidenceImageUrls.all(String::isNotBlank)) {
            "Adventure review report evidence image URLs must not be blank"
        }
    }

    companion object {
        const val NOTE_LIMIT: Int = 200
        const val EVIDENCE_IMAGE_LIMIT: Int = 9
    }
}

/**
 * Appeal review status (`appeal_status` from `api/home/reportAppeal/currentPunish`).
 * `0` and `2` allow submitting an appeal, `1` is pending review, `4` is rejected.
 */
sealed interface RisingStonesPunishmentStatus {
    data object CanAppeal : RisingStonesPunishmentStatus
    data object Pending : RisingStonesPunishmentStatus
    data object Rejected : RisingStonesPunishmentStatus
    data class Unknown(val rawValue: Int?) : RisingStonesPunishmentStatus

    companion object {
        fun fromWireValue(rawValue: Int?): RisingStonesPunishmentStatus = when (rawValue) {
            0, 2 -> CanAppeal
            1 -> Pending
            4 -> Rejected
            else -> Unknown(rawValue)
        }
    }
}

/**
 * Active punishment record for the signed-in Rising Stones character (`currentPunish`).
 */
data class RisingStonesPunishment(
    val id: String,
    val beginTime: String?,
    val endTime: String?,
    val appealStatus: RisingStonesPunishmentStatus,
)

/**
 * Punishment appeal draft submitted to `POST api/home/reportAppeal/appeal`.
 * Official rules require non-blank explanation (`<= 200`) and `1..9` uploaded evidence URLs.
 */
data class RisingStonesAppealDraft(
    val id: String,
    val appealInfo: String,
    val appealPics: List<String>,
) {
    init {
        require(id.trim().isNotEmpty()) { "Punishment id must not be blank" }
        require(appealInfo.trim().isNotEmpty()) { "Appeal info must not be blank" }
        require(appealInfo.length <= INFO_LIMIT) {
            "Appeal info must be at most $INFO_LIMIT characters"
        }
        require(appealPics.isNotEmpty() && appealPics.size <= IMAGE_LIMIT) {
            "Appeal must include between 1 and $IMAGE_LIMIT evidence images"
        }
        require(appealPics.all(String::isNotBlank)) {
            "Appeal evidence image URLs must not be blank"
        }
    }

    val appealPicsCsv: String
        get() = appealPics.joinToString(",") { it.trim() }

    companion object {
        const val INFO_LIMIT: Int = 200
        const val IMAGE_LIMIT: Int = 9
    }
}

/**
 * User restriction type (`type` field on `blockUser` / `cancelBlock`).
 *
 * Shielding hides the target's content; blocking additionally stops following/interaction
 * and automatically shields the target on the server.
 */
enum class RisingStonesBlockType(val wireValue: Int) {
    Shield(1),
    Block(2),
    ;

    companion object {
        fun fromWireValue(value: Int): RisingStonesBlockType? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * User entry returned by `GET api/home/userRelation/blockList`.
 */
data class RisingStonesBlockedUserEntry(
    val uuid: String,
    val characterName: String,
    val areaName: String = "",
    val groupName: String = "",
    val avatarUrl: String? = null,
    val coverPicUrl: String? = null,
    val isShielded: Boolean,
    val isBlocked: Boolean,
) {
    val locationText: String?
        get() = listOf(areaName, groupName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(" · ")
            .takeIf(String::isNotEmpty)
}

data class RisingStonesBlockedUserPage(
    val users: List<RisingStonesBlockedUserEntry>,
    val total: Int,
    val page: Int = 1,
    val hasMore: Boolean = false,
)

/**
 * Shielded dynamic entry returned by `GET api/home/dynamic/getMyShieldDynamicList`.
 */
data class RisingStonesShieldedDynamicEntry(
    val id: Int,
    val authorUuid: String? = null,
    val characterName: String = "",
    val areaName: String = "",
    val groupName: String = "",
    val avatarUrl: String? = null,
    val html: String = "",
    val isShielded: Boolean = true,
) {
    val locationText: String?
        get() = listOf(areaName, groupName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(" · ")
            .takeIf(String::isNotEmpty)
}

data class RisingStonesShieldedDynamicPage(
    val dynamics: List<RisingStonesShieldedDynamicEntry>,
    val total: Int,
    val page: Int = 1,
    val hasMore: Boolean = false,
)

/**
 * Normalized single evidence image payload ready for COS upload under the `dynamic` channel.
 */
class RisingStonesSafetyEvidenceImage(
    val bytes: ByteArray,
    val mimeType: String,
) {
    init {
        require(bytes.isNotEmpty()) { "Evidence image payload must not be empty" }
        require(mimeType.isNotBlank()) { "Evidence image MIME type must not be blank" }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is RisingStonesSafetyEvidenceImage &&
                mimeType == other.mimeType &&
                bytes.contentEquals(other.bytes)
            )

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String =
        "RisingStonesSafetyEvidenceImage(mimeType=$mimeType, size=${bytes.size})"
}
