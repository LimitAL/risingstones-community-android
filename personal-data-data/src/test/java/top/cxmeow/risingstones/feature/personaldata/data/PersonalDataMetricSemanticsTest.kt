package top.cxmeow.risingstones.feature.personaldata.data

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.personaldata.domain.FrontlinePeriodKind
import top.cxmeow.risingstones.feature.personaldata.domain.PersonalDataBoard
import top.cxmeow.risingstones.feature.personaldata.domain.PersonalDataException
import top.cxmeow.risingstones.feature.personaldata.domain.PersonalDataMetric
import top.cxmeow.risingstones.feature.personaldata.domain.PersonalDataFishingRawRate
import top.cxmeow.risingstones.feature.personaldata.domain.PersonalDataMetricUnit
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class PersonalDataMetricSemanticsTest {
    @Test
    fun fishingRawRateComesFromTheSameSingleSummaryResponseAndOldMetricsRemainUnchanged() = runBlocking {
        val samples = listOf(
            "\" 84.5 \"" to PersonalDataFishingRawRate.Text(" 84.5 "),
            "0.845" to PersonalDataFishingRawRate.Text("0.845"),
            "\"84.5%\"" to PersonalDataFishingRawRate.Text("84.5%"),
            "\"unknown\"" to PersonalDataFishingRawRate.Text("unknown"),
            "\"\"" to PersonalDataFishingRawRate.Text(""),
            "\"-0.5\"" to PersonalDataFishingRawRate.Text("-0.5"),
            "\"101\"" to PersonalDataFishingRawRate.Text("101"),
            "\"1e-999\"" to PersonalDataFishingRawRate.Text("1e-999"),
            "\"NaN\"" to PersonalDataFishingRawRate.Rejected,
            "\"Infinity\"" to PersonalDataFishingRawRate.Rejected,
            "\"1e308\"" to PersonalDataFishingRawRate.Rejected,
            "null" to PersonalDataFishingRawRate.Missing,
            "true" to PersonalDataFishingRawRate.Missing,
            "{}" to PersonalDataFishingRawRate.Missing,
            "[]" to PersonalDataFishingRawRate.Missing,
        )
        for ((wire, expected) in samples) {
            val payload="""[{"succ_rate":$wire}]"""
            val transport=MetricSemanticsTransport(mapOf("fishTotal1" to payload))
            val result=service(transport).fetchFishingWithRawRate()
            assertEquals("wire=$wire",expected,result.rate)
            assertEquals(1,transport.requests.count { it=="fishTotal1" })
            val old=service("fishTotal1" to payload).fetchBoardContent(PersonalDataBoard.Fishing)
            assertEquals(old.metrics,result.content.metrics)
            assertEquals(old.sections,result.content.sections)
        }
        assertEquals(PersonalDataFishingRawRate.Missing,service("fishTotal1" to "[{}]").fetchFishingWithRawRate().rate)
    }

    @Test
    fun percentagePointsRetainSourceDecimalsBeforeDisplayRounding() = runBlocking {
        for ((raw, expected) in listOf("0.375" to "37.5", "0.005" to "0.5", "0.8445" to "84.45", "0.9999" to "99.99", "0" to "0", "1" to "100")) {
            for (jsonValue in listOf(raw, "\"$raw\"")) {
                val fishing = service("fishTotal1" to """[{"succ_rate":$jsonValue}]""").fetchBoardContent(PersonalDataBoard.Fishing)
                val frontline = service("frontline1TotalNew" to """[{"data_time":"v51","win_rate":$jsonValue}]""").fetchBoardContent(PersonalDataBoard.Frontline)
                assertEquals("fishing raw=$jsonValue", percent("succ_rate", expected), fishing.metrics.single())
                assertEquals("frontline raw=$jsonValue", percent("win_rate", expected), frontline.frontlinePeriods.single().metrics.single())
            }
        }
    }

    @Test
    fun frontlineOverviewAndEachPeriodExposeExactPercentagePoints() = runBlocking {
        val content = service(
            "frontline1TotalNew" to """[
                {"data_time":"v51","win_rate":"0.4"},
                {"data_time":"total","win_rate":0.845},
                {"data_time":"30days","win_rate":"0.995"}
            ]""",
        ).fetchBoardContent(PersonalDataBoard.Frontline)

        assertEquals(percent("win_rate", "84.5"), content.metrics.single())
        assertEquals(
            mapOf(
                FrontlinePeriodKind.Since51 to percent("win_rate", "40"),
                FrontlinePeriodKind.Total to percent("win_rate", "84.5"),
                FrontlinePeriodKind.Last30Days to percent("win_rate", "99.5"),
            ),
            content.frontlinePeriods.associate { it.kind to it.metrics.single() },
        )
    }

    @Test
    fun fishingUsesRatioConversionEvenWhenInputLooksLikeAnExistingPercentage() = runBlocking {
        for ((raw, expected) in listOf("0" to "0", "1" to "100", "0.845" to "84.5", "84.5" to "8450")) {
            val content = service("fishTotal1" to """[{"succ_rate":"$raw"}]""")
                .fetchBoardContent(PersonalDataBoard.Fishing)

            assertEquals("raw=$raw", percent("succ_rate", expected), content.metrics.single())
        }
    }

    @Test
    fun exactPercentageMappingDoesNotRoundAnOutOfRangeRatioIntoAValidBoundary() = runBlocking {
        val raw = "1.00000000000000000001"
        val value = service("fishTotal1" to """[{"succ_rate":"$raw"}]""").fetchBoardContent(PersonalDataBoard.Fishing).metrics.single()
        assertEquals("100.000000000000000001", value.value)
        assertEquals("8450", service("fishTotal1" to """[{"succ_rate":84.5}]""").fetchBoardContent(PersonalDataBoard.Fishing).metrics.single().value)
        assertEquals("1E-997", service("fishTotal1" to """[{"succ_rate":"1e-999"}]""").fetchBoardContent(PersonalDataBoard.Fishing).metrics.single().value)
    }

    @Test
    fun invalidAndNonFiniteRatiosNeverBecomeDisplayValues() = runBlocking {
        val invalidValues = listOf(
            "null", "true", "{}", "[]", "\"\"", "\"   \"", "\"unknown\"", "\"NaN\"",
            "\"Infinity\"", "\"-Infinity\"", "\"1e309\"", "\"1e308\"", "\"0.5 trailing\"",
        )
        for (raw in invalidValues) {
            val fishing = service("fishTotal1" to """[{"succ_rate":$raw}]""")
                .fetchBoardContent(PersonalDataBoard.Fishing)
            val frontline = service("frontline1TotalNew" to """[{"data_time":"total","win_rate":$raw}]""")
                .fetchBoardContent(PersonalDataBoard.Frontline)

            assertTrue("Fishing must omit $raw", fishing.metrics.isEmpty())
            assertTrue("Frontline must omit $raw", frontline.metrics.isEmpty())
            assertTrue(frontline.frontlinePeriods.single().metrics.isEmpty())
        }
    }

    @Test
    fun kdaUsesTwoDecimalPlacesAndTheOfficialBinaryNumberRounding() = runBlocking {
        for ((raw, expected) in listOf("0" to "0.00", "2" to "2.00", "1.005" to "1.00", "2.675" to "2.67", "1.375" to "1.38")) {
            val content = service("frontline1TotalNew" to """[{"data_time":"total","kda":"$raw"}]""")
                .fetchBoardContent(PersonalDataBoard.Frontline)

            assertEquals("raw=$raw", PersonalDataMetric("kda", expected), content.metrics.single())
            assertEquals(content.metrics, content.frontlinePeriods.single().metrics)
        }
    }

    @Test
    fun frontlineHoursAndRankValuesKeepTheirExistingScaleAndCompanyKeepsItsName() = runBlocking {
        val content = service(
            "frontline1TotalNew" to """[{"data_time":"total","clear_time":"19.5",
                "gc_id":"恒辉队","kill_rank":"86","heal_rank":52,"pvp_rank":"30"}]""",
        ).fetchBoardContent(PersonalDataBoard.Frontline)

        assertEquals(
            setOf(
                PersonalDataMetric("clear_time", "19.5", PersonalDataMetricUnit.Hours),
                PersonalDataMetric("gc_id", "恒辉队"),
                PersonalDataMetric("kill_rank", "86"),
                PersonalDataMetric("heal_rank", "52"),
                PersonalDataMetric("pvp_rank", "30", PersonalDataMetricUnit.Levels),
            ),
            content.metrics.toSet(),
        )
    }

    @Test
    fun missingAndInvalidNumericMetricsStayAbsentWithoutAZeroFallback() = runBlocking {
        val content = service(
            "frontline1TotalNew" to """[{"data_time":"total","kda":"NaN","clear_time":"Infinity",
                "fight_times":"unknown","kill_rank":false,"heal_rank":null}]""",
        ).fetchBoardContent(PersonalDataBoard.Frontline)

        assertTrue(content.metrics.isEmpty())
        assertTrue(content.frontlinePeriods.single().metrics.isEmpty())
        assertTrue(service("fishTotal1" to "[{}]").fetchBoardContent(PersonalDataBoard.Fishing).metrics.isEmpty())
    }

    @Test
    fun fishingUsesFirstRowWhileSavageAndGlamourAggregateAcrossAllRows() = runBlocking {
        val service = service(
            "fishTotal1" to """[{"total_times":"12","succ_rate":"0.845"},{"total_times":"50","succ_rate":"0.1"}]""",
            "getLingShiTotal" to """[{"territory_num":"12","elapsed_time":"19.5"},{"territory_num":"50","elapsed_time":"300"}]""",
            "getDressTotal7" to """[{"washing_num":"4","vanity_times":"302"},{"washing_num":"6","vanity_times":"900"}]""",
        )

        assertEquals(
            listOf(PersonalDataMetric("total_times", "12", PersonalDataMetricUnit.Times), percent("succ_rate", "84.5")),
            service.fetchBoardContent(PersonalDataBoard.Fishing).metrics,
        )
        assertEquals(
            listOf(
                PersonalDataMetric("territory_num", "62", PersonalDataMetricUnit.Pieces),
                PersonalDataMetric("elapsed_time", "319.5", PersonalDataMetricUnit.Hours),
            ),
            service.fetchBoardContent(PersonalDataBoard.Savage).metrics,
        )
        assertEquals(
            listOf(
                PersonalDataMetric("washing_num", "10", PersonalDataMetricUnit.Times),
                PersonalDataMetric("vanity_times", "1202", PersonalDataMetricUnit.Times),
            ),
            service.fetchBoardContent(PersonalDataBoard.Glamour).metrics,
        )
    }

    @Test
    fun emptyFirstRowLeavesFishingEmptyWhileSavageAndGlamourSumRemainingRows() = runBlocking {
        val service = service(
            "fishTotal1" to """[{}, {"total_times":"50","succ_rate":"0.1"}]""",
            "getLingShiTotal" to """[{}, {"territory_num":"50","elapsed_time":"300"}]""",
            "getDressTotal7" to """[{}, {"washing_num":"6","vanity_times":"900"}]""",
        )

        assertTrue(service.fetchBoardContent(PersonalDataBoard.Fishing).metrics.isEmpty())
        assertEquals(
            listOf(
                PersonalDataMetric("territory_num", "50", PersonalDataMetricUnit.Pieces),
                PersonalDataMetric("elapsed_time", "300", PersonalDataMetricUnit.Hours),
            ),
            service.fetchBoardContent(PersonalDataBoard.Savage).metrics,
        )
        assertEquals(
            listOf(
                PersonalDataMetric("washing_num", "6", PersonalDataMetricUnit.Times),
                PersonalDataMetric("vanity_times", "900", PersonalDataMetricUnit.Times),
            ),
            service.fetchBoardContent(PersonalDataBoard.Glamour).metrics,
        )
    }

    @Test
    fun frontlineWithoutTotalDoesNotPromoteAnotherPeriodToTheOverview() = runBlocking {
        val content = service(
            "frontline1TotalNew" to """[
                {"data_time":"v51","win_rate":"0.4","fight_times":"40"},
                {"data_time":"30days","win_rate":"0.5","fight_times":"20"},
                {"data_time":"unknown","win_rate":"1","fight_times":"100"},
                {"fight_times":"200"}
            ]""",
        ).fetchBoardContent(PersonalDataBoard.Frontline)

        assertTrue(content.metrics.isEmpty())
        assertEquals(listOf(FrontlinePeriodKind.Since51, FrontlinePeriodKind.Last30Days), content.frontlinePeriods.map { it.kind })
        assertEquals(listOf("40", "50"), content.frontlinePeriods.map { period -> period.metrics.single { it.id == "win_rate" }.value })
    }

    @Test
    fun emptyTotalAndEmptyDatasetsDoNotInventOverviewMetrics() = runBlocking {
        val frontline = service(
            "frontline1TotalNew" to """[{"data_time":"v51","win_rate":"0.4"},{"data_time":"total"}]""",
        ).fetchBoardContent(PersonalDataBoard.Frontline)

        assertTrue(frontline.metrics.isEmpty())
        for (board in PersonalDataBoard.entries.filterNot { it == PersonalDataBoard.Ultimate }) {
            assertTrue("$board", service().fetchBoardContent(board).metrics.isEmpty())
        }
    }

    @Test
    fun confirmedCatalogNameAndCapitalNameFieldsSupplyTitlesWithoutReplacingExistingNames() = runBlocking {
        val content = service(
            "getDressFullset5" to """[
                {"catalog_name":"套装 & <字面值>","log_time":"2026-01-01"},
                {"Name":"Stain literal name","log_time":"2026-01-02"},
                {"name":"Existing title","catalog_name":"Other title","Name":"Third title"},
                {"name":"   ","Name":"Fallback name"}
            ]""",
        ).fetchBoardContent(PersonalDataBoard.Glamour)

        assertEquals(
            listOf("套装 & <字面值>", "Stain literal name", "Existing title", "Fallback name"),
            content.sections.single { it.id == "fullset" }.entries.map { it.title },
        )
    }

    @Test
    fun missingNullScalarAndMalformedSummaryPayloadsAreNotConfirmedEmptyData() = runBlocking {
        val malformed = listOf(
            """{"code":10000}""",
            """{"code":10000,"data":null}""",
            """{"code":10000,"data":false}""",
            """{"code":10000,"data":"unavailable"}""",
            """{"code":10000,"data":[null]}""",
            """{"code":10000,"data":[{"total_times":10},false]}""",
            """{"code":10000,"data":{"rows":null}}""",
            """{"code":10000,"data":{"list":[42]}}""",
        )
        for (payload in malformed) {
            assertMissingPayload {
                serviceWithResponse("fishTotal1", payload).fetchBoardContent(PersonalDataBoard.Fishing)
            }
        }
        assertTrue(service("fishTotal1" to "[]").fetchBoardContent(PersonalDataBoard.Fishing).metrics.isEmpty())
    }

    @Test
    fun legitimateObjectAndArrayWrappersKeepTheirExistingSupport() = runBlocking {
        for (data in listOf(
            """{"succ_rate":"0.845"}""",
            """[{"succ_rate":"0.845"}]""",
            """{"rows":[{"succ_rate":"0.845"}]}""",
            """{"list":[{"succ_rate":"0.845"}]}""",
            """{"data":[{"succ_rate":"0.845"}]}""",
        )) {
            assertEquals(
                listOf(percent("succ_rate", "84.5")),
                service("fishTotal1" to data).fetchBoardContent(PersonalDataBoard.Fishing).metrics,
            )
        }
        for (wrapper in listOf("rows", "list", "data")) {
            assertTrue(
                service("fishTotal1" to """{"$wrapper":[]}""")
                    .fetchBoardContent(PersonalDataBoard.Fishing).metrics.isEmpty(),
            )
        }
    }

    @Test
    fun malformedSectionReportsPartialFailureWhileExplicitEmptySectionSucceeds() = runBlocking {
        for (payload in listOf(
            """{"code":10000}""",
            """{"code":10000,"data":null}""",
            """{"code":10000,"data":[{"name":"Valid row"},"invalid row"]}""",
        )) {
            val content = serviceWithResponse("fishNum2", payload).fetchBoardContent(PersonalDataBoard.Fishing)
            val section = content.sections.single { it.id == "fish" }

            assertEquals("load_failed", section.error)
            assertTrue(section.entries.isEmpty())
            assertTrue(content.sections.filterNot { it.id == "fish" }.all { it.error == null })
        }
        assertTrue(service().fetchBoardContent(PersonalDataBoard.Fishing).sections.all { it.error == null && it.entries.isEmpty() })
    }

    @Test
    fun ultimateDashboardRejectsMalformedDataButAcceptsExplicitEmptyArray() = runBlocking {
        for (payload in listOf(
            """{"code":10000}""",
            """{"code":10000,"data":null}""",
            """{"code":10000,"data":1}""",
            """{"code":10000,"data":[{"territory_type":968},"invalid row"]}""",
        )) {
            assertMissingPayload { serviceWithResponse("gaoNanFirst1", payload).fetchUltimateDashboard() }
        }
        assertTrue(service().fetchUltimateDashboard().summaries.isEmpty())
    }

    @Test
    fun ultimateDetailMissingDatasetIsAPartialFailureWithoutInventingTeammates() = runBlocking {
        val transport = MetricSemanticsTransport(
            mapOf("gaoNanFirst1" to """[{"territory_type":968,"clear_times":1}]"""),
            mapOf("gaoNanTeam2" to """{"code":10000}"""),
        )
        val service = service(transport)
        val summary = requireNotNull(service.fetchUltimateDashboard().summary(968))

        val detail = service.fetchUltimateEncounterDetail(summary)

        assertTrue(detail.teammates.isEmpty())
        assertEquals(mapOf("team" to "load_failed"), detail.sectionErrors)
    }

    private fun percent(id: String, value: String) = PersonalDataMetric(id, value, PersonalDataMetricUnit.Percent)

    private suspend fun assertMissingPayload(block: suspend () -> Any?) {
        try {
            block()
            fail("Expected missing or malformed data to be rejected")
        } catch (_: PersonalDataException.MissingPayload) {
            // The empty-data state requires an explicit valid payload.
        }
    }

    private fun service(vararg data: Pair<String, String>) = service(MetricSemanticsTransport(data.toMap()))

    private fun serviceWithResponse(endpoint: String, payload: String) =
        service(MetricSemanticsTransport(emptyMap(), mapOf(endpoint to payload)))

    private fun service(transport: RisingStonesHttpClient): PersonalDataApiService = PersonalDataApiService(
        RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
        MetricSemanticsSession,
        temporarySessionId = "metric-fixture",
    )
}

private object MetricSemanticsSession : RisingStonesSessionProvider {
    override val capabilities = setOf(RisingStonesCapability.PersonalData)
    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Authorization", "Fixture token")
    }
}

private class MetricSemanticsTransport(
    private val data: Map<String, String>,
    private val responses: Map<String, String> = emptyMap(),
) : RisingStonesHttpClient {
    val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        val endpoint = request.url.toHttpUrl().pathSegments.last()
        requests += endpoint
        val payload = responses[endpoint] ?: """{"code":10000,"data":${data[endpoint] ?: "[]"}}"""
        return RisingStonesHttpResponse(200, emptyMap(), payload.encodeToByteArray())
    }
}
