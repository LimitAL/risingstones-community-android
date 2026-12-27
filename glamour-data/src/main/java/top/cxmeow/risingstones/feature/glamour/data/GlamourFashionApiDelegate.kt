package top.cxmeow.risingstones.feature.glamour.data

import java.time.Instant
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.arrayValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.flexibleText
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.intValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.longValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.objectValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.parseFashionDate
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.q
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.stringValue
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionExchangedPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionExchangedRecord
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoods
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoodsKind
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoodsPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListOrder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPeriod
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecord
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecordPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionShippingAddress
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSignUpCondition
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionStylistStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListingSummary
import top.cxmeow.risingstones.network.RisingStonesApiRequest

internal class GlamourFashionApiDelegate(
    private val nextTempSuid: () -> String,
    private val performRead: suspend (
        strictSuccess: Boolean,
        requireAuth: Boolean,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ) -> JsonObject,
    private val performWrite: suspend (
        strictSuccess: Boolean,
        unconfirmedOnDecodeFailure: Boolean,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ) -> JsonObject,
    private val parseListing: (JsonElement) -> GlamourListingSummary?,
) {
    suspend fun fetchPeriod(): GlamourFashionPeriod? {
        val response = performRead(false, false) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/fashionPeriodInfo",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val data = response.objectValue("data") ?: return null
        val id = data.intValue("period_id", "periodId") ?: return null
        fun epochSeconds(vararg names: String): Instant? =
            data.longValue(*names)?.takeIf { it > 0L }?.let(Instant::ofEpochSecond)
        return GlamourFashionPeriod(
            id = id,
            name = data.stringValue("period_name", "periodName")?.trim().orEmpty(),
            signUpStart = epochSeconds("sign_begin_time", "signBeginTime"),
            signUpEnd = epochSeconds("sign_end_time", "signEndTime"),
            start = epochSeconds("begin_time", "beginTime"),
            end = epochSeconds("end_time", "endTime"),
            maxPeriodPoints = data.intValue("max_period_points", "maxPeriodPoints"),
            isActive = data.intValue("is_active", "isActive") == 1,
        )
    }

    suspend fun fetchFashionGlamours(query: GlamourFashionListQuery): GlamourFashionListPage {
        val safePage = query.page.coerceAtLeast(1)
        val safeLimit = query.limit.coerceAtLeast(1)
        val items = buildList {
            add(q("page", safePage))
            add(q("limit", safeLimit))
            if (query.order == GlamourFashionListOrder.NewArrivals) {
                add(q("is_new", 1))
            }
            query.raceId?.let { add(q("race_id", it)) }
            query.genderId?.let { add(q("gender_id", it)) }
            query.createTime?.takeIf(String::isNotEmpty)?.let { add(q("createTime", it)) }
            if (query.tagIds.isNotEmpty()) {
                add(q("tag_ids", query.tagIds.joinToString(",")))
            }
            if (safePage > 1) {
                query.pageTime?.takeIf(String::isNotEmpty)?.let { add(q("pageTime", it)) }
            }
            add(q("tempsuid", nextTempSuid()))
        }
        val response = performRead(false, false) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamour/getGlamourFashionList",
                query = items,
                headers = headers,
            )
        }
        val data = response.objectValue("data")
        val rawRows = (data?.get("rows") as? JsonArray).orEmpty()
        return GlamourFashionListPage(
            items = rawRows.mapNotNull(parseListing),
            pageTime = data?.flexibleText("pageTime", "page_time")?.trim()?.takeIf(String::isNotEmpty),
            hasNextPage = rawRows.size >= safeLimit,
        )
    }

    suspend fun fetchStylistStatus(): GlamourFashionStylistStatus {
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/getFashionUserInfo",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val user = response.objectValue("data")
        val hasSignedUp = user?.intValue("haveSignedFasinonUser", "have_signed_fasinon_user") == 1
        val isStylist = hasSignedUp && user.intValue("isFashionUser", "is_fashion_user") == 1
        return GlamourFashionStylistStatus(
            hasSignedUp = hasSignedUp,
            isStylist = isStylist,
            pointsBalance = if (hasSignedUp) user.intValue("totalPointsBalance", "total_points_balance") else null,
            periodPoints = if (hasSignedUp) user.intValue("periodPoints", "period_points") else null,
            couponUseCount = if (hasSignedUp) user.intValue("couponUseCount", "coupon_use_count") else null,
            couponEndTime = if (hasSignedUp) {
                parseFashionDate(user.flexibleText("couponEndTime", "coupon_end_time"))
            } else {
                null
            },
        )
    }

    suspend fun isMallFashionItem(id: Int): Boolean {
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/getFashionItemsList",
                query = listOf(
                    q("item_id", id),
                    q("page", 1),
                    q("limit", 1),
                    q("tempsuid", nextTempSuid()),
                ),
                headers = headers,
            )
        }
        val rows = response.objectValue("data")?.arrayValue("rows").orEmpty()
        return rows.isNotEmpty()
    }

    suspend fun fetchPointsRecords(page: Int, limit: Int): GlamourFashionPointsRecordPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/getPointsRecord",
                query = listOf(
                    q("page", safePage),
                    q("limit", safeLimit),
                    q("tempsuid", nextTempSuid()),
                ),
                headers = headers,
            )
        }
        val recordsObj = response.objectValue("data")?.objectValue("records")
        val rawRows = (recordsObj?.get("rows") as? JsonArray).orEmpty()
        val totalCount = recordsObj?.intValue("count")
        val records = rawRows.mapIndexedNotNull { index, element ->
            val row = element as? JsonObject ?: return@mapIndexedNotNull null
            val points = row.intValue("points") ?: return@mapIndexedNotNull null
            val kind = if (row.intValue("points_type", "pointsType") == 2) {
                GlamourFashionPointsRecord.Kind.Spent
            } else {
                GlamourFashionPointsRecord.Kind.Earned
            }
            val rowId = row.flexibleText("id")?.trim()?.takeIf(String::isNotEmpty)
                ?: "$safePage-$index"
            GlamourFashionPointsRecord(
                id = rowId,
                kind = kind,
                points = abs(points),
                goodsName = row.stringValue("goods_name", "goodsName")?.trim()?.takeIf(String::isNotEmpty),
                goodsImageUrl = row.stringValue("goods_image", "goodsImage")?.trim()?.takeIf(String::isNotEmpty),
                balanceAfter = row.intValue("after_points", "afterPoints"),
                createdAt = parseFashionDate(row.flexibleText("created_at", "createdAt")),
            )
        }
        val loaded = (safePage - 1) * safeLimit + rawRows.size
        val hasNext = totalCount?.let { loaded < it } ?: (rawRows.size >= safeLimit)
        return GlamourFashionPointsRecordPage(
            records = records,
            totalCount = totalCount,
            hasNextPage = hasNext,
        )
    }

    suspend fun fetchSignUpCondition(): GlamourFashionSignUpCondition {
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/checkFashionCondition",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val data = response.objectValue("data") ?: throw GlamourException.MissingPayload
        return GlamourFashionSignUpCondition(
            isActivatedAccount = data.intValue("isActivateUser", "is_activate_user") == 1,
            validGlamourCount = data.intValue("validGlamourCount", "valid_glamour_count") ?: 0,
            hasExistingStylistInAccount =
                (data.intValue("hasFashionUser", "has_fashion_user") ?: 0) != 0,
        )
    }

    suspend fun signUpStylist(autoAttachCoupon: Boolean) {
        performWrite(false, false) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = "api/home/glamourFashion/signUpFashion",
                query = listOf(q("tempsuid", tempSuid)),
                fields = listOf(
                    "fashion_coupon_mark" to if (autoAttachCoupon) "1" else "0",
                    "tempsuid" to tempSuid,
                ),
                headers = headers,
            )
        }
    }

    suspend fun batchAttachCoupon(): Int {
        val response = performWrite(false, false) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = "api/home/glamourFashion/batchUpdateFashionCouponMark",
                query = listOf(q("tempsuid", tempSuid)),
                fields = listOf("tempsuid" to tempSuid),
                headers = headers,
            )
        }
        val data = response.objectValue("data")
        return (data?.intValue("batchCoupon", "batch_coupon") ?: 0).coerceAtLeast(0)
    }

    suspend fun fetchPointsGoods(page: Int, limit: Int): GlamourFashionGoodsPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/getPointsGoodsList",
                query = listOf(
                    q("page", safePage),
                    q("limit", safeLimit),
                    q("tempsuid", nextTempSuid()),
                ),
                headers = headers,
            )
        }
        val data = response.objectValue("data")
        val rawRows = (data?.get("rows") as? JsonArray).orEmpty()
        val totalCount = data?.intValue("count")
        val items = rawRows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.intValue("goods_id", "goodsId") ?: return@mapNotNull null
            val name = row.stringValue("goods_name", "goodsName")?.trim()?.takeIf(String::isNotEmpty)
                ?: return@mapNotNull null
            GlamourFashionGoods(
                id = id,
                name = name,
                imageUrl = row.stringValue("goods_image", "goodsImage")?.trim()?.takeIf(String::isNotEmpty),
                pointsCost = (row.intValue("points_cost", "pointsCost") ?: 0).coerceAtLeast(0),
                kind = GlamourFashionGoodsKind.fromRawCode(row.intValue("type") ?: 0),
                hasStock = row.intValue("has_stock", "hasStock") == 1,
                periodLimit = (row.intValue("period_limit", "periodLimit") ?: 0).coerceAtLeast(0),
                exchangeCount = (row.intValue("exchange_count", "exchangeCount") ?: 0).coerceAtLeast(0),
            )
        }
        val loaded = (safePage - 1) * safeLimit + rawRows.size
        val hasNext = totalCount?.let { loaded < it } ?: (rawRows.size >= safeLimit)
        return GlamourFashionGoodsPage(
            items = items,
            totalCount = totalCount,
            hasNextPage = hasNext,
        )
    }

    suspend fun fetchLastShippingAddress(): GlamourFashionShippingAddress? {
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/lastAddress",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val data = response.objectValue("data") ?: return null
        val contact = data.stringValue("contact_name", "contactName")?.trim().orEmpty()
        val phone = data.flexibleText("phone")?.trim().orEmpty()
        val rawAddress = data.stringValue("address")?.trim().orEmpty()
        if (contact.isEmpty() && phone.isEmpty() && rawAddress.isEmpty()) return null
        return GlamourFashionShippingAddress.fromRawAddress(
            contactName = contact,
            phone = phone,
            rawAddress = rawAddress,
        )
    }

    suspend fun exchangeGoods(
        goodsId: Int,
        shippingAddress: GlamourFashionShippingAddress?,
    ): String? {
        val tempSuid = nextTempSuid()
        val fields = buildList {
            add("goods_id" to goodsId.toString())
            if (shippingAddress != null) {
                add("contact_name" to shippingAddress.contactName.trim())
                add("phone" to shippingAddress.phone.trim())
                add("address" to shippingAddress.serializedAddress)
            }
            add("tempsuid" to tempSuid)
        }
        val response = performWrite(false, false) { headers ->
            RisingStonesApiRequest.formPost(
                path = "api/home/glamourFashion/exchangeGoods",
                query = listOf(q("tempsuid", tempSuid)),
                fields = fields,
                headers = headers,
            )
        }
        return response.stringValue("msg", "message")?.trim()?.takeIf(String::isNotEmpty)
    }

    suspend fun fetchExchangedGoods(page: Int, limit: Int): GlamourFashionExchangedPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val response = performRead(false, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamourFashion/getExchangedGoodsList",
                query = listOf(
                    q("page", safePage),
                    q("limit", safeLimit),
                    q("tempsuid", nextTempSuid()),
                ),
                headers = headers,
            )
        }
        val data = response.objectValue("data")
        val rawRows = (data?.get("rows") as? JsonArray).orEmpty()
        val totalCount = data?.intValue("count")
        val records = rawRows.mapIndexedNotNull { index, element ->
            val row = element as? JsonObject ?: return@mapIndexedNotNull null
            val orderNo = row.flexibleText("orderNo", "order_no")?.trim().orEmpty()
            val goodsName = row.stringValue("goods_name", "goodsName")?.trim().orEmpty()
            if (orderNo.isEmpty() && goodsName.isEmpty()) return@mapIndexedNotNull null
            val timeText = row.flexibleText("exchange_time", "exchangeTime")
                ?.trim()?.takeIf(String::isNotEmpty)
            val tracking = row.flexibleText("logisticsNo", "logistics_no")
                ?.trim()?.takeIf(String::isNotEmpty)
            GlamourFashionExchangedRecord(
                id = orderNo.ifEmpty { "$safePage-$index" },
                orderNo = orderNo,
                goodsName = goodsName,
                pointsCost = abs(row.intValue("points_cost", "pointsCost") ?: 0),
                exchangeTime = parseFashionDate(timeText),
                exchangeTimeText = timeText,
                logisticsNo = tracking,
            )
        }
        val loaded = (safePage - 1) * safeLimit + rawRows.size
        val hasNext = totalCount?.let { loaded < it } ?: (rawRows.size >= safeLimit)
        return GlamourFashionExchangedPage(
            records = records,
            totalCount = totalCount,
            hasNextPage = hasNext,
        )
    }
}
