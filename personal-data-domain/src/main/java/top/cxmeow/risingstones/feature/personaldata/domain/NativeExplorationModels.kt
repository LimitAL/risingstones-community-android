package top.cxmeow.risingstones.feature.personaldata.domain

/** OfficialWeb remains the default; native queries follow the Apple client's reviewed contract. */
enum class ExplorationQueryProfile { OfficialWeb, AstriaNative }
enum class DeepDungeonType(val wireValue: String) { DD1("dd1"), DD2("dd2"), DD3("dd3"), DD4("dd4") }
data class ExplorationQuery(
    val profile: ExplorationQueryProfile = ExplorationQueryProfile.OfficialWeb,
    val deepDungeonType: DeepDungeonType = DeepDungeonType.DD4,
)

/** Board overview numbers from `getMKDTotal1`; values keep the server text. */
data class OccultCrescentSummary(
    val knowledgeLevel: String?,
    val criticalEncounters: String?,
    val fates: String?,
    val silverCoins: String?,
    val goldCoins: String?,
    val whiteSilverCoins: String?,
    val whiteGoldCoins: String?,
)

/**
 * Board overview numbers from `getDDTerr1`. Clears come from the row whose `is_solo` is 1 (solo) or
 * 0 (party), zero when that row is absent; the levels are the highest across all rows.
 */
data class DeepDungeonSummary(
    val soloClears: Int,
    val partyClears: Int,
    val weaponLevel: Int?,
    val armorLevel: Int?,
)

/** Optional extension: existing hosts and test services retain their original behavior. */
interface PersonalDataNativeExplorationService : PersonalDataExplorationService {
    suspend fun fetchExplorationOverview(board: ExplorationBoard, query: ExplorationQuery): ExplorationOverview
    suspend fun fetchExplorationHistory(board: ExplorationBoard, section: ExplorationSectionKind, query: ExplorationQuery): ExplorationSection

    /**
     * Overview numbers only, null when there is no record. The default derives them from the full
     * overview; implementations should override it with a single endpoint read.
     */
    suspend fun fetchOccultCrescentSummary(): OccultCrescentSummary? =
        occultCrescentSummaryOf(
            summaryOverviewRecords(
                fetchExplorationOverview(ExplorationBoard.OccultCrescent, ExplorationQuery(ExplorationQueryProfile.AstriaNative)),
            ),
        )

    /** See [fetchOccultCrescentSummary]. */
    suspend fun fetchDeepDungeonSummary(type: DeepDungeonType): DeepDungeonSummary? =
        deepDungeonSummaryOf(
            summaryOverviewRecords(
                fetchExplorationOverview(ExplorationBoard.DeepDungeon, ExplorationQuery(ExplorationQueryProfile.AstriaNative, type)),
            ),
        )
}

/** A failed overview section must not read as "no record". */
private fun summaryOverviewRecords(overview: ExplorationOverview): List<ExplorationRecord> {
    if (!overview.available) return emptyList()
    val section = overview.sections.firstOrNull {
        it.kind == ExplorationSectionKind.Overview || it.kind == ExplorationSectionKind.Challenges
    } ?: throw ExplorationException.InvalidResponse
    when (section.failure) {
        null -> return section.records
        ExplorationFailure.InvalidResponse -> throw ExplorationException.InvalidResponse
        ExplorationFailure.Network, ExplorationFailure.Business -> throw ExplorationException.Network
    }
}

/** Builds the Occult Crescent summary from `getMKDTotal1` records; the first row is authoritative. */
fun occultCrescentSummaryOf(records: List<ExplorationRecord>): OccultCrescentSummary? {
    val fields = records.firstOrNull()?.fields.orEmpty()
    fun value(kind: ExplorationFieldKind) = fields.firstOrNull { it.kind == kind }?.value
    val summary = OccultCrescentSummary(
        value(ExplorationFieldKind.KnowledgeLevel),
        value(ExplorationFieldKind.CriticalEncounters),
        value(ExplorationFieldKind.Fates),
        value(ExplorationFieldKind.SilverCoins),
        value(ExplorationFieldKind.GoldCoins),
        value(ExplorationFieldKind.WhiteSilverCoins),
        value(ExplorationFieldKind.WhiteGoldCoins),
    )
    return summary.takeUnless { it == OccultCrescentSummary(null, null, null, null, null, null, null) }
}

/** Builds the Deep Dungeon summary from `getDDTerr1` records, keyed by each row's `is_solo`. */
fun deepDungeonSummaryOf(records: List<ExplorationRecord>): DeepDungeonSummary? {
    if (records.isEmpty()) return null
    fun ExplorationRecord.solo() = fields.firstOrNull { it.kind == ExplorationFieldKind.Solo }?.value
        ?: detailFields.firstOrNull { it.key == "is_solo" }?.value
    fun ExplorationRecord.number(kind: ExplorationFieldKind) =
        fields.firstOrNull { it.kind == kind }?.value?.toIntOrNull()
    fun clears(solo: String) =
        records.firstOrNull { it.solo() == solo }?.number(ExplorationFieldKind.Clears) ?: 0
    return DeepDungeonSummary(
        soloClears = clears("1"),
        partyClears = clears("0"),
        weaponLevel = records.mapNotNull { it.number(ExplorationFieldKind.WeaponLevel) }.maxOrNull(),
        armorLevel = records.mapNotNull { it.number(ExplorationFieldKind.ArmorLevel) }.maxOrNull(),
    )
}
