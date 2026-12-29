package top.cxmeow.risingstones.feature.forum.domain

/**
 * Optional contract for querying a user's published topics/guides and the signed-in user's
 * starred topics/guides; existing [OfficialForumService] implementations keep ABI compatibility.
 */
interface OfficialForumUserPostsService {
    suspend fun fetchUserPosts(
        uuid: String,
        kind: OfficialForumContentKind,
        page: Int = 1,
        limit: Int = 10,
    ): OfficialForumPage<OfficialForumPostSummary>

    suspend fun fetchStarredPosts(
        kind: OfficialForumContentKind,
        page: Int = 1,
        limit: Int = 10,
    ): OfficialForumPage<OfficialForumPostSummary>
}
