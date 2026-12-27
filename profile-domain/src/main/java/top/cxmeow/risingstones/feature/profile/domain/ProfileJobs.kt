package top.cxmeow.risingstones.feature.profile.domain

enum class RisingStonesJobRole {
    Tank,
    Healer,
    Melee,
    PhysicalRanged,
    MagicalRanged,
    Limited,
    Crafter,
    Gatherer;

    companion object {
        fun fromOfficialCategory(category: String): RisingStonesJobRole? = when (category) {
            "防护职业" -> Tank
            "治疗职业" -> Healer
            "近战职业" -> Melee
            "远程物理职业" -> PhysicalRanged
            "远程魔法职业" -> MagicalRanged
            "设限特职" -> Limited
            "能工巧匠" -> Crafter
            "大地使者" -> Gatherer
            else -> null
        }
    }
}

data class RisingStonesJobCatalogEntry(
    val abbreviation: String,
    val classJobId: Int,
    val chineseName: String,
    val role: RisingStonesJobRole,
    val isLimited: Boolean,
    val iconPath: String,
) {
    val iconUrl: String
        get() = "${RisingStonesJobCatalog.JOB_ASSET_BASE_URL}$iconPath.png"
}

/**
 * Complete FFXIV job roster in Rising Stones game order, matching iOS `GameJobCatalog` / `RisingStonesJobIcon`.
 */
object RisingStonesJobCatalog {
    const val JOB_ASSET_BASE_URL: String = "https://static.web.sdo.com/jijiamobile/pic/ff14/ffstones/job/"

    val all: List<RisingStonesJobCatalogEntry> = listOf(
        entry("PLD", 19, "骑士", RisingStonesJobRole.Tank, "DoW/PLD"),
        entry("WAR", 21, "战士", RisingStonesJobRole.Tank, "DoW/WAR"),
        entry("DRK", 32, "暗黑骑士", RisingStonesJobRole.Tank, "DoW/DRK"),
        entry("GNB", 37, "绝枪战士", RisingStonesJobRole.Tank, "DoW/GNB"),
        entry("WHM", 24, "白魔法师", RisingStonesJobRole.Healer, "DoM/WHM"),
        entry("SCH", 28, "学者", RisingStonesJobRole.Healer, "DoM/SCH"),
        entry("AST", 33, "占星术士", RisingStonesJobRole.Healer, "DoM/AST"),
        entry("SGE", 40, "贤者", RisingStonesJobRole.Healer, "DoM/SGE"),
        entry("MNK", 20, "武僧", RisingStonesJobRole.Melee, "DoW/MNK"),
        entry("DRG", 22, "龙骑士", RisingStonesJobRole.Melee, "DoW/DRG"),
        entry("NIN", 30, "忍者", RisingStonesJobRole.Melee, "DoW/NIN"),
        entry("SAM", 34, "武士", RisingStonesJobRole.Melee, "DoW/SAM"),
        entry("RPR", 39, "钐镰客", RisingStonesJobRole.Melee, "DoW/RPR"),
        entry("VPR", 41, "蝰蛇剑士", RisingStonesJobRole.Melee, "DoW/VPR"),
        entry("BRD", 23, "吟游诗人", RisingStonesJobRole.PhysicalRanged, "DoW/BRD"),
        entry("MCH", 31, "机工士", RisingStonesJobRole.PhysicalRanged, "DoW/MCH"),
        entry("DNC", 38, "舞者", RisingStonesJobRole.PhysicalRanged, "DoW/DNC"),
        entry("BLM", 25, "黑魔法师", RisingStonesJobRole.MagicalRanged, "DoM/BLM"),
        entry("SMN", 27, "召唤师", RisingStonesJobRole.MagicalRanged, "DoM/SMN"),
        entry("RDM", 35, "赤魔法师", RisingStonesJobRole.MagicalRanged, "DoM/RDM"),
        entry("PCT", 42, "绘灵法师", RisingStonesJobRole.MagicalRanged, "DoM/PCT"),
        entry("BLU", 36, "青魔法师", RisingStonesJobRole.Limited, "DoM/BLU", isLimited = true),
        entry("BST", 43, "驯兽师", RisingStonesJobRole.Limited, "DoW/BST", isLimited = true),
        entry("CRP", 8, "刻木匠", RisingStonesJobRole.Crafter, "sjob0"),
        entry("BSM", 9, "锻铁匠", RisingStonesJobRole.Crafter, "sjob1"),
        entry("ARM", 10, "铸甲匠", RisingStonesJobRole.Crafter, "sjob2"),
        entry("GSM", 11, "雕金匠", RisingStonesJobRole.Crafter, "sjob3"),
        entry("LTW", 12, "制革匠", RisingStonesJobRole.Crafter, "sjob4"),
        entry("WVR", 13, "裁衣匠", RisingStonesJobRole.Crafter, "sjob5"),
        entry("ALC", 14, "炼金术士", RisingStonesJobRole.Crafter, "sjob6"),
        entry("CUL", 15, "烹调师", RisingStonesJobRole.Crafter, "sjob7"),
        entry("MIN", 16, "采矿工", RisingStonesJobRole.Gatherer, "sjob8"),
        entry("BTN", 17, "园艺工", RisingStonesJobRole.Gatherer, "sjob9"),
        entry("FSH", 18, "捕鱼人", RisingStonesJobRole.Gatherer, "sjob10"),
    )

    private val byChineseName: Map<String, RisingStonesJobCatalogEntry> =
        all.associateBy { it.chineseName }

    private val orderByChineseName: Map<String, Int> =
        all.mapIndexed { index, item -> item.chineseName to index }.toMap()

    fun byChineseName(name: String): RisingStonesJobCatalogEntry? = byChineseName[name]

    fun roleForChineseName(name: String): RisingStonesJobRole? = byChineseName[name]?.role

    fun orderForChineseName(name: String): Int = orderByChineseName[name] ?: all.size

    fun iconUrlForChineseName(name: String): String? = byChineseName[name]?.iconUrl

    private fun entry(
        abbreviation: String,
        classJobId: Int,
        chineseName: String,
        role: RisingStonesJobRole,
        iconPath: String,
        isLimited: Boolean = false,
    ): RisingStonesJobCatalogEntry = RisingStonesJobCatalogEntry(
        abbreviation = abbreviation,
        classJobId = classJobId,
        chineseName = chineseName,
        role = role,
        isLimited = isLimited,
        iconPath = iconPath,
    )
}

data class ProfileJobGroup(
    val role: RisingStonesJobRole,
    val jobs: List<ProfileCharacterJob>,
)

data class ProfileJobSummary(
    val topLevel: Int,
    val topLevelCount: Int,
    val total: Int,
)

val ProfileCharacterJob.isUnlocked: Boolean
    get() = level > 0

val ProfileCharacterJob.role: RisingStonesJobRole
    get() = RisingStonesJobCatalog.roleForChineseName(name)
        ?: RisingStonesJobRole.fromOfficialCategory(category)
        ?: RisingStonesJobRole.Melee

/**
 * Returns the complete job roster including locked jobs at level 0.
 * Returns an empty list when [this] is empty (missing/unavailable roster).
 */
fun List<ProfileCharacterJob>.withLockedJobs(): List<ProfileCharacterJob> {
    if (isEmpty()) return emptyList()
    val returned = mapTo(hashSetOf()) { it.name }
    return this + RisingStonesJobCatalog.all
        .filter { it.chineseName !in returned }
        .map { ProfileCharacterJob(name = it.chineseName, level = 0, category = "") }
}

fun List<ProfileCharacterJob>.groupedByRole(): List<ProfileJobGroup> {
    val allJobs = withLockedJobs()
    if (allJobs.isEmpty()) return emptyList()
    val byRole = allJobs.groupBy { it.role }
    return RisingStonesJobRole.entries.mapNotNull { role ->
        val groupJobs = byRole[role]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        ProfileJobGroup(
            role = role,
            jobs = groupJobs.sortedBy { RisingStonesJobCatalog.orderForChineseName(it.name) },
        )
    }
}

fun List<ProfileCharacterJob>.jobSummary(): ProfileJobSummary? {
    val regularJobs = withLockedJobs().filter { it.role != RisingStonesJobRole.Limited }
    val topLevel = regularJobs.filter { it.isUnlocked }.maxOfOrNull { it.level } ?: return null
    return ProfileJobSummary(
        topLevel = topLevel,
        topLevelCount = regularJobs.count { it.level == topLevel },
        total = regularJobs.size,
    )
}

val ProfileCharacterData.allJobs: List<ProfileCharacterJob>
    get() = jobs.orEmpty().withLockedJobs()

val ProfileCharacterData.jobGroups: List<ProfileJobGroup>
    get() = jobs.orEmpty().groupedByRole()

val ProfileCharacterData.jobSummary: ProfileJobSummary?
    get() = jobs.orEmpty().jobSummary()

fun List<ProfileCareer>.withLockedCareers(): List<ProfileCareer> {
    if (isEmpty()) return emptyList()
    val returned = mapTo(hashSetOf()) { it.name }
    return this + RisingStonesJobCatalog.all
        .filter { it.chineseName !in returned }
        .map { ProfileCareer(name = it.chineseName, level = 0) }
}
