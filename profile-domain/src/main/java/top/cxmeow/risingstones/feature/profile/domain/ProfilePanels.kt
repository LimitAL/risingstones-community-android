package top.cxmeow.risingstones.feature.profile.domain

enum class ProfileRecruitmentCategory {
    Duty,
    Guild,
    Beginner,
    RolePlay,
    Other,
}

data class ProfileRecruitmentSummary(
    val id: Int,
    val category: ProfileRecruitmentCategory,
    val title: String,
    val badge: String? = null,
    val summary: String? = null,
    val authorName: String,
    val authorUuid: String? = null,
    val avatarUrl: String? = null,
    val sourceLocation: String? = null,
    val targetLocation: String? = null,
    val coverUrl: String? = null,
    val isListed: Boolean = true,
)

data class ProfileGlamourSummary(
    val id: Int,
    val title: String,
    val description: String,
    val imageUrls: List<String>,
    val authorName: String,
    val authorUuid: String? = null,
    val avatarUrl: String? = null,
    val likes: Int = 0,
    val favorites: Int = 0,
    val isLiked: Boolean = false,
    val isFavorite: Boolean = false,
    val createdAt: String? = null,
)

data class ProfileGlamourFavoriteFolder(
    val id: Int,
    val name: String,
    val isDefault: Boolean,
    val isPublic: Boolean,
    val itemCount: Int,
)

data class ProfilePanelPage<T>(
    val items: List<T>,
    val page: Int,
    val hasMore: Boolean,
    val totalCount: Int? = null,
)

/**
 * Optional extension interface for profile user-panel and favorites reads
 * (user recruitments across 5 categories, user glamour, RP favorites, and glamour favorites).
 */
interface ProfilePanelService {
    suspend fun fetchUserRecruitments(
        uuid: String,
        category: ProfileRecruitmentCategory,
        page: Int = 1,
        limit: Int = 10,
    ): ProfilePanelPage<ProfileRecruitmentSummary>

    suspend fun fetchUserGlamours(
        owner: ProfileOwner,
        page: Int = 1,
        limit: Int = 12,
        order: String = "latest",
    ): ProfilePanelPage<ProfileGlamourSummary>

    suspend fun fetchFavoriteRolePlayRecruitments(): List<ProfileRecruitmentSummary>

    suspend fun fetchFavoriteGlamourFolders(
        owner: ProfileOwner = ProfileOwner.Self,
        page: Int = 1,
        limit: Int = 20,
    ): ProfilePanelPage<ProfileGlamourFavoriteFolder>

    suspend fun fetchFavoriteGlamours(
        folderId: Int,
        page: Int = 1,
        limit: Int = 12,
    ): ProfilePanelPage<ProfileGlamourSummary>
}
