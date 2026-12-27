package top.cxmeow.risingstones.feature.personaldata.domain

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/**
 * Deterministic, pure-Kotlin extractor that turns loaded board data into journal
 * [PersonalDataMilestoneBatch] entries and daily [PersonalDataSnapshot] metric maps.
 *
 * Batches are omitted whenever a required section failed or a required catalog is absent
 * so incomplete reads are never recorded as empty.
 */
object PersonalDataMilestoneExtractor {
    private val defaultZone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val officialDateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)
    private val officialDateMinuteFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT)

    // MARK: - Milestones

    fun batches(dashboard: UltimateDashboard): List<PersonalDataMilestoneBatch> {
        val milestones = dashboard.summaries.mapNotNull { summary ->
            val clearedAt = summary.firstClearAt ?: return@mapNotNull null
            if (summary.clearTimes <= 0) return@mapNotNull null
            if (UltimateEncounterCatalog.find(summary.territoryType) == null) return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.UltimateFirstClear,
                refId = summary.territoryType.toString(),
                occurredAt = clearedAt,
                title = null,
                detail = summary.firstClearJobName?.nonEmptyValue(),
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.UltimateFirstClear,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    fun batches(
        records: List<PersonalDataUltimateRecord>,
        zone: ZoneId = defaultZone,
    ): List<PersonalDataMilestoneBatch> {
        val milestones = records.mapNotNull { record ->
            val clearCount = record.clearCount ?: return@mapNotNull null
            if (clearCount <= 0L) return@mapNotNull null
            val clearedAt = ultimateInstant(record.firstClearAt, zone) ?: return@mapNotNull null
            if (UltimateEncounterCatalog.find(record.territoryType) == null) return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.UltimateFirstClear,
                refId = record.territoryType.toString(),
                occurredAt = clearedAt,
                title = null,
                detail = record.firstClearJob?.nonEmptyValue(),
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.UltimateFirstClear,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    fun batches(medals: List<PersonalDataMedalRecord>): List<PersonalDataMilestoneBatch> {
        val milestones = medals.mapNotNull { medal ->
            val refId = medal.achievementId.nonEmptyValue() ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.Medal,
                refId = refId,
                occurredAt = medal.achievedAt,
                title = medal.name.nonEmptyValue(),
                detail = medal.detail?.nonEmptyValue(),
                variant = if (medal.isUltimateClear) PersonalDataMilestone.ULTIMATE_MEDAL_VARIANT else null,
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.Medal,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    fun batches(
        board: PersonalDataBoard,
        content: PersonalDataBoardContent,
        catalogs: PersonalDataOfficialCatalogs = PersonalDataOfficialCatalogs(),
        zone: ZoneId = defaultZone,
    ): List<PersonalDataMilestoneBatch> = when (board) {
        PersonalDataBoard.Fishing -> buildList {
            content.loadedEntries("bigFish")?.let { add(fishKings(it, zone)) }
            content.loadedEntries("achievement")?.let { add(fishingAchievements(it, zone)) }
        }
        PersonalDataBoard.Savage -> buildList {
            val entries = content.loadedEntries("territory")
            if (entries != null && catalogs.savageRaids.isNotEmpty()) {
                add(savageClears(entries, catalogs.savageRaids, zone))
            }
        }
        PersonalDataBoard.Glamour -> buildList {
            val entries = content.loadedEntries("fullset")
            val glamour = catalogs.glamour
            if (entries != null && glamour != null && glamour.sets.isNotEmpty()) {
                add(glamourFullsets(entries, glamour, zone))
            }
        }
        PersonalDataBoard.Frontline, PersonalDataBoard.Ultimate -> emptyList()
    }

    fun batches(
        overview: ExplorationOverview,
        occultCatalog: OccultCatalog? = null,
        deepDungeonCatalog: DeepDungeonCatalog? = null,
        zone: ZoneId = defaultZone,
    ): List<PersonalDataMilestoneBatch> = when (overview.board) {
        ExplorationBoard.OccultCrescent -> buildList {
            val items = overview.loadedRecords(ExplorationSectionKind.AcquiredItems)
            if (items != null && occultCatalog != null) {
                add(occultWeapons(items, occultCatalog, zone))
            }
        }
        ExplorationBoard.DeepDungeon -> buildList {
            overview.loadedRecords(ExplorationSectionKind.Challenges)?.let {
                add(deepDungeonFirstClears(it, zone))
            }
            overview.loadedRecords(ExplorationSectionKind.Achievements)?.let {
                add(deepDungeonAchievements(it, deepDungeonCatalog, zone))
            }
        }
    }

    fun fishingBatches(
        bigFish: List<PersonalDataFishCatch>?,
        achievements: List<PersonalDataAchievementRecord>?,
        achievementCatalog: List<PersonalDataAchievementCatalogEntry> = emptyList(),
    ): List<PersonalDataMilestoneBatch> = buildList {
        if (bigFish != null) {
            val firstCatches = linkedMapOf<String, Instant>()
            for (record in bigFish) {
                val name = record.name.trim()
                val caughtAt = record.caughtAt ?: continue
                if (name.isEmpty()) continue
                val current = firstCatches[name]
                if (current == null || caughtAt.isBefore(current)) {
                    firstCatches[name] = caughtAt
                }
            }
            val milestones = firstCatches.map { (name, caughtAt) ->
                PersonalDataMilestone(
                    kind = PersonalDataMilestoneKind.FishKing,
                    refId = name,
                    occurredAt = caughtAt,
                    title = name,
                )
            }
            add(
                PersonalDataMilestoneBatch(
                    kind = PersonalDataMilestoneKind.FishKing,
                    milestones = milestones.sortedWith(milestoneOrder),
                ),
            )
        }
        if (achievements != null) {
            val catalogById = achievementCatalog.associateBy { it.achievementId }
            val milestones = achievements.mapNotNull { record ->
                val obtainedAt = record.obtainedAt ?: return@mapNotNull null
                val catalog = catalogById[record.achievementId]
                val name = record.name?.nonEmptyValue() ?: catalog?.name?.nonEmptyValue()
                val detail = record.detail?.nonEmptyValue() ?: catalog?.detail?.nonEmptyValue()
                PersonalDataMilestone(
                    kind = PersonalDataMilestoneKind.FishingAchievement,
                    refId = record.achievementId.toString(),
                    occurredAt = obtainedAt,
                    title = name,
                    detail = detail,
                )
            }
            add(
                PersonalDataMilestoneBatch(
                    kind = PersonalDataMilestoneKind.FishingAchievement,
                    milestones = milestones.sortedWith(milestoneOrder),
                ),
            )
        }
    }

    fun savageBatches(
        raids: List<PersonalDataSavageClear>?,
        catalog: Map<Int, SavageRaidCatalogEntry>,
    ): List<PersonalDataMilestoneBatch> {
        if (raids == null || catalog.isEmpty()) return emptyList()
        val firstByTerritory = linkedMapOf<Int, PersonalDataSavageClear>()
        for (record in raids) {
            if (!firstByTerritory.containsKey(record.territoryId)) {
                firstByTerritory[record.territoryId] = record
            }
        }
        val milestones = firstByTerritory.values.mapNotNull { record ->
            val raid = catalog[record.territoryId] ?: return@mapNotNull null
            val clearedAt = record.clearedAt ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.SavageClear,
                refId = record.territoryId.toString(),
                occurredAt = clearedAt,
                title = raid.name,
                detail = record.jobName?.nonEmptyValue(),
                variant = if (record.supportsUnrestricted == true) PersonalDataMilestone.UNRESTRICTED_VARIANT else null,
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.SavageClear,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    fun glamourBatches(
        sets: List<PersonalDataGlamourSetRecord>?,
        catalog: GlamourCatalogSummary?,
    ): List<PersonalDataMilestoneBatch> {
        if (sets == null || catalog == null || catalog.sets.isEmpty()) return emptyList()
        val recordsBySetId = sets.groupBy { it.setId }
        val milestones = catalog.sets.mapNotNull { catalogSet ->
            val expectedCount = catalogSet.items.count { it.itemId != 0 }
            if (expectedCount <= 0) return@mapNotNull null
            val matchingRecord = recordsBySetId[catalogSet.mirageSetId].orEmpty()
                .firstOrNull { !it.hasInvalidItemIds && it.itemIds.size >= expectedCount }
                ?: return@mapNotNull null
            val completedAt = matchingRecord.recordedAt ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.GlamourFullset,
                refId = catalogSet.mirageSetId.toString(),
                occurredAt = completedAt,
                title = catalogSet.name,
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.GlamourFullset,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    fun occultBatches(
        items: List<PhantomWeaponItemRecord>?,
        catalog: OccultCatalog?,
        zone: ZoneId = defaultZone,
    ): List<PersonalDataMilestoneBatch> {
        if (items == null || catalog == null) return emptyList()
        val weapons = buildWeaponLookup(catalog)
        val milestones = items.mapNotNull { record ->
            val itemId = record.itemId ?: return@mapNotNull null
            val weapon = weapons[itemId] ?: return@mapNotNull null
            val obtainedAt = phantomInstant(record.firstAcquiredAt, zone) ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.OccultWeapon,
                refId = itemId.toString(),
                occurredAt = obtainedAt,
                title = weapon.first,
                detail = weapon.second.nonEmptyValue(),
            )
        }
        return listOf(
            PersonalDataMilestoneBatch(
                kind = PersonalDataMilestoneKind.OccultWeapon,
                milestones = milestones.sortedWith(milestoneOrder),
            ),
        )
    }

    // MARK: - Section entry extractors

    private fun fishKings(
        entries: List<PersonalDataEntry>,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val firstCatches = linkedMapOf<String, Instant>()
        for (entry in entries) {
            val name = (entry.fieldValue("catalog_name")?.nonEmptyValue() ?: entry.title).trim()
            if (name.isEmpty()) continue
            val caughtAt = parseDate(entry.fieldValue("log_time"), zone) ?: continue
            val current = firstCatches[name]
            if (current == null || caughtAt.isBefore(current)) {
                firstCatches[name] = caughtAt
            }
        }
        val milestones = firstCatches.map { (name, caughtAt) ->
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.FishKing,
                refId = name,
                occurredAt = caughtAt,
                title = name,
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.FishKing,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun fishingAchievements(
        entries: List<PersonalDataEntry>,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val milestones = entries.mapNotNull { entry ->
            val name = entry.fieldValue("achieve_name")?.nonEmptyValue() ?: entry.title.nonEmptyValue()
                ?: return@mapNotNull null
            val earnedAt = parseDate(entry.fieldValue("log_time"), zone) ?: return@mapNotNull null
            val refId = entry.fieldValue("achieve_id")?.nonEmptyValue() ?: name
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.FishingAchievement,
                refId = refId,
                occurredAt = earnedAt,
                title = name,
                detail = entry.fieldValue("achieve_detail")?.nonEmptyValue(),
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.FishingAchievement,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun savageClears(
        entries: List<PersonalDataEntry>,
        raids: Map<Int, SavageRaidCatalogEntry>,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val firstByInstance = linkedMapOf<Int, PersonalDataEntry>()
        for (entry in entries) {
            val instanceId = entry.fieldValue("territory_type")?.toIntOrNull() ?: continue
            if (!firstByInstance.containsKey(instanceId)) {
                firstByInstance[instanceId] = entry
            }
        }
        val milestones = firstByInstance.mapNotNull { (instanceId, entry) ->
            val raid = raids[instanceId] ?: return@mapNotNull null
            val clearedAt = parseDate(entry.fieldValue("log_time"), zone) ?: return@mapNotNull null
            val unrestricted = entry.fieldValue("no_limit")?.trim() == "1"
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.SavageClear,
                refId = instanceId.toString(),
                occurredAt = clearedAt,
                title = raid.name,
                detail = entry.fieldValue("job_name")?.nonEmptyValue(),
                variant = if (unrestricted) PersonalDataMilestone.UNRESTRICTED_VARIANT else null,
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.SavageClear,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun glamourFullsets(
        entries: List<PersonalDataEntry>,
        catalog: GlamourCatalogSummary,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val bySetId = linkedMapOf<Int, PersonalDataEntry>()
        for (entry in entries) {
            val setId = entry.fieldValue("setitem")?.toIntOrNull() ?: continue
            if (!bySetId.containsKey(setId)) {
                bySetId[setId] = entry
            }
        }
        val milestones = catalog.sets.mapNotNull { catalogSet ->
            val expectedCount = catalogSet.items.count { it.itemId != 0 }
            if (expectedCount <= 0) return@mapNotNull null
            val entry = bySetId[catalogSet.mirageSetId] ?: return@mapNotNull null
            val parts = entry.fieldValue("partitem")
                ?.split(',')
                ?.mapNotNull { it.trim().toIntOrNull()?.takeIf { id -> id > 0 } }
                ?.toSet()
                .orEmpty()
            if (parts.size < expectedCount) return@mapNotNull null
            val completedAt = parseDate(entry.fieldValue("log_time"), zone) ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.GlamourFullset,
                refId = catalogSet.mirageSetId.toString(),
                occurredAt = completedAt,
                title = catalogSet.name,
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.GlamourFullset,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun occultWeapons(
        records: List<ExplorationRecord>,
        catalog: OccultCatalog,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val weapons = buildWeaponLookup(catalog)
        val milestones = records.mapNotNull { record ->
            val itemId = record.itemId
                ?: record.detailValue("catalog_id")?.toIntOrNull()
                ?: return@mapNotNull null
            val weapon = weapons[itemId] ?: return@mapNotNull null
            val obtainedAt = parseDate(
                record.fieldValue(ExplorationFieldKind.FirstAcquiredAt)
                    ?: record.detailValue("first_time"),
                zone,
            ) ?: return@mapNotNull null
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.OccultWeapon,
                refId = itemId.toString(),
                occurredAt = obtainedAt,
                title = weapon.first,
                detail = weapon.second.nonEmptyValue(),
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.OccultWeapon,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun deepDungeonFirstClears(
        records: List<ExplorationRecord>,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val milestones = records.mapNotNull { record ->
            val clearedAt = parseDate(
                record.fieldValue(ExplorationFieldKind.FirstClearAt)
                    ?: record.detailValue("first_time"),
                zone,
            ) ?: return@mapNotNull null
            val isSolo = (record.fieldValue(ExplorationFieldKind.Solo) ?: record.detailValue("is_solo")) == "1"
            val job = (record.fieldValue(ExplorationFieldKind.ClassJob) ?: record.detailValue("class_job"))
                ?.nonEmptyValue()
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.DeepDungeonFirstClear,
                refId = if (isSolo) "solo" else "party",
                occurredAt = clearedAt,
                title = null,
                detail = job,
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.DeepDungeonFirstClear,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    private fun deepDungeonAchievements(
        records: List<ExplorationRecord>,
        catalog: DeepDungeonCatalog?,
        zone: ZoneId,
    ): PersonalDataMilestoneBatch {
        val catalogById = catalog?.achievementsById.orEmpty()
        val milestones = records.mapNotNull { record ->
            val achieveId = record.achievementId?.toString()
                ?: record.detailValue("achieve_id")?.nonEmptyValue()
                ?: return@mapNotNull null
            val achievedAt = parseDate(
                record.detailValue("achieve_time")
                    ?: record.fieldValue(ExplorationFieldKind.RecordedAt)
                    ?: record.detailValue("log_time"),
                zone,
            ) ?: return@mapNotNull null
            val catalogEntry = achieveId.toIntOrNull()?.let { catalogById[it] }
            val name = record.fieldValue(ExplorationFieldKind.AchievementName)?.nonEmptyValue()
                ?: record.detailValue("achieve_name")?.nonEmptyValue()
                ?: record.title.nonEmptyValue()
                ?: catalogEntry?.name
            val detail = record.detailValue("achieve_detail")?.nonEmptyValue() ?: catalogEntry?.detail
            PersonalDataMilestone(
                kind = PersonalDataMilestoneKind.DeepDungeonAchievement,
                refId = achieveId,
                occurredAt = achievedAt,
                title = name,
                detail = detail,
            )
        }
        return PersonalDataMilestoneBatch(
            kind = PersonalDataMilestoneKind.DeepDungeonAchievement,
            milestones = milestones.sortedWith(milestoneOrder),
        )
    }

    // MARK: - Snapshots

    fun snapshotMetrics(content: PersonalDataBoardContent): Map<String, Double> {
        val metrics = linkedMapOf<String, Double>()
        for (metric in content.metrics) {
            if (metric.id == "gc_id") continue
            val raw = metric.value.replace("%", "").replace(",", "").trim()
            val number = raw.toDoubleOrNull()
            if (number != null && number.isFinite()) {
                metrics[metric.id] = number
            }
        }
        return metrics
    }

    fun snapshotMetrics(overview: ExplorationOverview): Map<String, Double> {
        val metrics = linkedMapOf<String, Double>()
        for (field in overview.metrics) {
            val raw = field.value.replace("%", "").replace(",", "").trim()
            val number = raw.toDoubleOrNull()
            if (number != null && number.isFinite()) {
                metrics[field.kind.name] = number
            }
        }
        if (overview.board == ExplorationBoard.DeepDungeon) {
            val challenges = overview.loadedRecords(ExplorationSectionKind.Challenges).orEmpty()
            var soloClears: Double? = null
            var partyClears: Double? = null
            for (record in challenges) {
                val clears = record.fieldValue(ExplorationFieldKind.Clears)
                    ?.replace(",", "")
                    ?.trim()
                    ?.toDoubleOrNull()
                    ?.takeIf(Double::isFinite)
                    ?: continue
                val isSolo = record.fieldValue(ExplorationFieldKind.Solo) == "1"
                if (isSolo) soloClears = (soloClears ?: 0.0) + clears
                else partyClears = (partyClears ?: 0.0) + clears
            }
            if (soloClears != null) metrics["solo_clear_times"] = soloClears
            if (partyClears != null) metrics["party_clear_times"] = partyClears
            if (soloClears != null || partyClears != null) {
                metrics["total_clear_times"] = (soloClears ?: 0.0) + (partyClears ?: 0.0)
            }
        }
        return metrics
    }

    fun snapshotMetrics(dashboard: UltimateDashboard): Map<String, Double> = mapOf(
        "clearedEncounters" to dashboard.summaries.count { it.clearTimes > 0 }.toDouble(),
        "totalClears" to dashboard.totalClears.toDouble(),
    )

    fun snapshotMetrics(records: List<PersonalDataUltimateRecord>): Map<String, Double> {
        val distinct = records.distinctBy { it.territoryType }
        return mapOf(
            "clearedEncounters" to distinct.count { (it.clearCount ?: 0L) > 0L }.toDouble(),
            "totalClears" to distinct.sumOf { (it.clearCount ?: 0L).coerceAtLeast(0L) }.toDouble(),
        )
    }

    // MARK: - Helpers

    private val milestoneOrder = compareByDescending<PersonalDataMilestone> { it.occurredAt }
        .thenBy { it.kind.rawValue }
        .thenBy { it.refId }

    private fun buildWeaponLookup(catalog: OccultCatalog): Map<Int, Pair<String, String>> {
        val weapons = linkedMapOf<Int, Pair<String, String>>()
        for (stage in catalog.weaponStages) {
            for (item in stage.items) {
                if (!weapons.containsKey(item.itemId)) {
                    weapons[item.itemId] = item.name to stage.name
                }
            }
        }
        return weapons
    }

    private fun PersonalDataBoardContent.loadedEntries(sectionId: String): List<PersonalDataEntry>? {
        val section = sections.firstOrNull { it.id == sectionId } ?: return null
        if (section.error != null) return null
        return section.entries
    }

    private fun ExplorationOverview.loadedRecords(kind: ExplorationSectionKind): List<ExplorationRecord>? {
        val section = sections.firstOrNull { it.kind == kind } ?: return null
        if (section.failure != null || !section.hasSnapshot) return null
        return section.records
    }

    private fun PersonalDataEntry.fieldValue(key: String): String? =
        fields.firstOrNull { it.key == key }?.value

    private fun ExplorationRecord.fieldValue(kind: ExplorationFieldKind): String? =
        fields.firstOrNull { it.kind == kind }?.value

    private fun ExplorationRecord.detailValue(key: String): String? =
        detailFields.firstOrNull { it.key == key }?.value

    private fun String.nonEmptyValue(): String? = trim().takeIf(String::isNotEmpty)

    private fun ultimateInstant(time: UltimateRecordTime?, zone: ZoneId): Instant? = try {
        when (time) {
            is UltimateRecordTime.CalendarDate -> time.value.atStartOfDay(zone).toInstant()
            is UltimateRecordTime.LocalTime -> time.value.atZone(zone).toInstant()
            is UltimateRecordTime.OffsetTime -> time.value
            null -> null
        }
    } catch (_: DateTimeException) {
        null
    }

    private fun phantomInstant(time: PhantomWeaponRecordTime?, zone: ZoneId): Instant? = try {
        when (time) {
            is PhantomWeaponRecordTime.CalendarDate -> time.value.atStartOfDay(zone).toInstant()
            is PhantomWeaponRecordTime.LocalTime -> time.value.atZone(zone).toInstant()
            is PhantomWeaponRecordTime.OffsetTime -> time.value
            null -> null
        }
    } catch (_: DateTimeException) {
        null
    }

    internal fun parseDate(raw: String?, zone: ZoneId = defaultZone): Instant? {
        val value = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val parsers = listOf<() -> Instant>(
            { Instant.parse(value) },
            { OffsetDateTime.parse(value).toInstant() },
            { LocalDateTime.parse(value, officialDateTimeFormatter).atZone(zone).toInstant() },
            { LocalDateTime.parse(value, officialDateMinuteFormatter).atZone(zone).toInstant() },
            { LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).atZone(zone).toInstant() },
            { LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay(zone).toInstant() },
        )
        for (parse in parsers) {
            try {
                return parse()
            } catch (_: DateTimeParseException) {
            } catch (_: DateTimeException) {
            }
        }
        return null
    }
}
