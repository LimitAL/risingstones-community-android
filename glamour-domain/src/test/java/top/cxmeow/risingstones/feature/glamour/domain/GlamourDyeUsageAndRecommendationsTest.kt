package top.cxmeow.risingstones.feature.glamour.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlamourDyeUsageAndRecommendationsTest {
    @Test
    fun summarizeCombinesChannelsAndSlotsByDyeId() {
        val equipments = listOf(
            equipment("HEAD", listOf(30123)),
            equipment("BODY", listOf(30123, 30123)),
            equipment("LEGS", listOf(-1, 5740)),
            equipment("FEET", listOf(5740, 13114)),
        )

        val usages = GlamourDyeUsage.summarize(equipments)

        assertEquals(listOf(30123, 5740, 13114), usages.map { it.id })
        assertEquals(listOf(3, 2, 1), usages.map { it.quantity })
    }

    @Test
    fun undyedChannelsAndExtraSlotsAreIgnored() {
        val dye = GlamourDye(30123, "珍珠白染剂", "#e9e3da")
        assertTrue(GlamourDyeUsage.summarize(listOf(equipment("HEAD", emptyList(), listOf(dye)))).isEmpty())
        assertTrue(GlamourDyeUsage.summarize(listOf(equipment("HEAD", listOf(-1), listOf(dye)))).isEmpty())
        assertTrue(GlamourDyeUsage.summarize(listOf(equipment("HEAD", listOf(-1, -1), listOf(dye)))).isEmpty())
        assertTrue(GlamourDyeUsage.summarize(emptyList()).isEmpty())

        val capped = GlamourDyeUsage.summarize(listOf(equipment("HEAD", listOf(30123, 5740, 13114))))
        assertEquals(listOf(5740, 30123), capped.map { it.id })
        assertEquals(listOf(1, 1), capped.map { it.quantity })
    }

    @Test
    fun preservesUnknownDyesAndReusesMetadataAcrossEquipment() {
        val dye = GlamourDye(30123, "珍珠白染剂", "#e9e3da")
        val usages = GlamourDyeUsage.summarize(
            listOf(
                equipment("HEAD", listOf(30123, 5740)),
                equipment("BODY", listOf(30123), listOf(dye)),
            ),
        )
        assertEquals(listOf(30123, 5740), usages.map { it.id })
        assertEquals("珍珠白染剂", usages.first().dye?.name)
        assertEquals("珍珠白", usages.first().dye?.displayName)
        assertEquals("#e9e3da", usages.first().dye?.displayColor)
        assertNull(usages.last().dye)
        assertNull(GlamourDye(1, "坏颜色", "#zzzzzz").displayColor)
        assertNull(GlamourDye(2, "短颜色", "#fff").displayColor)
    }

    @Test
    fun recommendationsQueryAndSelectionMatchIosRules() {
        assertNull(GlamourRecommendationQuery.from(emptyList(), listOf(2)))
        assertNull(GlamourRecommendationQuery.from(listOf(6), emptyList()))
        assertEquals(GlamourRecommendationQuery(6, 2), GlamourRecommendationQuery.from(listOf(6, 1), listOf(2, 1)))

        val rows = listOf(1, 2, 2, 3, 4, 5).map(::summary)
        assertEquals(listOf(1, 3, 4), GlamourRecommendations.select(rows, excludingId = 2).map { it.id })
        assertEquals(listOf(1, 2, 3), GlamourRecommendations.select(rows, excludingId = 9).map { it.id })
        assertTrue(GlamourRecommendations.select(listOf(summary(2)), excludingId = 2).isEmpty())
    }

    @Test
    fun graphemeLengthCountsClustersLikeSwift() {
        assertEquals(0, glamourGraphemeLength(""))
        assertEquals(20, glamourGraphemeLength("a".repeat(20)))
        assertEquals(20, glamourGraphemeLength("😀".repeat(20)))
        assertEquals(1, glamourGraphemeLength("👨‍👩‍👧‍👦"))
        assertEquals(20, glamourGraphemeLength("👨‍👩‍👧‍👦".repeat(20)))
    }

    @Test
    fun typedFiltersAndAdditiveAbiConstructorsRemainBackwardCompatible() {
        val filter = GlamourFilter.of(
            order = GlamourListOrder.Latest,
            raceId = 4,
            gender = GlamourGenderFilter.Female,
            createdTime = GlamourCreatedTimeFilter.LastWeek,
        )
        assertEquals(2, filter.genderId)
        assertEquals("lastWeek", filter.createTime)
        assertEquals(GlamourGenderFilter.Female, filter.genderFilter)
        assertEquals(GlamourCreatedTimeFilter.LastWeek, filter.createdTimeFilter)

        val author = GlamourAuthor(null, "—", "", "", null)
        val profile = GlamourAuthorProfile(author, null, 1, 2, 2)
        assertTrue(profile.isFollowing)
        assertNull(profile.guildName)
        assertTrue(profile.badges.isEmpty())

        val category = GlamourTagCategory(1, "Style", listOf(GlamourTag(2, "Cute")))
        assertEquals("", category.code)

        val selection = GlamourSearchSelection("42", searchByEquipment = true, displayTitle = "Body")
        assertEquals(42, selection.resolvedEquipmentId)
        assertNull(selection.resolvedGlassesId)

        val equip = GlamourEquipment("BODY", 10, "Top", null, emptyList(), emptyList())
        assertEquals(false, equip.isMallFashion)
        assertNull(equip.mallUrl)

        val summary = GlamourListingSummary(
            1, "t", "d", emptyList(), author, 0, 0, false, false, null,
            emptyList(), emptyList(), emptyList(),
        )
        assertEquals(false, summary.isPinned)
    }

    private fun equipment(slot: String, dyeIds: List<Int>, dyes: List<GlamourDye> = emptyList()) =
        GlamourEquipment(slot, 1, "测试装备", null, dyeIds, dyes)

    private fun summary(id: Int) = GlamourListingSummary(
        id = id,
        title = "t$id",
        description = "",
        imageUrls = emptyList(),
        author = GlamourAuthor(null, "n", "", "", null),
        likes = 0,
        favorites = 0,
        isLiked = false,
        isFavorite = false,
        createdAt = null,
        jobIds = emptyList(),
        raceIds = emptyList(),
        genderIds = emptyList(),
    )
}
