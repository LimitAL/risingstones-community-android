package top.cxmeow.risingstones.feature.glamour.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Test
import top.cxmeow.risingstones.feature.glamour.domain.GlamourCreatedTimeFilter
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDye
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeUsage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFolderNameMaximumLength
import top.cxmeow.risingstones.feature.glamour.domain.GlamourGenderFilter
import top.cxmeow.risingstones.feature.glamour.domain.glamourGraphemeLength

class GlamourP2cUiSupportTest {
    @Test
    fun uiFilterAndFolderLengthHelpersAlignWithDomainRules() {
        assertEquals(1, GlamourGenderFilter.Male.id)
        assertEquals(2, GlamourGenderFilter.Female.id)
        assertEquals("last24H", GlamourCreatedTimeFilter.Last24Hours.wireValue)
        assertEquals("lastWeek", GlamourCreatedTimeFilter.LastWeek.wireValue)
        assertEquals("lastMonth", GlamourCreatedTimeFilter.LastMonth.wireValue)
        assertEquals(GlamourFolderNameMaximumLength, glamourGraphemeLength("😀".repeat(20)))

        val dye = GlamourDye(30123, "珍珠白染剂", "#e9e3da")
        val usages = GlamourDyeUsage.summarize(
            listOf(GlamourEquipment("BODY", 1, "Top", null, listOf(30123, 30123), listOf(dye))),
        )
        assertEquals(2, usages.single().quantity)
        assertEquals("珍珠白", usages.single().dye?.displayName)
    }
}
