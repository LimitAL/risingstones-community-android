package top.cxmeow.risingstones.feature.personaldata.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalDataMilestoneExtractorTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun extractsUltimateFirstClearsAndSnapshotsFromDashboardAndRecords() {
        val clearedAt = Instant.parse("2025-10-01T12:00:00Z")
        val dashboard = UltimateDashboard(
            summaries = listOf(
                UltimateEncounterSummary(968, 3, 20, "绝枪战士", clearedAt, 3600L, 12),
                UltimateEncounterSummary(733, 0, 5, null, null, null, null),
                UltimateEncounterSummary(99999, 1, 1, "骑士", clearedAt, 100L, 0),
            ),
        )
        val batches = PersonalDataMilestoneExtractor.batches(dashboard)
        assertEquals(1, batches.size)
        val milestone = batches.single().milestones.single()
        assertEquals(PersonalDataMilestoneKind.UltimateFirstClear, milestone.kind)
        assertEquals("968", milestone.refId)
        assertEquals(clearedAt, milestone.occurredAt)
        assertEquals("绝枪战士", milestone.detail)
        assertEquals("ultimateFirstClear:968", milestone.id)

        val metrics = PersonalDataMilestoneExtractor.snapshotMetrics(dashboard)
        assertEquals(mapOf("clearedEncounters" to 2.0, "totalClears" to 4.0), metrics)

        val recordBatches = PersonalDataMilestoneExtractor.batches(
            records = listOf(
                PersonalDataUltimateRecord(
                    territoryType = 1122,
                    clearCount = 2,
                    entriesBeforeFirstClear = 10,
                    firstClearJob = "贤者",
                    firstClearAt = UltimateRecordTime.CalendarDate(LocalDate.of(2025, 11, 2)),
                    firstClearDurationSeconds = 4000L,
                    deathsBeforeFirstClear = 50L,
                ),
            ),
            zone = zone,
        )
        assertEquals(
            LocalDate.of(2025, 11, 2).atStartOfDay(zone).toInstant(),
            recordBatches.single().milestones.single().occurredAt,
        )
    }

    @Test
    fun extractsMedalsWithUltimateVariant() {
        val t1 = Instant.parse("2024-05-01T00:00:00Z")
        val t2 = Instant.parse("2025-05-01T00:00:00Z")
        val batches = PersonalDataMilestoneExtractor.batches(
            medals = listOf(
                PersonalDataMedalRecord("3001", "绝境突破", "通关绝龙诗", t1, isUltimateClear = true),
                PersonalDataMedalRecord("3002", "钓皇", "制霸渔场", t2, isUltimateClear = false),
            ),
        )
        val milestones = batches.single().milestones
        assertEquals(listOf("3002", "3001"), milestones.map { it.refId })
        assertEquals(PersonalDataMilestone.ULTIMATE_MEDAL_VARIANT, milestones[1].variant)
        assertEquals(null, milestones[0].variant)
        assertEquals(PersonalDataTimelineCategory.Medal, milestones[0].category)
    }

    @Test
    fun extractsFishingSavageAndGlamourFromBoardContentAndOmitsFailedSections() {
        val fishingContent = PersonalDataBoardContent(
            board = PersonalDataBoard.Fishing,
            metrics = listOf(
                PersonalDataMetric("total_times", "120"),
                PersonalDataMetric("succ_rate", "84.5%"),
            ),
            sections = listOf(
                PersonalDataSection(
                    id = "bigFish",
                    entries = listOf(
                        PersonalDataEntry(
                            "1",
                            "鱼王A",
                            listOf(
                                PersonalDataField("catalog_name", " 鱼王A "),
                                PersonalDataField("log_time", "2026-01-05 12:00:00"),
                            ),
                        ),
                        PersonalDataEntry(
                            "2",
                            "鱼王A",
                            listOf(
                                PersonalDataField("catalog_name", "鱼王A"),
                                PersonalDataField("log_time", "2026-01-02 10:00:00"),
                            ),
                        ),
                    ),
                ),
                PersonalDataSection(id = "achievement", error = "load_failed"),
            ),
        )
        val fishingBatches = PersonalDataMilestoneExtractor.batches(PersonalDataBoard.Fishing, fishingContent, zone = zone)
        // Only bigFish succeeded; achievement failed so no achievement batch is emitted.
        assertEquals(listOf(PersonalDataMilestoneKind.FishKing), fishingBatches.map { it.kind })
        val fishMilestone = fishingBatches.single().milestones.single()
        assertEquals("鱼王A", fishMilestone.refId)
        assertEquals(
            LocalDateTime.of(2026, 1, 2, 10, 0, 0).atZone(zone).toInstant(),
            fishMilestone.occurredAt,
        )
        assertEquals(
            mapOf("total_times" to 120.0, "succ_rate" to 84.5),
            PersonalDataMilestoneExtractor.snapshotMetrics(fishingContent),
        )

        val savageContent = PersonalDataBoardContent(
            board = PersonalDataBoard.Savage,
            metrics = emptyList(),
            sections = listOf(
                PersonalDataSection(
                    id = "territory",
                    entries = listOf(
                        PersonalDataEntry(
                            "s1",
                            "",
                            listOf(
                                PersonalDataField("territory_type", "1226"),
                                PersonalDataField("log_time", "2026-02-01 20:00:00"),
                                PersonalDataField("job_name", "武士"),
                                PersonalDataField("no_limit", "1"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val catalogs = PersonalDataOfficialCatalogs(
            savageRaids = mapOf(1226 to SavageRaidCatalogEntry(1226, "轻量级1", 7)),
            glamour = GlamourCatalogSummary(
                setCount = 1,
                fashionAccessoryCount = 0,
                stainCount = 0,
                sets = listOf(
                    GlamourCatalogSet(
                        mirageSetId = 10,
                        name = "学者套装",
                        iconId = 1,
                        items = listOf(
                            GlamourCatalogSetItem(1, 101, "帽", 1),
                            GlamourCatalogSetItem(2, 102, "衣", 2),
                        ),
                    ),
                ),
            ),
        )
        val savageBatches = PersonalDataMilestoneExtractor.batches(PersonalDataBoard.Savage, savageContent, catalogs, zone)
        val savageMilestone = savageBatches.single().milestones.single()
        assertEquals("1226", savageMilestone.refId)
        assertEquals("轻量级1", savageMilestone.title)
        assertEquals(PersonalDataMilestone.UNRESTRICTED_VARIANT, savageMilestone.variant)

        val glamourContent = PersonalDataBoardContent(
            board = PersonalDataBoard.Glamour,
            metrics = emptyList(),
            sections = listOf(
                PersonalDataSection(
                    id = "fullset",
                    entries = listOf(
                        PersonalDataEntry(
                            "g1",
                            "",
                            listOf(
                                PersonalDataField("setitem", "10"),
                                PersonalDataField("partitem", "101,102"),
                                PersonalDataField("log_time", "2026-03-01 09:00:00"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val glamourBatches = PersonalDataMilestoneExtractor.batches(PersonalDataBoard.Glamour, glamourContent, catalogs, zone)
        assertEquals("学者套装", glamourBatches.single().milestones.single().title)
    }

    @Test
    fun extractsOccultAndDeepDungeonMilestonesAndSnapshotsDeterministically() {
        val occultCatalog = OccultCatalog(
            version = 1,
            schemaVersion = 1,
            publishedAt = "2026-01-01",
            itemIconBaseUrl = "",
            supportJobs = emptyList(),
            itemDirectory = emptyList(),
            weaponStages = listOf(
                OccultWeaponStage(
                    id = "penumbrae",
                    name = "半魂武器",
                    order = 1,
                    items = listOf(OccultCatalogItem(47869, "半魂长剑", 1)),
                ),
            ),
            phaseResources = OccultPhaseResources(emptyList(), emptyList(), emptyList()),
        )
        val occultOverview = ExplorationOverview(
            board = ExplorationBoard.OccultCrescent,
            available = true,
            metrics = listOf(ExplorationField(ExplorationFieldKind.KnowledgeLevel, "20")),
            sections = listOf(
                ExplorationSection(
                    kind = ExplorationSectionKind.AcquiredItems,
                    records = listOf(
                        ExplorationRecord(
                            key = "r1",
                            title = "半魂长剑",
                            itemId = 47869,
                            fields = listOf(ExplorationField(ExplorationFieldKind.FirstAcquiredAt, "2026-04-01 18:00:00")),
                        ),
                    ),
                ),
            ),
        )
        val occultBatches = PersonalDataMilestoneExtractor.batches(occultOverview, occultCatalog = occultCatalog, zone = zone)
        assertEquals(PersonalDataMilestoneKind.OccultWeapon, occultBatches.single().kind)
        assertEquals("47869", occultBatches.single().milestones.single().refId)
        assertEquals("半魂武器", occultBatches.single().milestones.single().detail)

        val ddOverview = ExplorationOverview(
            board = ExplorationBoard.DeepDungeon,
            available = true,
            metrics = emptyList(),
            sections = listOf(
                ExplorationSection(
                    kind = ExplorationSectionKind.Challenges,
                    records = listOf(
                        ExplorationRecord(
                            key = "c1",
                            title = "",
                            fields = listOf(
                                ExplorationField(ExplorationFieldKind.Solo, "1"),
                                ExplorationField(ExplorationFieldKind.ClassJob, "绘灵法师"),
                                ExplorationField(ExplorationFieldKind.FirstClearAt, "2026-04-05 15:00:00"),
                                ExplorationField(ExplorationFieldKind.Clears, "2"),
                            ),
                        ),
                        ExplorationRecord(
                            key = "c2",
                            title = "",
                            fields = listOf(
                                ExplorationField(ExplorationFieldKind.Solo, "0"),
                                ExplorationField(ExplorationFieldKind.Clears, "3"),
                            ),
                        ),
                    ),
                ),
                ExplorationSection(
                    kind = ExplorationSectionKind.Achievements,
                    records = listOf(
                        ExplorationRecord(
                            key = "a1",
                            title = "",
                            achievementId = 3811,
                            fields = listOf(ExplorationField(ExplorationFieldKind.RecordedAt, "2026-04-05 15:00:00")),
                        ),
                    ),
                ),
            ),
        )
        val ddBatches = PersonalDataMilestoneExtractor.batches(
            ddOverview,
            deepDungeonCatalog = DeepDungeonCatalog.bundledDefault,
            zone = zone,
        )
        assertEquals(
            listOf(PersonalDataMilestoneKind.DeepDungeonFirstClear, PersonalDataMilestoneKind.DeepDungeonAchievement),
            ddBatches.map { it.kind },
        )
        assertEquals("solo", ddBatches[0].milestones.single().refId)
        assertEquals("绘灵法师", ddBatches[0].milestones.single().detail)
        assertEquals("3811", ddBatches[1].milestones.single().refId)
        assertEquals("朝圣交错路的探索者6", ddBatches[1].milestones.single().title)
        assertEquals("成功突破朝圣交错路第100朝圣路。", ddBatches[1].milestones.single().detail)

        val ddMetrics = PersonalDataMilestoneExtractor.snapshotMetrics(ddOverview)
        assertEquals(2.0, ddMetrics["solo_clear_times"]!!, 0.0)
        assertEquals(3.0, ddMetrics["party_clear_times"]!!, 0.0)
        assertEquals(5.0, ddMetrics["total_clear_times"]!!, 0.0)
        assertTrue(PersonalDataMilestoneKind.entries.size == 9)
    }
}
