package top.cxmeow.risingstones.feature.glamour.domain

import java.time.Instant
import kotlin.math.max

data class GlamourFashionPeriod(
    val id: Int,
    val name: String,
    val signUpStart: Instant?,
    val signUpEnd: Instant?,
    val start: Instant?,
    val end: Instant?,
    val maxPeriodPoints: Int?,
    val isActive: Boolean,
) {
    companion object {
        const val StylistSignUpUrl: String =
            "https://ff14risingstones.web.sdo.com/pc/index.html#/glamourstylistregister"
        const val PointsUrl: String =
            "https://ff14risingstones.web.sdo.com/pc/index.html#/me/glamour/points"
        const val MyPostsUrl: String =
            "https://ff14risingstones.web.sdo.com/pc/index.html#/me/glamour/posts"
    }
}

data class GlamourFashionStylistStatus @JvmOverloads constructor(
    val hasSignedUp: Boolean,
    val isStylist: Boolean,
    val pointsBalance: Int? = null,
    val periodPoints: Int? = null,
    val couponUseCount: Int? = null,
    val couponEndTime: Instant? = null,
) {
    companion object {
        fun of(
            hasSignedUp: Boolean? = null,
            isStylist: Boolean,
            pointsBalance: Int? = null,
            periodPoints: Int? = null,
            couponUseCount: Int? = null,
            couponEndTime: Instant? = null,
        ): GlamourFashionStylistStatus = GlamourFashionStylistStatus(
            hasSignedUp = hasSignedUp ?: isStylist,
            isStylist = isStylist,
            pointsBalance = pointsBalance,
            periodPoints = periodPoints,
            couponUseCount = couponUseCount,
            couponEndTime = couponEndTime,
        )
    }
}

data class GlamourFashionPointsRecord(
    val id: String,
    val kind: Kind,
    val points: Int,
    val goodsName: String?,
    val goodsImageUrl: String?,
    val balanceAfter: Int?,
    val createdAt: Instant?,
) {
    enum class Kind { Earned, Spent }
}

data class GlamourFashionPointsRecordPage(
    val records: List<GlamourFashionPointsRecord>,
    val totalCount: Int?,
    val hasNextPage: Boolean,
)

enum class GlamourFashionListOrder {
    All,
    NewArrivals,
}

data class GlamourFashionListQuery @JvmOverloads constructor(
    val page: Int = 1,
    val limit: Int = 15,
    val order: GlamourFashionListOrder = GlamourFashionListOrder.All,
    val raceId: Int? = null,
    val genderId: Int? = null,
    val createTime: String? = null,
    val tagIds: List<Int> = emptyList(),
    val pageTime: String? = null,
)

data class GlamourFashionListPage(
    val items: List<GlamourListingSummary>,
    val pageTime: String?,
    val hasNextPage: Boolean,
)

data class GlamourFashionSignUpCondition(
    val isActivatedAccount: Boolean,
    val validGlamourCount: Int,
    val hasExistingStylistInAccount: Boolean,
) {
    val meetsGlamourCountRequirement: Boolean
        get() = validGlamourCount >= MinimumValidGlamourCount

    val meetsSingleCharacterRequirement: Boolean
        get() = !hasExistingStylistInAccount

    val isEligible: Boolean
        get() = isActivatedAccount && meetsGlamourCountRequirement && meetsSingleCharacterRequirement

    companion object {
        const val MinimumValidGlamourCount: Int = 3
    }
}

sealed interface GlamourFashionGoodsKind {
    data object Item : GlamourFashionGoodsKind
    data object Coupon : GlamourFashionGoodsKind
    data object Subscription : GlamourFashionGoodsKind
    data object Physical : GlamourFashionGoodsKind
    data class Unknown(val rawCode: Int) : GlamourFashionGoodsKind

    val requiresShippingAddress: Boolean
        get() = this == Physical

    val isClaimableInRewardCenter: Boolean
        get() = this == Item || this == Coupon

    companion object {
        fun fromRawCode(rawCode: Int): GlamourFashionGoodsKind = when (rawCode) {
            1 -> Item
            2 -> Coupon
            3 -> Subscription
            4 -> Physical
            else -> Unknown(rawCode)
        }
    }
}

data class GlamourFashionGoods(
    val id: Int,
    val name: String,
    val imageUrl: String?,
    val pointsCost: Int,
    val kind: GlamourFashionGoodsKind,
    val hasStock: Boolean,
    val periodLimit: Int,
    val exchangeCount: Int,
) {
    val hasPeriodLimit: Boolean get() = periodLimit > 0
    val isPeriodLimitReached: Boolean get() = hasPeriodLimit && exchangeCount >= periodLimit
    val remainingQuota: Int? get() = if (hasPeriodLimit) max(0, periodLimit - exchangeCount) else null
    val isAvailableToExchange: Boolean get() = hasStock && !isPeriodLimitReached
}

data class GlamourFashionGoodsPage(
    val items: List<GlamourFashionGoods>,
    val totalCount: Int?,
    val hasNextPage: Boolean,
)

data class GlamourFashionShippingAddress(
    val contactName: String,
    val phone: String,
    val province: String,
    val city: String,
    val district: String,
    val detailAddress: String,
) {
    val isComplete: Boolean
        get() = contactName.trim().isNotEmpty() &&
            phone.trim().isNotEmpty() &&
            province.trim().isNotEmpty() &&
            city.trim().isNotEmpty() &&
            district.trim().isNotEmpty() &&
            detailAddress.trim().isNotEmpty()

    val serializedAddress: String
        get() {
            val regionParts = listOf(province, city, district).map {
                it.trim().replace(",", "，")
            }
            val detail = detailAddress.trim()
            return (regionParts + detail).joinToString(",")
        }

    companion object {
        val Empty: GlamourFashionShippingAddress =
            GlamourFashionShippingAddress("", "", "", "", "", "")

        fun fromRawAddress(
            contactName: String,
            phone: String,
            rawAddress: String,
        ): GlamourFashionShippingAddress {
            val parts = rawAddress.split(',').map { it.trim() }
            return GlamourFashionShippingAddress(
                contactName = contactName.trim(),
                phone = phone.trim(),
                province = parts.getOrElse(0) { "" },
                city = parts.getOrElse(1) { "" },
                district = parts.getOrElse(2) { "" },
                detailAddress = if (parts.size > 3) parts.drop(3).joinToString(",") else "",
            )
        }
    }
}

data class GlamourFashionExchangedRecord(
    val id: String,
    val orderNo: String,
    val goodsName: String,
    val pointsCost: Int,
    val exchangeTime: Instant?,
    val exchangeTimeText: String?,
    val logisticsNo: String?,
)

data class GlamourFashionExchangedPage(
    val records: List<GlamourFashionExchangedRecord>,
    val totalCount: Int?,
    val hasNextPage: Boolean,
)

/** Business rules determining whether `fashion_coupon` is offered and submitted. */
data class GlamourFashionCouponDecision(
    val period: GlamourFashionPeriod?,
    val stylistStatus: GlamourFashionStylistStatus?,
    val equipmentIds: Set<Int>,
    val mallFashionStatus: Map<Int, Boolean>,
    val originalHasCoupon: Boolean,
    val isAttaching: Boolean,
) {
    enum class MallFashionState {
        Present,
        Absent,
        Unknown,
    }

    val isStylistDuringActivity: Boolean
        get() = stylistStatus?.isStylist == true && period?.isActive == true

    val mallFashionState: MallFashionState
        get() = when {
            equipmentIds.any { mallFashionStatus[it] == true } -> MallFashionState.Present
            equipmentIds.all { mallFashionStatus[it] != null } -> MallFashionState.Absent
            else -> MallFashionState.Unknown
        }

    val isOffered: Boolean
        get() = isStylistDuringActivity && mallFashionState == MallFashionState.Present

    val submittedValue: Boolean?
        get() {
            if (!isStylistDuringActivity) {
                return if (originalHasCoupon) true else null
            }
            return when (mallFashionState) {
                MallFashionState.Present -> isAttaching
                MallFashionState.Absent -> false
                MallFashionState.Unknown -> originalHasCoupon
            }
        }
}

/** Optional extension interface for Rising Stones Fashion Season APIs. */
interface GlamourFashionSeasonService : GlamourService {
    suspend fun fetchFashionPeriod(): GlamourFashionPeriod?
    suspend fun fetchFashionGlamours(query: GlamourFashionListQuery): GlamourFashionListPage
    suspend fun fetchFashionStylistStatus(): GlamourFashionStylistStatus
    suspend fun isMallFashionItem(id: Int): Boolean
    suspend fun fetchFashionPointsRecords(page: Int = 1, limit: Int = 5): GlamourFashionPointsRecordPage
    suspend fun fetchFashionSignUpCondition(): GlamourFashionSignUpCondition
    suspend fun signUpFashionStylist(autoAttachCoupon: Boolean)
    suspend fun batchAttachFashionCoupon(): Int
    suspend fun fetchFashionPointsGoods(page: Int = 1, limit: Int = 20): GlamourFashionGoodsPage
    suspend fun fetchLastFashionShippingAddress(): GlamourFashionShippingAddress?
    suspend fun exchangeFashionGoods(
        goodsId: Int,
        shippingAddress: GlamourFashionShippingAddress? = null,
    ): String?
    suspend fun fetchFashionExchangedGoods(page: Int = 1, limit: Int = 20): GlamourFashionExchangedPage
}
