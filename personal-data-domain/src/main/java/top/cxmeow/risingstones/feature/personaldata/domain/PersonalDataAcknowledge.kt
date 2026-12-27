package top.cxmeow.risingstones.feature.personaldata.domain

/**
 * Board identifiers accepted by Rising Stones `GET api/home/sysMsg/myDataOpen?type=...`.
 */
enum class PersonalDataOpenAcknowledgeType(val wireValue: String) {
    Frontline("pvp"),
    Fishing("fishing"),
    Ultimate("jue"),
    Savage("lingshi"),
    Glamour("vanity"),
    Occult("mkd"),
    DeepDungeon("page_a");

    companion object {
        val allWireValues: Set<String> = entries.mapTo(linkedSetOf()) { it.wireValue }

        fun fromBoard(board: PersonalDataBoard): PersonalDataOpenAcknowledgeType = when (board) {
            PersonalDataBoard.Frontline -> Frontline
            PersonalDataBoard.Ultimate -> Ultimate
            PersonalDataBoard.Fishing -> Fishing
            PersonalDataBoard.Savage -> Savage
            PersonalDataBoard.Glamour -> Glamour
        }

        fun fromExplorationBoard(board: ExplorationBoard): PersonalDataOpenAcknowledgeType = when (board) {
            ExplorationBoard.OccultCrescent -> Occult
            ExplorationBoard.DeepDungeon -> DeepDungeon
        }
    }
}

/**
 * Optional extension for acknowledging the official "data opened" notice (`api/home/sysMsg/myDataOpen`).
 * Existing [PersonalDataService] implementations remain source- and binary-compatible.
 */
interface PersonalDataOpenAcknowledgementService : PersonalDataService {
    suspend fun acknowledgeDataOpen(type: String)

    suspend fun acknowledgeDataOpen(type: PersonalDataOpenAcknowledgeType) {
        acknowledgeDataOpen(type.wireValue)
    }
}
