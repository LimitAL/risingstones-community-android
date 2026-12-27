package top.cxmeow.risingstones.feature.personaldata.domain

import java.time.Instant

/**
 * All 7 Personal Data boards covered by the local journal and timeline.
 */
enum class PersonalDataJournalBoard(val wireValue: String) {
    Ultimate("ultimate"),
    Frontline("frontline"),
    Fishing("fishing"),
    Savage("savage"),
    Occult("occult"),
    Glamour("glamour"),
    DeepDungeon("deepDungeon");

    fun toPersonalDataBoard(): PersonalDataBoard? = when (this) {
        Frontline -> PersonalDataBoard.Frontline
        Ultimate -> PersonalDataBoard.Ultimate
        Fishing -> PersonalDataBoard.Fishing
        Savage -> PersonalDataBoard.Savage
        Glamour -> PersonalDataBoard.Glamour
        Occult, DeepDungeon -> null
    }

    fun toExplorationBoard(): ExplorationBoard? = when (this) {
        Occult -> ExplorationBoard.OccultCrescent
        DeepDungeon -> ExplorationBoard.DeepDungeon
        Frontline, Ultimate, Fishing, Savage, Glamour -> null
    }

    companion object {
        /** Display order matching iOS `PersonalDataBoard.visibleBoards`. */
        val visibleBoards: List<PersonalDataJournalBoard> = listOf(
            Ultimate,
            Frontline,
            Fishing,
            Savage,
            Occult,
            Glamour,
            DeepDungeon,
        )

        fun fromBoard(board: PersonalDataBoard): PersonalDataJournalBoard = when (board) {
            PersonalDataBoard.Frontline -> Frontline
            PersonalDataBoard.Ultimate -> Ultimate
            PersonalDataBoard.Fishing -> Fishing
            PersonalDataBoard.Savage -> Savage
            PersonalDataBoard.Glamour -> Glamour
        }

        fun fromExplorationBoard(board: ExplorationBoard): PersonalDataJournalBoard = when (board) {
            ExplorationBoard.OccultCrescent -> Occult
            ExplorationBoard.DeepDungeon -> DeepDungeon
        }
    }
}

/**
 * Milestone kinds persisted in the local personal data journal.
 * Raw values are persisted and must remain stable across releases.
 */
enum class PersonalDataMilestoneKind(val rawValue: String) {
    UltimateFirstClear("ultimateFirstClear"),
    SavageClear("savageClear"),
    FishKing("fishKing"),
    FishingAchievement("fishingAchievement"),
    GlamourFullset("glamourFullset"),
    OccultWeapon("occultWeapon"),
    DeepDungeonFirstClear("deepDungeonFirstClear"),
    DeepDungeonAchievement("deepDungeonAchievement"),
    Medal("medal");

    val board: PersonalDataJournalBoard?
        get() = when (this) {
            UltimateFirstClear -> PersonalDataJournalBoard.Ultimate
            SavageClear -> PersonalDataJournalBoard.Savage
            FishKing, FishingAchievement -> PersonalDataJournalBoard.Fishing
            GlamourFullset -> PersonalDataJournalBoard.Glamour
            OccultWeapon -> PersonalDataJournalBoard.Occult
            DeepDungeonFirstClear, DeepDungeonAchievement -> PersonalDataJournalBoard.DeepDungeon
            Medal -> null
        }

    val category: PersonalDataTimelineCategory
        get() = board?.let(PersonalDataTimelineCategory::Board) ?: PersonalDataTimelineCategory.Medal

    companion object {
        fun kinds(board: PersonalDataJournalBoard): List<PersonalDataMilestoneKind> =
            entries.filter { it.board == board }

        /** Boards that produce dated milestones in the timeline (Frontline has none). */
        val timelineBoards: List<PersonalDataJournalBoard>
            get() = PersonalDataJournalBoard.visibleBoards.filter { kinds(it).isNotEmpty() }
    }
}

/**
 * Timeline category filter: one entry per milestone-bearing board plus [Medal].
 */
sealed interface PersonalDataTimelineCategory {
    val id: String
    val board: PersonalDataJournalBoard?

    data class Board(override val board: PersonalDataJournalBoard) : PersonalDataTimelineCategory {
        override val id: String get() = board.wireValue
    }

    data object Medal : PersonalDataTimelineCategory {
        override val id: String = "medal"
        override val board: PersonalDataJournalBoard? = null
    }

    companion object {
        val timelineCategories: List<PersonalDataTimelineCategory>
            get() = PersonalDataMilestoneKind.timelineBoards.map(::Board) + Medal
    }
}

/**
 * Dated milestone recorded locally from user-initiated personal data reads.
 */
data class PersonalDataMilestone(
    val kind: PersonalDataMilestoneKind,
    val refId: String,
    val occurredAt: Instant,
    val title: String? = null,
    val detail: String? = null,
    val variant: String? = null,
    val firstSeenAt: Instant = Instant.MIN,
) {
    val id: String get() = "${kind.rawValue}:$refId"
    val board: PersonalDataJournalBoard? get() = kind.board
    val category: PersonalDataTimelineCategory get() = kind.category

    companion object {
        const val UNRESTRICTED_VARIANT: String = "unrestricted"
        const val ULTIMATE_MEDAL_VARIANT: String = "ultimateMedal"
    }
}

/**
 * Complete extracted milestone batch for one [PersonalDataMilestoneKind].
 */
data class PersonalDataMilestoneBatch(
    val kind: PersonalDataMilestoneKind,
    val milestones: List<PersonalDataMilestone>,
)

/**
 * Sync timestamps for one milestone kind within a [PersonalDataJournalScope].
 */
data class PersonalDataKindSync(
    val firstSyncedAt: Instant,
    val lastSyncedAt: Instant,
)

/**
 * Daily primary metrics snapshot for one board.
 */
data class PersonalDataSnapshot(
    val board: PersonalDataJournalBoard,
    val day: String,
    val capturedAt: Instant,
    val metrics: Map<String, Double>,
)

/**
 * Character medal record input for extracting [PersonalDataMilestoneKind.Medal] milestones.
 */
data class PersonalDataMedalRecord(
    val achievementId: String,
    val name: String,
    val detail: String? = null,
    val achievedAt: Instant,
    val isUltimateClear: Boolean = false,
)

/**
 * Ownership scope for journal entries: Daoyu identity key + Rising Stones character key.
 */
data class PersonalDataJournalScope(
    val identityKey: String,
    val characterKey: String,
) {
    val key: String get() = "$identityKey|$characterKey"

    companion object {
        fun createOrNull(identityKey: String?, identity: PersonalDataIdentity?): PersonalDataJournalScope? {
            if (identityKey.isNullOrBlank() || identity == null) return null
            val name = identity.characterName.trim()
            if (name.isEmpty()) return null
            val group = identity.groupName.trim()
            return PersonalDataJournalScope(
                identityKey = identityKey,
                characterKey = "$name@$group",
            )
        }
    }
}

/**
 * Local journal persistence contract for milestones and daily board metric snapshots.
 */
interface PersonalDataJournal {
    fun latestScope(identityKey: String): PersonalDataJournalScope?
    fun milestones(scope: PersonalDataJournalScope): List<PersonalDataMilestone>
    fun syncStates(scope: PersonalDataJournalScope): Map<PersonalDataMilestoneKind, PersonalDataKindSync>
    fun record(batches: List<PersonalDataMilestoneBatch>, scope: PersonalDataJournalScope, at: Instant)
    fun recordSnapshot(
        board: PersonalDataJournalBoard,
        metrics: Map<String, Double>,
        scope: PersonalDataJournalScope,
        at: Instant,
    )
    fun snapshots(board: PersonalDataJournalBoard, scope: PersonalDataJournalScope): List<PersonalDataSnapshot>
}
