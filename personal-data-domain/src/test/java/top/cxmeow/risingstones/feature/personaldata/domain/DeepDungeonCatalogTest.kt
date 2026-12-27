package top.cxmeow.risingstones.feature.personaldata.domain

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepDungeonCatalogTest {
    @Test
    fun bundledDefaultMatchesOfficialPilgrimsTraverseCatalog() = runTest {
        val catalog = BundledDeepDungeonCatalogService().fetchCatalog()
        assertEquals(1, catalog.version)
        assertEquals(1, catalog.schemaVersion)
        assertEquals("2026-01-01", catalog.publishedAt)
        assertEquals("1311", catalog.quantumTerritoryType)
        assertEquals(listOf(47342, 46263, 47102, 46186, 46187), catalog.trackedItemIds)

        assertEquals(4, catalog.treasureSacks.size)
        assertEquals(setOf(47104, 47105, 47106, 47742), catalog.treasureSacksById.keys)
        assertEquals(DeepDungeonTreasureSackKind.Radiant, catalog.treasureSacksById.getValue(47742).kind)

        assertEquals(30, catalog.items.size)
        assertEquals(30, catalog.itemsById.size)
        assertEquals("朝圣恢复药", catalog.itemsById.getValue(47102).name)

        assertEquals(10, catalog.floorMilestones.size)
        assertEquals((1281..1290).toList(), catalog.floorMilestones.map { it.territoryType })
        assertEquals((1032..1041).toList(), catalog.floorMilestones.map { it.id })
        assertEquals("第91～100朝圣路", catalog.floorMilestonesByTerritory.getValue(1290).shortName)

        assertEquals(8, catalog.achievements.size)
        assertEquals(listOf(3811, 3812, 3813, 3814, 3815, 3817, 3818, 3819), catalog.achievements.map { it.id })
        assertEquals(
            "https://static.web.sdo.com/jijiamobile/pic/ff14/ffstones/achievements/icon/064810_hr1.png",
            catalog.achievementsById.getValue(3811).iconUrl,
        )
        assertEquals(
            "https://static.web.sdo.com/jijiamobile/pic/ff14/ffstones/achievements/icon/003321_hr1.png",
            catalog.achievementsById.getValue(3814).iconUrl,
        )
        assertNull(DeepDungeonCatalog.achievementIconUrl(-1))
    }
}
