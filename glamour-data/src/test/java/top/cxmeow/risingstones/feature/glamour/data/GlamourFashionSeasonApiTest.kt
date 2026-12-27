package top.cxmeow.risingstones.feature.glamour.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoodsKind
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListOrder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecord
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionShippingAddress
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class GlamourFashionSeasonApiTest {
    @Test
    fun periodAndFashionListAllowAnonymousAccessAndAccept10002() = runBlocking {
        val transport = FashionTransport().apply {
            responses["fashionPeriodInfo"] = """
                {"code":10002,"data":{
                  "period_id":3,"period_name":"第三期","sign_begin_time":1700000000,
                  "sign_end_time":1700001000,"begin_time":1700002000,"end_time":1700003000,
                  "max_period_points":160,"is_active":1
                }}
            """.trimIndent()
            responses["getGlamourFashionList"] = """
                {"code":10002,"data":{
                  "pageTime":"cursor-1",
                  "rows":[{"id":42,"title":"时装","fashion_coupon":1},{"bad":"skip"}]
                }}
            """.trimIndent()
        }
        val anonymous = GlamourApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            sessionProvider = null,
            temporarySessionId = "anon",
        )
        val period = requireNotNull(anonymous.fetchFashionPeriod())
        assertEquals(3, period.id)
        assertEquals("第三期", period.name)
        assertTrue(period.isActive)
        assertEquals(160, period.maxPeriodPoints)
        assertEquals(Instant.ofEpochSecond(1700000000), period.signUpStart)

        val listPage = anonymous.fetchFashionGlamours(
            GlamourFashionListQuery(
                page = 1,
                limit = 15,
                order = GlamourFashionListOrder.NewArrivals,
                raceId = 4,
                genderId = 2,
                createTime = "lastWeek",
                tagIds = listOf(3, 12),
                pageTime = "ignored-on-first-page",
            ),
        )
        assertEquals(42, listPage.items.single().id)
        assertEquals("cursor-1", listPage.pageTime)
        assertFalse(listPage.hasNextPage)

        val url = transport.requests.last().url.toHttpUrl()
        assertEquals("1", url.queryParameter("is_new"))
        assertEquals("4", url.queryParameter("race_id"))
        assertEquals("2", url.queryParameter("gender_id"))
        assertEquals("lastWeek", url.queryParameter("createTime"))
        assertEquals("3,12", url.queryParameter("tag_ids"))
        assertNull(url.queryParameter("pageTime"))
        assertTrue(transport.requests.all { "Authorization" !in it.headers })

        // Empty/null period data returns null
        transport.responses["fashionPeriodInfo"] = """{"code":10000,"data":[]}"""
        assertNull(anonymous.fetchFashionPeriod())
    }

    @Test
    fun stylistStatusMallItemsPointsAndConditionDecodeCorrectly() = runBlocking {
        val transport = FashionTransport().apply {
            responses["getFashionUserInfo"] = """
                {"code":10002,"data":{
                  "haveSignedFasinonUser":1,"isFashionUser":0,"totalPointsBalance":"1234",
                  "periodPoints":160,"couponUseCount":95,"couponEndTime":"1796191200000"
                }}
            """.trimIndent()
            responses["getFashionItemsList"] = """{"code":10000,"data":{"rows":[{"id":7540}]}}"""
            responses["checkFashionCondition"] = """
                {"code":10002,"data":{"isActivateUser":1,"validGlamourCount":"3","hasFashionUser":"0"}}
            """.trimIndent()
            responses["getPointsRecord"] = """
                {"code":10000,"data":{"records":{"count":"3","rows":[
                  {"points_type":1,"points":3,"after_points":3,"created_at":"2026-11-12 10:20:00"},
                  {"points_type":2,"points":5,"goods_name":"无门槛优惠券","goods_image":"https://img.test/g.png","after_points":0,"created_at":"1796191200"}
                ]}}}
            """.trimIndent()
        }
        val service = service(transport)

        val status = service.fetchFashionStylistStatus()
        assertTrue(status.hasSignedUp)
        assertFalse(status.isStylist)
        assertEquals(1234, status.pointsBalance)
        assertEquals(160, status.periodPoints)
        assertEquals(95, status.couponUseCount)
        assertEquals(Instant.ofEpochSecond(1796191200), status.couponEndTime)

        assertTrue(service.isMallFashionItem(7540))
        val itemsUrl = transport.requests.last().url.toHttpUrl()
        assertEquals("7540", itemsUrl.queryParameter("item_id"))
        assertEquals("1", itemsUrl.queryParameter("page"))
        assertEquals("1", itemsUrl.queryParameter("limit"))

        val condition = service.fetchFashionSignUpCondition()
        assertTrue(condition.isEligible)
        assertEquals(3, condition.validGlamourCount)

        val records = service.fetchFashionPointsRecords(page = 1, limit = 2)
        assertEquals(listOf(GlamourFashionPointsRecord.Kind.Earned, GlamourFashionPointsRecord.Kind.Spent), records.records.map { it.kind })
        assertEquals("无门槛优惠券", records.records[1].goodsName)
        assertTrue(records.hasNextPage)
    }

    @Test
    fun goodsAddressExchangeAndExchangedListMatchContractsAndEnforceGlamourWrite() = runBlocking {
        val transport = FashionTransport().apply {
            responses["getPointsGoodsList"] = """
                {"code":10000,"data":{"count":"5","rows":[
                  {"goods_id":11,"goods_name":"幻想药","goods_image":"https://img.test/1.png","points_cost":"20","type":1,"has_stock":1,"period_limit":2,"exchange_count":1},
                  {"goods_id":12,"goods_name":"5元优惠券","points_cost":5,"type":"2","has_stock":0,"period_limit":0,"exchange_count":0},
                  {"goods_id":13,"goods_name":"月卡","points_cost":45,"type":3,"has_stock":1,"period_limit":1,"exchange_count":1},
                  {"goods_id":14,"goods_name":"徽章","points_cost":80,"type":4,"has_stock":1,"period_limit":1,"exchange_count":0}
                ]}}
            """.trimIndent()
            responses["lastAddress"] = """
                {"code":10000,"data":{"contact_name":"光之战士","phone":"13900001111","address":"广东省,深圳市,南山区,科技园路1号,A座302"}}
            """.trimIndent()
            responses["getExchangedGoodsList"] = """
                {"code":10000,"data":{"count":2,"rows":[
                  {"orderNo":"GF001","goods_name":"徽章礼盒","points_cost":"80","exchange_time":"2026-11-14 14:25:00","logisticsNo":"SF123456"},
                  {"orderNo":"GF002","goods_name":"5元优惠券","points_cost":5,"exchange_time":"2026-11-13 18:40:00","logisticsNo":""}
                ]}}
            """.trimIndent()
            responses["signUpFashion"] = """{"code":10002,"msg":"报名成功","data":null}"""
            responses["batchUpdateFashionCouponMark"] = """{"code":10002,"msg":"ok","data":{"batchCoupon":"7"}}"""
            responses["exchangeGoods"] = """{"code":10002,"msg":"已提交兑换","data":null}"""
        }

        // Write operations must fail without GlamourWrite
        val readOnly = service(
            transport,
            FashionSession(setOf(RisingStonesCapability.GlamourAuthenticated)),
        )
        try {
            readOnly.signUpFashionStylist(true)
            fail()
        } catch (_: GlamourException.AuthenticationRequired) { }
        try {
            readOnly.batchAttachFashionCoupon()
            fail()
        } catch (_: GlamourException.AuthenticationRequired) { }
        try {
            readOnly.exchangeFashionGoods(11, null)
            fail()
        } catch (_: GlamourException.AuthenticationRequired) { }
        assertTrue(transport.requests.isEmpty())

        val service = service(transport)
        val goodsPage = service.fetchFashionPointsGoods(page = 1, limit = 4)
        assertEquals(4, goodsPage.items.size)
        assertEquals(GlamourFashionGoodsKind.Item, goodsPage.items[0].kind)
        assertEquals(GlamourFashionGoodsKind.Coupon, goodsPage.items[1].kind)
        assertEquals(GlamourFashionGoodsKind.Subscription, goodsPage.items[2].kind)
        assertEquals(GlamourFashionGoodsKind.Physical, goodsPage.items[3].kind)
        assertTrue(goodsPage.items[3].kind.requiresShippingAddress)
        assertTrue(goodsPage.hasNextPage)

        val address = requireNotNull(service.fetchLastFashionShippingAddress())
        assertEquals("广东省", address.province)
        assertEquals("科技园路1号,A座302", address.detailAddress)
        assertTrue(address.isComplete)

        service.signUpFashionStylist(autoAttachCoupon = true)
        assertEquals("1", transport.requests.last().form()["fashion_coupon_mark"])

        assertEquals(7, service.batchAttachFashionCoupon())

        val shipping = GlamourFashionShippingAddress(
            contactName = "阿尔菲诺",
            phone = "13800138000",
            province = "上海市,一区",
            city = "上海市",
            district = "浦东新区",
            detailAddress = "盛大路 88 号",
        )
        assertEquals("已提交兑换", service.exchangeFashionGoods(14, shipping))
        val exchangeForm = transport.requests.last().form()
        assertEquals("14", exchangeForm["goods_id"])
        assertEquals("上海市，一区,上海市,浦东新区,盛大路 88 号", exchangeForm["address"])

        val exchanged = service.fetchFashionExchangedGoods(page = 1, limit = 20)
        assertEquals("GF001", exchanged.records[0].orderNo)
        assertEquals("SF123456", exchanged.records[0].logisticsNo)
        assertNull(exchanged.records[1].logisticsNo)
    }

    private fun service(
        transport: FashionTransport,
        session: RisingStonesSessionProvider = FashionSession(),
    ) = GlamourApiService(
        client = RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
        sessionProvider = session,
        temporarySessionId = "fashion-session",
    )
}

private class FashionSession(
    override val capabilities: Set<RisingStonesCapability> = setOf(
        RisingStonesCapability.GlamourAuthenticated,
        RisingStonesCapability.GlamourWrite,
    ),
) : RisingStonesSessionProvider {
    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Authorization", "fashion-token")
    }
}

private class FashionTransport : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    val responses = mutableMapOf<String, String>()

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        val last = request.url.toHttpUrl().pathSegments.last()
        return RisingStonesHttpResponse(
            200,
            emptyMap(),
            (responses[last] ?: """{"code":10000,"data":{}}""").encodeToByteArray(),
        )
    }
}

private fun RisingStonesHttpRequest.form(): Map<String, String> =
    requireNotNull(body).decodeToString().split("&").associate { pair ->
        val parts = pair.split("=", limit = 2)
        URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
            URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
    }
