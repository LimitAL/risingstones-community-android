package top.cxmeow.risingstones.feature.settings.domain

/**
 * Community badge entry returned by `api/home/badge/getUserBadge` and mutated via
 * `api/home/badge/updateUserBadge`.
 *
 * - `badgeLevel <= 0`: not earned yet.
 * - `badgeWeight == -1`: earned, not equipped.
 * - `badgeWeight == 0`: default sort order (or locked when `badgeLevel == 0`).
 * - `badgeWeight >= 1`: explicit equipped slot position (`1..3`).
 */
data class RisingStonesSettingsBadge(
    val badgeField: String,
    val badgeName: String,
    val badgeLevel: Int,
    val badgeWeight: Int,
) {
    val isEarned: Boolean get() = badgeLevel > 0

    val isEquipped: Boolean get() = badgeLevel > 0 && badgeWeight >= 0

    val displayName: String
        get() {
            val catalogName = RisingStonesSettingsBadgeCatalog.presentation(
                field = badgeField,
                level = badgeLevel,
            )?.name
            if (!catalogName.isNullOrBlank()) return catalogName
            val trimmed = badgeName.trim()
            return trimmed.ifEmpty { badgeField }
        }

    companion object {
        private const val DEFAULT_WEIGHT_ORDER = 999

        /**
         * Returns up to [RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES] equipped badge fields
         * sorted by explicit weight (`1..3`), then default (`0`), then catalog order.
         */
        fun equipped(badges: List<RisingStonesSettingsBadge>): List<String> =
            badges.withIndex()
                .filter { (_, badge) -> badge.badgeLevel > 0 && badge.badgeWeight >= 0 }
                .sortedWith(
                    compareBy<IndexedValue<RisingStonesSettingsBadge>>(
                        { (_, badge) -> if (badge.badgeWeight == 0) DEFAULT_WEIGHT_ORDER else badge.badgeWeight },
                        { (_, badge) -> RisingStonesSettingsBadgeCatalog.order(badge.badgeField) },
                        { it.index },
                    ),
                )
                .take(RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES)
                .map { it.value.badgeField }

        /**
         * Returns a full badge list preserving unknown badges and levels while updating equipped
         * slot weights (`1..3` for [equippedBadgeFields], `-1` for unequipped earned badges, `0`
         * for unobtained badges).
         */
        fun updating(
            badges: List<RisingStonesSettingsBadge>,
            equippedBadgeFields: List<String>,
        ): List<RisingStonesSettingsBadge> {
            RisingStonesSettingsValidation.validateEquippedBadgeSelection(
                badges = badges,
                equippedBadgeFields = equippedBadgeFields,
            )
            return badges.map { badge ->
                val updatedWeight = if (badge.badgeLevel <= 0) {
                    0
                } else {
                    val slotIndex = equippedBadgeFields.indexOf(badge.badgeField)
                    if (slotIndex >= 0) slotIndex + 1 else -1
                }
                badge.copy(badgeWeight = updatedWeight)
            }
        }
    }
}

/**
 * Local catalog of official Rising Stones community badges matching the official web client.
 * Official text remains untranslated.
 */
object RisingStonesSettingsBadgeCatalog {
    const val ADMIN_FIELD: String = "admin_tag"

    data class Stage(
        val level: Int,
        val name: String,
        val description: String,
        val iconFile: String,
    )

    data class Entry(
        val field: String,
        val title: String,
        val description: String,
        val iconFile: String,
        val stages: List<Stage> = emptyList(),
    )

    data class Presentation(
        val name: String,
        val description: String,
        val iconFile: String,
    )

    val entries: List<Entry> = listOf(
        Entry(
            field = "test_limited_badge",
            title = "测试贡献徽章",
            description = "封闭测试期间对社区建设做出贡献。",
            iconFile = "test_limited_badge2.png",
            stages = listOf(
                Stage(
                    level = 2,
                    name = "测试贡献徽章（银）",
                    description = "封闭测试期间登录社区且社区等级达到2级以上。",
                    iconFile = "test_limited_badge2.png",
                ),
                Stage(
                    level = 3,
                    name = "测试贡献徽章（金）",
                    description = "封闭测试期间提出了有效建议。",
                    iconFile = "test_limited_badge3.png",
                ),
            ),
        ),
        Entry(
            field = "posts2_creator_badge",
            title = "攻略创作者徽章",
            description = "发布的攻略帮助到了海量冒险者。",
            iconFile = "posts2_creator_badge1.png",
            stages = listOf(
                Stage(
                    level = 1,
                    name = "攻略创作者徽章（铜）",
                    description = "测试期间内发布2篇以上攻略，或社区正式上线后发布的攻略中有1篇及以上(收藏+点赞)>=50",
                    iconFile = "posts2_creator_badge1.png",
                ),
                Stage(
                    level = 2,
                    name = "攻略创作者徽章（银）",
                    description = "发布的攻略中，有2篇及以上的 (收藏+点赞) >=100且<500",
                    iconFile = "posts2_creator_badge2.png",
                ),
                Stage(
                    level = 3,
                    name = "攻略创作者徽章（金）",
                    description = "发布的攻略中，有2篇及以上的 (收藏+点赞) >=500",
                    iconFile = "posts2_creator_badge3.png",
                ),
            ),
        ),
        Entry(
            field = "collapse_badge",
            title = "崩之家",
            description = "于石之家社区2023.12.18的崩溃中幸存。",
            iconFile = "collapse_badge.png",
        ),
        Entry(
            field = "warrior_badge",
            title = "荣誉光之战士",
            description = "达成了多项特殊成就。",
            iconFile = "achieve_bronze.png",
            stages = listOf(
                Stage(
                    level = 1,
                    name = "荣誉光之战士（铜）",
                    description = "获得了石之家指定的20项特殊成就。",
                    iconFile = "achieve_bronze.png",
                ),
                Stage(
                    level = 2,
                    name = "荣誉光之战士（银）",
                    description = "获得了石之家指定的30项特殊成就。",
                    iconFile = "achieve_silver.png",
                ),
                Stage(
                    level = 3,
                    name = "荣誉光之战士（金）",
                    description = "获得了石之家指定的40项特殊成就。",
                    iconFile = "achieve_gold.png",
                ),
            ),
        ),
        Entry(
            field = "feifei_badge",
            title = "好狒友",
            description = "狒你莫属！狒狒将陪伴你的每一段旅途！",
            iconFile = "feifei_badge.png",
        ),
        Entry(
            field = "phaenna_badge",
            title = "法恩娜行星纪念徽章",
            description = "感谢冒险者们在宇宙探索中贡献的一份力量，恭喜中国区拉诺西亚服务器于2025年10月17日0:49达成全球首通！",
            iconFile = "phaenna_badge.png",
        ),
        Entry(
            field = "oizys_badge",
            title = "俄匊斯行星纪念徽章",
            description = "感谢冒险者们在宇宙探索中贡献的一份力量，恭喜中国区拉诺西亚服务器于2026年2月9日20:12达成全球首通！",
            iconFile = "oizys_badge.png",
        ),
        Entry(
            field = "auxesia_badge",
            title = "奥克塞西亚行星纪念徽章",
            description = "感谢冒险者们在宇宙探索中贡献的一份力量，恭喜中国区拉诺西亚服务器于2026年6月7日9:17达成全球首通！",
            iconFile = "auxesia_badge.png",
        ),
        Entry(
            field = "glamour_badge",
            title = "AAA幻象棱晶批发",
            description = "幻化投稿大受好评。",
            iconFile = "ffxivsc_bronze.png",
            stages = listOf(
                Stage(
                    level = 1,
                    name = "AAA幻象棱晶批发（铜）",
                    description = "投稿的（收藏+赞）总量到达到达50。",
                    iconFile = "ffxivsc_bronze.png",
                ),
                Stage(
                    level = 2,
                    name = "AAA幻象棱晶批发（银）",
                    description = "投稿的（收藏+赞）总量到达到达200。",
                    iconFile = "ffxivsc_silver.png",
                ),
                Stage(
                    level = 3,
                    name = "AAA幻象棱晶批发（金）",
                    description = "投稿的（收藏+赞）总量到达到达500。",
                    iconFile = "ffxivsc_gold.png",
                ),
            ),
        ),
        Entry(
            field = ADMIN_FIELD,
            title = "管理员徽章",
            description = "社区管理员",
            iconFile = "adminvip_1.png",
            stages = listOf(
                Stage(
                    level = 1,
                    name = "管理员徽章（银）",
                    description = "社区管理员",
                    iconFile = "adminvip_1.png",
                ),
                Stage(
                    level = 2,
                    name = "管理员徽章（金）",
                    description = "拂晓官方账号",
                    iconFile = "adminvip_2.png",
                ),
            ),
        ),
    )

    val equippableEntries: List<Entry> = entries.filter { it.field != ADMIN_FIELD }

    fun order(field: String): Int =
        entries.indexOfFirst { it.field == field }.let { if (it < 0) entries.size else it }

    fun presentation(field: String, level: Int): Presentation? {
        val entry = entries.firstOrNull { it.field == field } ?: return null
        val stage = entry.stages.firstOrNull { it.level == level }
        return Presentation(
            name = stage?.name ?: entry.title,
            description = stage?.description ?: entry.description,
            iconFile = stage?.iconFile ?: entry.iconFile,
        )
    }
}
