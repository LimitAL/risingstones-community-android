package top.cxmeow.risingstones.feature.forum.domain

/** Optional authoring extension; legacy comment drafts and service implementations remain valid. */
interface OfficialForumCommentAuthoringService : OfficialForumService {
    val canReadMentionCandidates: Boolean
    suspend fun fetchMentionCandidates(): List<OfficialForumMentionCandidate>
    suspend fun submitCommentWithMentions(
        draft: OfficialForumCommentDraft,
        mentions: List<OfficialForumCommentMention>,
    ): List<Int>
}

/** Optional comment locator (`detailByCommentIdHome`). */
interface OfficialForumCommentLocatorService {
    suspend fun fetchLocatedComment(id: Int): OfficialForumLocatedComment?
}

/** Optional user search (`common/search?type=6`). */
interface OfficialForumUserSearchService {
    suspend fun searchUsers(
        keywords: String,
        page: Int = 1,
        limit: Int = 20,
    ): OfficialForumPage<OfficialForumUserSummary>
}

data class OfficialForumCommentMention(val uuid: String, val name: String) {
    val displayText: String get() = "@$name"
    val attributeValue: String get() = "$uuid#$name"

    companion object {
        fun fromAttributeValue(value: String): OfficialForumCommentMention? {
            val separatorIndex = value.indexOf('#')
            if (separatorIndex <= 0) return null
            val uuid = value.substring(0, separatorIndex)
            val name = value.substring(separatorIndex + 1)
            if (uuid.isBlank() || name.isEmpty()) return null
            return OfficialForumCommentMention(uuid, name)
        }
    }
}

object OfficialForumCommentRules {
    const val MaximumCommentLength: Int = 1000

    /** Counts UTF-16 length of trimmed text where emojis are `[emoN]` code strings. */
    fun textLength(text: String): Int = text.trim().length

    fun isWithinLengthLimit(text: String): Boolean = textLength(text) <= MaximumCommentLength
}

data class OfficialForumMentionCandidate(
    val uuid: String,
    val name: String,
    val avatarUrl: String? = null,
    val areaName: String = "",
    val groupName: String = "",
)

/** The official public comment editor configuration, verified on 2026-09-20. */
val OfficialForumCommentEmojiNumbers: IntRange = 1..46
