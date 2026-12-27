package top.cxmeow.risingstones.feature.profile.domain

/**
 * Follow relationship between the active Rising Stones identity and another user,
 * matching official `relation` semantics (`3` mutual, `2` following, `-1` self, otherwise not following).
 */
enum class RisingStonesFollowState {
    NotFollowing,
    Following,
    Mutual;

    val isFollowing: Boolean
        get() = this != NotFollowing

    fun toggled(theyFollowMe: Boolean = false): RisingStonesFollowState =
        if (isFollowing) NotFollowing else if (theyFollowMe) Mutual else Following

    companion object {
        fun fromRelation(relation: Int?): RisingStonesFollowState? = when (relation) {
            -1 -> null
            2 -> Following
            3 -> Mutual
            else -> NotFollowing
        }
    }
}

/**
 * Optional relation-mutation extension implemented by [ProfileApiService] without altering [ProfileService].
 */
interface ProfileRelationService {
    suspend fun follow(uuid: String)

    suspend fun cancelFollow(uuid: String)

    suspend fun bulkFollow(uuids: List<String>)
}
