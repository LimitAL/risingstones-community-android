package top.cxmeow.risingstones.feature.glamour.domain

import java.time.Instant

enum class GlamourListSource { Community, Favorites, Profile }
enum class GlamourListOrder(val wireValue: String?) {
    Default(null), Hottest("hottest"), Latest("latest"),
}

enum class GlamourGenderFilter(val id: Int) {
    Male(1),
    Female(2),
    ;

    companion object {
        fun fromId(id: Int?): GlamourGenderFilter? = entries.firstOrNull { it.id == id }
    }
}

enum class GlamourCreatedTimeFilter(val wireValue: String) {
    Last24Hours("last24H"),
    LastWeek("lastWeek"),
    LastMonth("lastMonth"),
    ;

    companion object {
        fun fromWireValue(value: String?): GlamourCreatedTimeFilter? =
            entries.firstOrNull { it.wireValue == value }
    }
}

data class GlamourFilter(
    val order: GlamourListOrder = GlamourListOrder.Default,
    val raceId: Int? = null,
    val genderId: Int? = null,
    val createTime: String? = null,
) {
    val genderFilter: GlamourGenderFilter?
        get() = GlamourGenderFilter.fromId(genderId)

    val createdTimeFilter: GlamourCreatedTimeFilter?
        get() = GlamourCreatedTimeFilter.fromWireValue(createTime)

    companion object {
        fun of(
            order: GlamourListOrder = GlamourListOrder.Default,
            raceId: Int? = null,
            gender: GlamourGenderFilter? = null,
            createdTime: GlamourCreatedTimeFilter? = null,
        ): GlamourFilter = GlamourFilter(
            order = order,
            raceId = raceId,
            genderId = gender?.id,
            createTime = createdTime?.wireValue,
        )
    }
}

data class GlamourSearchSelection @JvmOverloads constructor(
    val keywords: String,
    val searchByEquipment: Boolean = false,
    val searchByGlasses: Boolean = false,
    val searchByOrnament: Boolean = false,
    val displayTitle: String = keywords,
    val equipmentId: Int? = null,
    val glassesId: Int? = null,
    val ornamentId: Int? = null,
) {
    val resolvedEquipmentId: Int?
        get() = equipmentId ?: keywords.toIntOrNull()?.takeIf { searchByEquipment }

    val resolvedGlassesId: Int?
        get() = glassesId ?: keywords.toIntOrNull()?.takeIf { searchByGlasses }

    val resolvedOrnamentId: Int?
        get() = ornamentId ?: keywords.toIntOrNull()?.takeIf { searchByOrnament }
}

data class GlamourListRequest(
    val source: GlamourListSource = GlamourListSource.Community,
    val page: Int = 1,
    val limit: Int = 12,
    val filter: GlamourFilter = GlamourFilter(),
    val search: GlamourSearchSelection? = null,
    val favoriteFolderId: Int? = null,
    val authorId: String? = null,
)

data class GlamourListPage(
    val items: List<GlamourListingSummary>,
    val currentPage: Int,
    val hasNextPage: Boolean,
)

data class GlamourFavoriteFolder(
    val id: Int,
    val name: String,
    val isDefault: Boolean,
    val isPublic: Boolean,
    val itemCount: Int,
)

data class GlamourProfileStatistics(val posts: Int, val likes: Int, val favorites: Int)
data class GlamourAuthorProfile @JvmOverloads constructor(
    val author: GlamourAuthor,
    val profile: String?,
    val followingCount: Int,
    val followerCount: Int,
    val relation: Int,
    val guildName: String? = null,
    val playTime: String? = null,
    val badges: List<String> = emptyList(),
) {
    val isFollowing: Boolean get() = relation in 2..3
}
data class GlamourRace(val id: Int, val name: String)

data class GlamourEquipmentSearchResult(
    val id: Int,
    val name: String,
    val description: String,
    val iconId: String?,
    val jobNames: List<String>,
)

data class GlamourAccessorySearchResult(
    val id: Int,
    val name: String,
    val description: String,
    val iconId: String?,
)

data class GlamourGlassesSearchGroup(
    val id: Int,
    val name: String,
    val accessories: List<GlamourAccessorySearchResult>,
)

data class GlamourAuthor(
    val id: String?,
    val characterName: String,
    val areaName: String,
    val groupName: String,
    val avatarUrl: String?,
)

data class GlamourListingSummary @JvmOverloads constructor(
    val id: Int,
    val title: String,
    val description: String,
    val imageUrls: List<String>,
    val author: GlamourAuthor,
    val likes: Int,
    val favorites: Int,
    val isLiked: Boolean,
    val isFavorite: Boolean,
    val createdAt: Instant?,
    val jobIds: List<Int>,
    val raceIds: List<Int>,
    val genderIds: List<Int>,
    /** Whether the listing is eligible for the fashion coupon badge. */
    val isCouponEligible: Boolean = false,
    /** Whether the author pinned this listing (`is_user_top == 1`). */
    val isPinned: Boolean = false,
)

data class GlamourDetail @JvmOverloads constructor(
    val id: Int,
    val title: String,
    val description: String,
    val imageUrls: List<String>,
    val author: GlamourAuthor,
    val likes: Int,
    val favorites: Int,
    val isLiked: Boolean,
    val isFavorite: Boolean,
    val createdAt: Instant?,
    val raceNames: List<String>,
    val equipments: List<GlamourEquipment>,
    val faceAccessory: GlamourAccessory?,
    val fashionAccessory: GlamourAccessory?,
    val isCouponEligible: Boolean = false,
    val couponInviteCode: String? = null,
    val isCouponClaimed: Boolean = false,
    val isFollowingAuthor: Boolean = false,
    val tags: List<GlamourDetailTag> = emptyList(),
    /** Author-declared applicable jobs, supplied by the detail response with names. */
    val jobs: List<GlamourJob> = emptyList(),
    /** Author-declared applicable genders: 1 male, 2 female; unknown IDs are retained. */
    val genderIds: List<Int> = emptyList(),
    /** Race IDs corresponding to [raceNames], used for recommendations. */
    val raceIds: List<Int> = emptyList(),
)

data class GlamourDetailTag(
    val id: Int,
    val name: String,
    val isCustom: Boolean,
    val categoryId: Int?,
    val categoryName: String?,
    val categorySort: Int = Int.MAX_VALUE,
    val tagSort: Int = Int.MAX_VALUE,
    /** Stable category code such as skin_tone; absent and unknown codes are preserved. */
    val categoryCode: String? = null,
)

data class GlamourJob(val id: Int, val name: String)

data class GlamourAccessory(val id: Int, val name: String, val iconId: String?)

data class GlamourEquipment @JvmOverloads constructor(
    val slot: String,
    val equipmentId: Int?,
    val name: String?,
    val iconId: String?,
    val dyeIds: List<Int>,
    val dyes: List<GlamourDye>,
    val isMallFashion: Boolean = false,
    val mallUrl: String? = null,
) {
    val dyeSlotCount: Int get() = dyeIds.size.coerceAtMost(2)
    fun hasDye(index: Int): Boolean = index in dyeIds.indices && dyeIds[index] >= 0
    fun dye(index: Int): GlamourDye? = dyeIds.getOrNull(index)?.takeIf { it >= 0 }
        ?.let { id -> dyes.firstOrNull { it.id == id } }
}

data class GlamourDye(val id: Int, val name: String, val color: String?) {
    val displayColor: String?
        get() = color?.takeIf {
            it.startsWith("#") && it.length == 7 &&
                it.drop(1).all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
        }

    val displayName: String
        get() = name.replace("染剂", "").trim()
}

sealed class GlamourException(message: String) : Exception(message) {
    data object AuthenticationRequired : GlamourException("Rising Stones identity is required")
    data object IdentityConflict : GlamourException("Rising Stones identity is active on another device")
    data object MissingPayload : GlamourException("The Rising Stones glamour service returned no data")
    data object MissingDefaultFavoriteFolder : GlamourException("The default favorite folder is unavailable")
    data class Business(val code: Int, val reason: String?) :
        GlamourException(reason ?: "The Rising Stones glamour service is unavailable ($code)")
}

interface GlamourService {
    val hasCommunityIdentity: Boolean
    suspend fun fetchGlamours(request: GlamourListRequest): GlamourListPage
    suspend fun fetchFavoriteFolders(authorId: String? = null): List<GlamourFavoriteFolder>
    suspend fun createFavoriteFolder(name: String, isPublic: Boolean)
    suspend fun deleteFavoriteFolder(id: Int)
    suspend fun fetchProfileStatistics(authorId: String? = null): GlamourProfileStatistics
    suspend fun fetchAuthorProfile(authorId: String): GlamourAuthorProfile
    suspend fun followAuthor(authorId: String)
    suspend fun cancelFollowAuthor(authorId: String)
    suspend fun fetchRaces(): List<GlamourRace>
    suspend fun searchEquipment(name: String, page: Int = 1): List<GlamourEquipmentSearchResult>
    suspend fun searchGlasses(name: String): List<GlamourGlassesSearchGroup>
    suspend fun searchOrnaments(name: String): List<GlamourAccessorySearchResult>
    suspend fun fetchDetail(id: Int): GlamourDetail
    suspend fun favorite(id: Int)
    suspend fun cancelFavorite(id: Int)
    suspend fun toggleLike(id: Int): Boolean
    suspend fun claimCoupon(inviteCode: String, glamourId: Int) {
        throw UnsupportedOperationException("Coupon claiming is unavailable")
    }
}
