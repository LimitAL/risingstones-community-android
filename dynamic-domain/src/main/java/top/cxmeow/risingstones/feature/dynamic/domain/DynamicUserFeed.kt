package top.cxmeow.risingstones.feature.dynamic.domain

/**
 * Optional extension interface for reading a specific user's dynamics feed
 * (`api/home/userInfo/getUserDynamic`) with full [DynamicEntry] metadata.
 */
interface DynamicUserFeedService {
    suspend fun fetchUserDynamics(
        uuid: String,
        query: DynamicListQuery = DynamicListQuery(),
    ): DynamicPage<DynamicEntry>
}
