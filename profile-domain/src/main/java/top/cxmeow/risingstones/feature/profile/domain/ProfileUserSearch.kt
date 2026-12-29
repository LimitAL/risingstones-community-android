package top.cxmeow.risingstones.feature.profile.domain

/** Additive read projection: no change to published ProfileService/Person constructors or copy ABI. */
data class ProfileUserSearchEntry @JvmOverloads constructor(
    val uuid: String,
    val name: String,
    val areaName: String,
    val groupName: String,
    val avatarUrl: String?,
    val biography: String?,
    val followerCount: Long?,
    val relation: Int? = null,
) {
    val followState: RisingStonesFollowState?
        get() = RisingStonesFollowState.fromRelation(relation)

    /** Original 7-arg copy ABI retains [relation]. */
    fun copy(
        uuid: String,
        name: String,
        areaName: String,
        groupName: String,
        avatarUrl: String?,
        biography: String?,
        followerCount: Long?,
    ): ProfileUserSearchEntry = ProfileUserSearchEntry(
        uuid = uuid,
        name = name,
        areaName = areaName,
        groupName = groupName,
        avatarUrl = avatarUrl,
        biography = biography,
        followerCount = followerCount,
        relation = relation,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: ProfileUserSearchEntry,
            uuid: String?,
            name: String?,
            areaName: String?,
            groupName: String?,
            avatarUrl: String?,
            biography: String?,
            followerCount: Long?,
            mask: Int,
            marker: Any?,
        ): ProfileUserSearchEntry = source.copy(
            uuid = if (mask and 1 != 0) source.uuid else requireNotNull(uuid),
            name = if (mask and 2 != 0) source.name else requireNotNull(name),
            areaName = if (mask and 4 != 0) source.areaName else requireNotNull(areaName),
            groupName = if (mask and 8 != 0) source.groupName else requireNotNull(groupName),
            avatarUrl = if (mask and 16 != 0) source.avatarUrl else avatarUrl,
            biography = if (mask and 32 != 0) source.biography else biography,
            followerCount = if (mask and 64 != 0) source.followerCount else followerCount,
        )
    }
}
/** Search supplies an array, not a source total. hasMore is only the full-wire-page heuristic. */
data class ProfileUserSearchPage(val users: List<ProfileUserSearchEntry>, val page: Int, val hasMore: Boolean)
interface ProfileUserSearchService {
    suspend fun searchUsers(keywords: String, page: Int = 1, limit: Int = 20): ProfileUserSearchPage
}
