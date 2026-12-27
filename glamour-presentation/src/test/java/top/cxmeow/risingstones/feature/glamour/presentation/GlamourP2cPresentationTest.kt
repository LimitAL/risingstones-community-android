package top.cxmeow.risingstones.feature.glamour.presentation

import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAccessorySearchResult
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAuthor
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAuthorProfile
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDetail
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSearchResult
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionExchangedPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoodsPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListOrder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPeriod
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecordPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSeasonService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionShippingAddress
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSignUpCondition
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionStylistStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFavoriteFolder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourGlassesSearchGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourImageUpload
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListingSummary
import top.cxmeow.risingstones.feature.glamour.domain.GlamourProfileStatistics
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRace
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationsState
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraft
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftStore
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEligibility
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionSource
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTribe

@OptIn(ExperimentalCoroutinesApi::class)
class GlamourP2cPresentationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun recommendationsLoadSilentlyExcludeCurrentAndHideOnError() = runTest {
        val service = P2cFakeService().apply {
            recommendations = listOf(summary(1), summary(2), summary(3), summary(4), summary(5))
        }
        val viewModel = GlamourViewModel(service)
        advanceUntilIdle()

        viewModel.selectDetail(2)
        advanceUntilIdle()
        val loaded = viewModel.recommendationsState.value as GlamourRecommendationsState.Loaded
        assertEquals(listOf(1, 3, 4), loaded.items.map { it.id })

        service.failRecommendations = true
        viewModel.selectDetail(1)
        advanceUntilIdle()
        assertEquals(GlamourRecommendationsState.Hidden, viewModel.recommendationsState.value)

        viewModel.clearSelection()
        assertEquals(GlamourRecommendationsState.Idle, viewModel.recommendationsState.value)
    }

    @Test
    fun togglePinReordersItemsAndFolderValidationUsesGraphemeClusters() = runTest {
        val service = P2cFakeService()
        val viewModel = GlamourViewModel(service)
        advanceUntilIdle()

        assertTrue(viewModel.canWriteGlamour)
        viewModel.togglePin(3)
        advanceUntilIdle()
        assertEquals(listOf(3, 1, 2), viewModel.state.value.items.map { it.id })
        assertEquals(listOf(true, true, false), viewModel.state.value.items.map { it.isPinned })

        viewModel.createFolder("😀".repeat(20), true)
        advanceUntilIdle()
        assertEquals(listOf("😀".repeat(20)), service.createdFolders)

        viewModel.createFolder("😀".repeat(21), true)
        advanceUntilIdle()
        assertEquals(1, service.createdFolders.size)
        assertTrue(viewModel.state.value.folderMutationError != null)
    }

    @Test
    fun submissionViewModelManagesDraftsImagesCouponDecisionAndHiddenEditGate() = runTest {
        val service = P2cFakeService()
        val draftStore = FakeDraftStore().apply {
            stored["acct-a"] = GlamourSubmissionDraft(
                form = GlamourSubmissionForm(title = "草稿标题", raceId = 4, genderId = 2),
                imageUrls = listOf("https://img.test/draft.png"),
            )
        }
        val createVm = GlamourSubmissionViewModel(service, draftStore, "acct-a")
        createVm.checkEligibility()
        createVm.loadCatalog()
        createVm.loadFashionContext()
        createVm.checkDraft()
        advanceUntilIdle()

        assertEquals(GlamourSubmissionEligibility.Eligible, createVm.state.value.eligibility)
        assertTrue(createVm.state.value.restorableDraft != null)
        createVm.restoreDraft()
        assertEquals("草稿标题", createVm.state.value.form.title)

        createVm.setEquipment(
            GlamourEquipmentSlot.Body,
            GlamourSubmissionEquipment(7540, "春意礼服", dyeCount = 1),
        )
        advanceUntilIdle()
        assertTrue(createVm.state.value.fashionCouponDecision.isOffered)
        createVm.setAttachesFashionCoupon(true)

        createVm.uploadImage(GlamourImageUpload(byteArrayOf(1, 2), "image/png"))
        advanceUntilIdle()
        assertEquals(2, createVm.state.value.imageUrls.size)
        createVm.makeCoverImage(1)
        assertEquals("https://img.test/uploaded-1.png", createVm.state.value.imageUrls.first())

        createVm.submit()
        advanceUntilIdle()
        assertEquals(9001, createVm.state.value.submittedGlamourId)
        assertEquals(true, service.createdRequests.single().fashionCoupon)
        assertNull(draftStore.stored["acct-a"])

        val hiddenSource = GlamourSubmissionSource(
            id = 50,
            authorUuid = "u1",
            status = GlamourSubmissionStatus.Normal,
            isHidden = true,
            hiddenReason = "bad",
            updatedAt = "2026-10-03",
            imageUrls = listOf("https://img.test/1.png"),
            form = GlamourSubmissionForm(title = "旧标题", raceId = 4, genderId = 2),
        )
        val editVm = GlamourSubmissionViewModel(
            service,
            initialMode = GlamourSubmissionMode.Edit(hiddenSource),
        )
        editVm.updateTitle("仅改标题")
        editVm.submit()
        advanceUntilIdle()
        assertTrue(editVm.state.value.unchangedHiddenSubmissionError)
        assertTrue(service.updatedRequests.isEmpty())

        editVm.selectGender(1)
        editVm.submit()
        advanceUntilIdle()
        assertFalse(editVm.state.value.unchangedHiddenSubmissionError)
        assertEquals(1, service.updatedRequests.size)
    }

    @Test
    fun fashionSeasonViewModelSupportsAnonymousListAndStylistActions() = runTest {
        val service = P2cFakeService().apply { hasCommunityIdentity = false }
        val vm = GlamourFashionSeasonViewModel(service)
        vm.loadPeriodAndList(GlamourFashionListOrder.NewArrivals)
        advanceUntilIdle()
        assertEquals(3, vm.state.value.period?.id)
        assertEquals(1, vm.state.value.items.size)

        service.hasCommunityIdentity = true
        vm.loadStylistDashboard()
        advanceUntilIdle()
        assertTrue(vm.state.value.stylistStatus?.isStylist == true)
        assertTrue(vm.state.value.signUpCondition?.isEligible == true)

        vm.signUpStylist(true)
        advanceUntilIdle()
        vm.exchangeGoods(14, GlamourFashionShippingAddress("a", "b", "c", "d", "e", "f"))
        advanceUntilIdle()
        assertEquals(listOf(true), service.signUps)
        assertEquals("兑换成功", vm.state.value.noticeMessage)
    }

    @Test
    fun candidateSearchTypedSelectionPopulatesTypedIds() = runTest {
        val service = P2cFakeService()
        val vm = GlamourCandidateSearchViewModel(service)
        vm.search(GlamourCandidateKind.Equipment, "coat")
        advanceUntilIdle()
        val typed = vm.typedSelection(vm.state.value.items.single())
        assertEquals(1, typed.equipmentId)
        assertNull(typed.glassesId)
    }
}

private class FakeDraftStore : GlamourSubmissionDraftStore {
    val stored = mutableMapOf<String, GlamourSubmissionDraft>()
    override suspend fun loadDraft(identityScope: String) = stored[identityScope]
    override suspend fun saveDraft(draft: GlamourSubmissionDraft, identityScope: String) {
        if (draft.isEmpty) stored.remove(identityScope) else stored[identityScope] = draft
    }
    override suspend fun deleteDraft(identityScope: String) {
        stored.remove(identityScope)
    }
}

private class P2cFakeService :
    GlamourSubmissionService,
    GlamourFashionSeasonService,
    GlamourRecommendationService {
    override var hasCommunityIdentity = true
    override val canWriteGlamour = true
    var failRecommendations = false
    var recommendations = emptyList<GlamourListingSummary>()
    val createdFolders = mutableListOf<String>()
    val createdRequests = mutableListOf<GlamourSubmissionRequest>()
    val updatedRequests = mutableListOf<GlamourSubmissionRequest>()
    val signUps = mutableListOf<Boolean>()

    override suspend fun fetchGlamours(request: GlamourListRequest) = GlamourListPage(
        listOf(
            summary(1, isPinned = true),
            summary(2, isPinned = false),
            summary(3, isPinned = false),
        ),
        1,
        false,
    )

    override suspend fun fetchFavoriteFolders(authorId: String?) =
        listOf(GlamourFavoriteFolder(7, "Default", true, true, 0))

    override suspend fun createFavoriteFolder(name: String, isPublic: Boolean) {
        createdFolders += name
    }

    override suspend fun deleteFavoriteFolder(id: Int) = Unit
    override suspend fun fetchProfileStatistics(authorId: String?) = GlamourProfileStatistics(1, 2, 3)
    override suspend fun fetchAuthorProfile(authorId: String) =
        GlamourAuthorProfile(GlamourAuthor(authorId, "Hero", "W", "D", null), null, 0, 0, 0)

    override suspend fun followAuthor(authorId: String) = Unit
    override suspend fun cancelFollowAuthor(authorId: String) = Unit
    override suspend fun fetchRaces() = listOf(GlamourRace(4, "猫魅族"))
    override suspend fun searchEquipment(name: String, page: Int) =
        listOf(GlamourEquipmentSearchResult(1, "Coat", "", null, emptyList()))

    override suspend fun searchGlasses(name: String) = emptyList<GlamourGlassesSearchGroup>()
    override suspend fun searchOrnaments(name: String) = emptyList<GlamourAccessorySearchResult>()
    override suspend fun fetchDetail(id: Int) = GlamourDetail(
        id = id,
        title = "Look $id",
        description = "",
        imageUrls = emptyList(),
        author = GlamourAuthor("u", "Hero", "W", "D", null),
        likes = 0,
        favorites = 0,
        isLiked = false,
        isFavorite = false,
        createdAt = Instant.EPOCH,
        raceNames = listOf("猫魅族"),
        equipments = emptyList(),
        faceAccessory = null,
        fashionAccessory = null,
        genderIds = listOf(2),
        raceIds = listOf(4),
    )

    override suspend fun favorite(id: Int) = Unit
    override suspend fun cancelFavorite(id: Int) = Unit
    override suspend fun toggleLike(id: Int) = true

    override suspend fun fetchRecommendedGlamours(query: GlamourRecommendationQuery): List<GlamourListingSummary> {
        if (failRecommendations) throw IllegalStateException("fail")
        return recommendations
    }

    override suspend fun fetchGlassesById(id: Int): GlamourAccessorySearchResult? = null
    override suspend fun fetchOrnamentById(id: Int): GlamourAccessorySearchResult? = null
    override suspend fun fetchGlamourSubmissionEligibility() = GlamourSubmissionEligibility.Eligible
    override suspend fun fetchCurrentRisingStonesUuid() = "u1"
    override suspend fun fetchGlamourTribes() = listOf(GlamourTribe(7, 4, "逐日之民"))
    override suspend fun fetchGlamourDyes() = emptyList<GlamourDyeGroup>()
    override suspend fun searchGlamourSubmissionEquipment(query: GlamourSubmissionEquipmentQuery) =
        GlamourSubmissionEquipmentPage(emptyList(), 0)

    override suspend fun fetchGlamourEquipment(id: Int) = GlamourSubmissionEquipment(id, "Item")
    override suspend fun fetchGlamourSubmission(id: Int) = error("unused")
    override suspend fun uploadGlamourImage(image: GlamourImageUpload) = "https://img.test/uploaded-1.png"
    override suspend fun createGlamour(request: GlamourSubmissionRequest): Int {
        createdRequests += request
        return 9001
    }

    override suspend fun updateGlamour(id: Int, updatedAt: String?, request: GlamourSubmissionRequest) {
        updatedRequests += request
    }

    override suspend fun deleteGlamour(id: Int): String? = null
    override suspend fun toggleGlamourPin(id: Int) = Unit

    override suspend fun fetchFashionPeriod() =
        GlamourFashionPeriod(3, "第三期", null, null, null, null, 160, true)

    override suspend fun fetchFashionGlamours(query: GlamourFashionListQuery) =
        GlamourFashionListPage(listOf(summary(10)), "c1", false)

    override suspend fun fetchFashionStylistStatus() =
        GlamourFashionStylistStatus(true, true, 100, 50, 10, null)

    override suspend fun isMallFashionItem(id: Int) = id == 7540
    override suspend fun fetchFashionPointsRecords(page: Int, limit: Int) =
        GlamourFashionPointsRecordPage(emptyList(), 0, false)

    override suspend fun fetchFashionSignUpCondition() =
        GlamourFashionSignUpCondition(true, 4, false)

    override suspend fun signUpFashionStylist(autoAttachCoupon: Boolean) {
        signUps += autoAttachCoupon
    }

    override suspend fun batchAttachFashionCoupon() = 2
    override suspend fun fetchFashionPointsGoods(page: Int, limit: Int) =
        GlamourFashionGoodsPage(emptyList(), 0, false)

    override suspend fun fetchLastFashionShippingAddress(): GlamourFashionShippingAddress? = null
    override suspend fun exchangeFashionGoods(goodsId: Int, shippingAddress: GlamourFashionShippingAddress?) = "兑换成功"
    override suspend fun fetchFashionExchangedGoods(page: Int, limit: Int) =
        GlamourFashionExchangedPage(emptyList(), 0, false)
}

private fun summary(id: Int, isPinned: Boolean = false) = GlamourListingSummary(
    id = id,
    title = "Look $id",
    description = "",
    imageUrls = emptyList(),
    author = GlamourAuthor("u", "Hero", "W", "D", null),
    likes = 0,
    favorites = 0,
    isLiked = false,
    isFavorite = false,
    createdAt = null,
    jobIds = emptyList(),
    raceIds = emptyList(),
    genderIds = emptyList(),
    isPinned = isPinned,
)
