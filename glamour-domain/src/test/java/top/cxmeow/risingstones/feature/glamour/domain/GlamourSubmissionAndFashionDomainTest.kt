package top.cxmeow.risingstones.feature.glamour.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlamourSubmissionAndFashionDomainTest {
    private val staff = GlamourSubmissionEquipment(
        id = 990001,
        name = "白桦木长杖",
        dyeCount = 1,
        jobs = listOf(GlamourSubmissionJob(6, "幻术师"), GlamourSubmissionJob(24, "白魔法师")),
        raceIds = listOf(1, 4),
        genderIds = listOf(1, 2),
    )
    private val dress = GlamourSubmissionEquipment(
        id = 7540,
        name = "春意礼服",
        iconId = "42374",
        dyeCount = 2,
        raceIds = listOf(4, 6),
        genderIds = listOf(2),
    )
    private val robe = GlamourSubmissionEquipment(
        id = 8559,
        name = "弦月睡袍",
        dyeCount = 1,
        blockedSlots = listOf("LEGS"),
    )
    private val skirt = GlamourSubmissionEquipment(id = 7541, name = "春意长裙", dyeCount = 1)
    private val pink = GlamourDyeOption(9012, "樱粉染剂", "#E6A7B5")
    private val white = GlamourDyeOption(9001, "素雪白染剂", "#E4DFD0")

    @Test
    fun formTagLimitsReconcileRaceTribeAndSlotPolicies() {
        var form = GlamourSubmissionForm()
        form = requireNotNull(form.tryToggleTag(1, 1))
        form = requireNotNull(form.tryToggleTag(2, 1))
        form = requireNotNull(form.tryToggleTag(3, 1))
        assertNull(form.tryToggleTag(4, 1))
        form = requireNotNull(form.tryToggleTag(11, 2))
        form = requireNotNull(form.tryToggleTag(12, 2))
        form = requireNotNull(form.tryToggleTag(21, 3))
        assertEquals(6, form.tagIds.size)
        assertFalse(form.canAddTag(3))
        assertNull(form.tryToggleTag(22, 3))
        form = requireNotNull(form.tryToggleTag(2, 1))
        form = requireNotNull(form.tryToggleTag(22, 3))
        assertEquals(listOf(1, 3, 11, 12, 21, 22), form.tagIds)

        val reconciled = form.reconcileTags(
            listOf(GlamourTagCategory(1, "风格", listOf(GlamourTag(1, "可爱")), code = "style")),
        )
        assertEquals(mapOf(1 to listOf(1)), reconciled.tagIdsByCategory)

        form = form.withEquipment(GlamourEquipmentSlot.Legs, skirt)
        assertFalse(form.canEquip(robe))
        form = form.withoutEquipment(GlamourEquipmentSlot.Legs)
        assertTrue(form.canEquip(robe))
        form = form.withEquipment(GlamourEquipmentSlot.Body, robe)
        assertFalse(form.isSlotAvailable(GlamourEquipmentSlot.Legs))
        assertTrue(form.isSlotAvailable(GlamourEquipmentSlot.Feet))

        form = form.withEquipment(GlamourEquipmentSlot.MainHand, staff, listOf(white, pink))
            .withEquipment(GlamourEquipmentSlot.Body, dress, listOf(pink, null))
        assertEquals(listOf(6, 24), form.jobs.map { it.id })
        assertEquals(setOf(4), form.selectableRaceIds)
        assertEquals(setOf(2), form.selectableGenderIds)

        val tribes = listOf(
            GlamourTribe(7, 4, "逐日之民"),
            GlamourTribe(11, 6, "晨曦之民"),
        )
        form = form.selectRace(4, tribes).copy(tribeId = 7)
        assertEquals(7, form.selectRace(4, tribes).tribeId)
        assertNull(form.selectRace(6, tribes).tribeId)
    }

    @Test
    fun issuesAndDyeTruncationFollowOfficialUtf16AndSlotRules() {
        val emptyIssues = GlamourSubmissionForm().issues(imageCount = 0)
        assertEquals(
            setOf(
                GlamourSubmissionField.Images,
                GlamourSubmissionField.Title,
                GlamourSubmissionField.Race,
                GlamourSubmissionField.Gender,
            ),
            emptyIssues.keys,
        )
        val overLimitForm = GlamourSubmissionForm(
            title = "幻".repeat(16),
            description = "a".repeat(91),
            raceId = 1,
            genderId = 2,
        )
        val lengthIssues = overLimitForm.issues(imageCount = 1)
        assertEquals(GlamourSubmissionIssue.TooLong(15), lengthIssues[GlamourSubmissionField.Title])
        assertEquals(GlamourSubmissionIssue.TooLong(90), lengthIssues[GlamourSubmissionField.Description])
        assertNull(lengthIssues[GlamourSubmissionField.Images])

        assertEquals(emptyList<Int>(), GlamourEquipmentSelection(GlamourSubmissionEquipment(1, "a", dyeCount = 0), listOf(pink)).submittedDyeIds)
        assertEquals(listOf(9012), GlamourEquipmentSelection(GlamourSubmissionEquipment(1, "a", dyeCount = 1), listOf(pink, white)).submittedDyeIds)
        assertEquals(listOf(9012, -1), GlamourEquipmentSelection(GlamourSubmissionEquipment(1, "a", dyeCount = 2), listOf(pink, null)).submittedDyeIds)
    }

    @Test
    fun submissionRequestBuildsOrderedFieldsAndEquipmentsJson() {
        val form = GlamourSubmissionForm(
            title = "春日 野餐&茶会",
            description = "樱粉+白",
            raceId = 4,
            tribeId = 7,
            genderId = 2,
            tagIdsByCategory = mapOf(3 to listOf(21), 1 to listOf(2, 1)),
            equipment = mapOf(
                GlamourEquipmentSlot.MainHand to GlamourEquipmentSelection(staff, listOf(white, pink)),
                GlamourEquipmentSlot.Body to GlamourEquipmentSelection(dress, listOf(pink, null)),
            ),
            glasses = GlamourSubmissionAccessory(101, "圆框眼镜"),
            sharesToDynamics = true,
        )
        val fields = GlamourSubmissionRequest(
            form = form,
            imageUrls = listOf("https://img.test/a.png", "https://img.test/b.png"),
        ).formFields()
        assertEquals(
            listOf(
                "main_image", "images", "title", "desc", "race_ids", "tribe_id", "gender_ids",
                "tag_ids", "is_share", "scope", "job_ids", "equipments", "is_hidden", "ornaments",
            ),
            fields.map { it.first },
        )
        val map = fields.toMap()
        assertEquals("2,1,21", map["tag_ids"])
        assertEquals("6,24", map["job_ids"])
        assertEquals("1", map["is_share"])
        assertEquals("""[{"glasses_id":"101"},{"ornament_id":"-1"}]""", map["ornaments"])
        val eqJson = map.getValue("equipments")
        assertTrue(eqJson.startsWith("""[{"equipment_id":990001,"slot":"MAIN_HAND","dye_ids":[9001]},"""))
        assertTrue(eqJson.contains("""{"equipment_id":-1,"slot":"HEAD","dye_ids":[]}"""))
        assertTrue(eqJson.contains("""{"equipment_id":7540,"slot":"BODY","dye_ids":[9012,-1]}"""))
        assertTrue(
            eqJson.endsWith(
                """{"equipment_id":-1,"slot":"WAIST","dye_ids":[]},{"equipment_id":-1,"slot":"SOUL_CRYSTAL","dye_ids":[]}]""",
            ),
        )
    }

    @Test
    fun baselineAndDraftEmptyRulesMatchIos() {
        val baseForm = GlamourSubmissionForm(
            title = "原标题",
            description = "原描述",
            raceId = 6,
            tribeId = 11,
            genderId = 1,
            tagIdsByCategory = mapOf(1 to listOf(4, 1)),
            equipment = mapOf(GlamourEquipmentSlot.Body to GlamourEquipmentSelection(robe)),
        )
        val source = GlamourSubmissionSource(
            id = 1,
            authorUuid = "u1",
            status = GlamourSubmissionStatus.ReviewPending,
            isHidden = true,
            hiddenReason = "reason",
            updatedAt = "2026-10-03",
            imageUrls = listOf("https://img.test/1.png"),
            form = baseForm,
        )
        assertTrue(source.isPendingReview)
        val titleChanged = baseForm.copy(title = "新标题", description = "新描述")
        assertEquals(source.baseline, GlamourSubmissionBaseline(titleChanged, source.imageUrls))

        assertTrue(GlamourSubmissionDraft(form = GlamourSubmissionForm(sharesToDynamics = true)).isEmpty)
        assertFalse(GlamourSubmissionDraft(pendingImageCount = 1).isEmpty)
    }

    @Test
    fun fashionSeasonConditionGoodsAddressAndCouponDecisionMatchRules() {
        assertTrue(GlamourFashionSignUpCondition(true, 3, false).isEligible)
        assertFalse(GlamourFashionSignUpCondition(true, 2, false).isEligible)
        assertFalse(GlamourFashionSignUpCondition(true, 5, true).isEligible)
        assertFalse(GlamourFashionSignUpCondition(false, 5, false).isEligible)

        assertTrue(GlamourFashionGoodsKind.fromRawCode(4).requiresShippingAddress)
        assertTrue(GlamourFashionGoodsKind.fromRawCode(1).isClaimableInRewardCenter)
        assertTrue(GlamourFashionGoodsKind.fromRawCode(2).isClaimableInRewardCenter)
        assertFalse(GlamourFashionGoodsKind.fromRawCode(3).isClaimableInRewardCenter)
        assertEquals(GlamourFashionGoodsKind.Unknown(99), GlamourFashionGoodsKind.fromRawCode(99))

        val addr = GlamourFashionShippingAddress(
            contactName = " 光之战士 ",
            phone = " 13800138000 ",
            province = " 广东省,一区 ",
            city = " 深圳市 ",
            district = " 南山区 ",
            detailAddress = " 科技园1号,A座 ",
        )
        assertEquals("广东省，一区,深圳市,南山区,科技园1号,A座", addr.serializedAddress)
        assertTrue(addr.isComplete)

        val periodActive = GlamourFashionPeriod(3, "第三期", null, null, null, null, 160, true)
        val periodInactive = periodActive.copy(isActive = false)
        val cases = listOf(
            CouponCase(null, true, emptyMap(), false, false, null),
            CouponCase(null, true, emptyMap(), true, false, true),
            CouponCase(false, true, mapOf(1 to true), false, true, null),
            CouponCase(true, false, mapOf(1 to true), true, false, true),
            CouponCase(true, false, mapOf(1 to true), false, true, null),
            CouponCase(true, true, mapOf(1 to true, 2 to false), false, true, true),
            CouponCase(true, true, mapOf(1 to true), false, false, false),
            CouponCase(true, true, mapOf(1 to false, 2 to false), true, true, false),
            CouponCase(true, true, mapOf(1 to false), true, true, true),
            CouponCase(true, true, mapOf(1 to false), false, true, false),
        )
        for (c in cases) {
            val decision = GlamourFashionCouponDecision(
                period = if (c.isActive) periodActive else periodInactive,
                stylistStatus = c.isStylist?.let { GlamourFashionStylistStatus.of(isStylist = it) },
                equipmentIds = setOf(1, 2),
                mallFashionStatus = c.mall,
                originalHasCoupon = c.original,
                isAttaching = c.attaching,
            )
            assertEquals(c.expected, decision.submittedValue)
        }
    }

    private data class CouponCase(
        val isStylist: Boolean?,
        val isActive: Boolean,
        val mall: Map<Int, Boolean>,
        val original: Boolean,
        val attaching: Boolean,
        val expected: Boolean?,
    )
}
