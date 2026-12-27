package top.cxmeow.risingstones.feature.personaldata.domain

/**
 * Bundled Pilgrim's Traverse (DD4) catalog matching the official Rising Stones page.
 */
data class DeepDungeonCatalog(
    val version: Int,
    val schemaVersion: Int,
    val publishedAt: String,
    val quantumTerritoryType: String,
    val trackedItemIds: List<Int>,
    val treasureSacks: List<DeepDungeonTreasureSack>,
    val items: List<DeepDungeonCatalogItem>,
    val floorMilestones: List<DeepDungeonFloorMilestone>,
    val achievements: List<DeepDungeonAchievementEntry>,
) {
    val itemsById: Map<Int, DeepDungeonCatalogItem> by lazy {
        buildMap {
            for (item in items) {
                putIfAbsent(item.itemId, item)
            }
        }
    }

    val treasureSacksById: Map<Int, DeepDungeonTreasureSack> by lazy {
        buildMap {
            for (sack in treasureSacks) {
                putIfAbsent(sack.itemId, sack)
            }
        }
    }

    val floorMilestonesByTerritory: Map<Int, DeepDungeonFloorMilestone> by lazy {
        buildMap {
            for (milestone in floorMilestones) {
                putIfAbsent(milestone.territoryType, milestone)
            }
        }
    }

    val achievementsById: Map<Int, DeepDungeonAchievementEntry> by lazy {
        buildMap {
            for (achievement in achievements) {
                putIfAbsent(achievement.id, achievement)
            }
        }
    }

    companion object {
        fun achievementIconUrl(iconId: Int): String? {
            if (iconId < 0) return null
            val padded = iconId.toString().padStart(6, '0')
            return "https://static.web.sdo.com/jijiamobile/pic/ff14/ffstones/achievements/icon/${padded}_hr1.png"
        }

        val bundledDefault: DeepDungeonCatalog = DeepDungeonCatalog(
            version = 1,
            schemaVersion = 1,
            publishedAt = "2026-01-01",
            quantumTerritoryType = "1311",
            trackedItemIds = listOf(47342, 46263, 47102, 46186, 46187),
            treasureSacks = listOf(
                DeepDungeonTreasureSack(47104, "银光宝藏", DeepDungeonTreasureSackKind.Silver, "#d3d2d2"),
                DeepDungeonTreasureSack(47105, "金光宝藏", DeepDungeonTreasureSackKind.Gold, "#ecd8ac"),
                DeepDungeonTreasureSack(47106, "铂光宝藏", DeepDungeonTreasureSackKind.Platinum, "#c1d3b3"),
                DeepDungeonTreasureSack(47742, "耀光宝藏", DeepDungeonTreasureSackKind.Radiant, "#d69a77"),
            ),
            items = listOf(
                DeepDungeonCatalogItem(46150, "管弦乐琴乐谱：闪耀的信仰之光", 25945),
                DeepDungeonCatalogItem(46151, "管弦乐琴乐谱：无影之影（古裔今罪：钢琴版）", 25945),
                DeepDungeonCatalogItem(46153, "管弦乐琴乐谱：文明（脉动电音2）", 25945),
                DeepDungeonCatalogItem(46154, "管弦乐琴乐谱：贪欲（脉动电音2）", 25945),
                DeepDungeonCatalogItem(46168, "梦羽彩绘玻璃窗", 52837),
                DeepDungeonCatalogItem(46170, "交错树", 53717),
                DeepDungeonCatalogItem(46186, "光耀神器碎片", 26683),
                DeepDungeonCatalogItem(46187, "光耀圣典", 26448),
                DeepDungeonCatalogItem(46255, "光耀圣酒", 25057),
                DeepDungeonCatalogItem(46256, "光耀香油", 27613),
                DeepDungeonCatalogItem(46257, "光耀谷物", 25356),
                DeepDungeonCatalogItem(46258, "光耀蜡烛", 26101),
                DeepDungeonCatalogItem(46259, "光耀百合", 54268),
                DeepDungeonCatalogItem(46263, "朝圣交错路的石片", 21282),
                DeepDungeonCatalogItem(46785, "迷你菲奥·乌尔", 59965),
                DeepDungeonCatalogItem(46787, "仙子阳伞", 58049),
                DeepDungeonCatalogItem(46790, "朝圣装甲", 58815),
                DeepDungeonCatalogItem(46798, "发型样式：长直发", 26178),
                DeepDungeonCatalogItem(46819, "九宫幻卡：花人", 27663),
                DeepDungeonCatalogItem(46831, "得到宽恕的拟态", 26112),
                DeepDungeonCatalogItem(46844, "面部配饰：猫眼读书眼镜", 26074),
                DeepDungeonCatalogItem(46847, "蓝色仙子阳伞", 58050),
                DeepDungeonCatalogItem(47102, "朝圣恢复药", 20646),
                DeepDungeonCatalogItem(47104, "银光宝藏", 25990),
                DeepDungeonCatalogItem(47105, "金光宝藏", 25991),
                DeepDungeonCatalogItem(47106, "铂光宝藏", 25992),
                DeepDungeonCatalogItem(47334, "朝圣护卫兽角笛", 26038),
                DeepDungeonCatalogItem(47335, "花人角笛", 26038),
                DeepDungeonCatalogItem(47342, "光照油", 22654),
                DeepDungeonCatalogItem(47742, "耀光宝藏", 25993),
            ),
            floorMilestones = listOf(
                DeepDungeonFloorMilestone(1032, 1281, "朝圣交错路 第1～10朝圣路", "第1～10朝圣路"),
                DeepDungeonFloorMilestone(1033, 1282, "朝圣交错路 第11～20朝圣路", "第11～20朝圣路"),
                DeepDungeonFloorMilestone(1034, 1283, "朝圣交错路 第21～30朝圣路", "第21～30朝圣路"),
                DeepDungeonFloorMilestone(1035, 1284, "朝圣交错路 第31～40朝圣路", "第31～40朝圣路"),
                DeepDungeonFloorMilestone(1036, 1285, "朝圣交错路 第41～50朝圣路", "第41～50朝圣路"),
                DeepDungeonFloorMilestone(1037, 1286, "朝圣交错路 第51～60朝圣路", "第51～60朝圣路"),
                DeepDungeonFloorMilestone(1038, 1287, "朝圣交错路 第61～70朝圣路", "第61～70朝圣路"),
                DeepDungeonFloorMilestone(1039, 1288, "朝圣交错路 第71～80朝圣路", "第71～80朝圣路"),
                DeepDungeonFloorMilestone(1040, 1289, "朝圣交错路 第81～90朝圣路", "第81～90朝圣路"),
                DeepDungeonFloorMilestone(1041, 1290, "朝圣交错路 第91～100朝圣路", "第91～100朝圣路"),
            ),
            achievements = listOf(
                DeepDungeonAchievementEntry(
                    id = 3811,
                    name = "朝圣交错路的探索者6",
                    iconId = 64810,
                    detail = "成功突破朝圣交错路第100朝圣路。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3812,
                    name = "光耀之光",
                    iconId = 61265,
                    detail = "获得任意一把“光耀武器”。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3813,
                    name = "圣礼之光",
                    iconId = 61265,
                    detail = "获得任意一把“圣礼武器”。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3814,
                    name = "至高的挑战者1",
                    iconId = 3321,
                    detail = "单人从第1朝圣路进入朝圣交错路，并到达第51朝圣路。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3815,
                    name = "至高的挑战者2",
                    iconId = 3321,
                    detail = "单人从第1朝圣路进入朝圣交错路，并通过第100朝圣路。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3817,
                    name = "至高英雄的证明",
                    iconId = 26081,
                    detail = "持有或装备“光耀耳坠”“光耀项链”“光耀手镯”“光耀指环”时，与因克·代恩对话。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3818,
                    name = "朝觐路的悼亡者",
                    iconId = 3374,
                    detail = "成功挑战卓异的悲寂深想战。",
                ),
                DeepDungeonAchievementEntry(
                    id = 3819,
                    name = "去往夺命朝圣路的终点",
                    iconId = 3370,
                    detail = "在供奉的供品数量达到上限的情况下成功挑战卓异的悲寂深想战。",
                ),
            ),
        )
    }
}

enum class DeepDungeonTreasureSackKind(val wireValue: String) {
    Silver("silver"),
    Gold("gold"),
    Platinum("platinum"),
    Radiant("radiant"),
}

data class DeepDungeonTreasureSack(
    val itemId: Int,
    val name: String,
    val kind: DeepDungeonTreasureSackKind,
    val hexColor: String,
)

data class DeepDungeonCatalogItem(
    val itemId: Int,
    val name: String,
    val iconId: Int,
)

data class DeepDungeonFloorMilestone(
    val id: Int,
    val territoryType: Int,
    val name: String,
    val shortName: String,
)

data class DeepDungeonAchievementEntry(
    val id: Int,
    val name: String,
    val iconId: Int,
    val detail: String,
) {
    val iconUrl: String?
        get() = DeepDungeonCatalog.achievementIconUrl(iconId)
}

interface DeepDungeonCatalogService {
    suspend fun fetchCatalog(): DeepDungeonCatalog
}

class BundledDeepDungeonCatalogService : DeepDungeonCatalogService {
    override suspend fun fetchCatalog(): DeepDungeonCatalog = DeepDungeonCatalog.bundledDefault
}
