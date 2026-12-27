package top.cxmeow.risingstones.feature.recruitment.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentDetail
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentSummary
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.MyDutyRecruitmentPage
import top.cxmeow.risingstones.feature.recruitment.domain.OtherRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentActionEligibilityService
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentInteractionService
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentProfileAndInteractionService
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentResponseEligibilityService
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentCard
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentType
import top.cxmeow.risingstones.feature.recruitment.domain.StarredRolePlayRecruitment
import top.cxmeow.risingstones.feature.recruitment.domain.UserCommunityRecruitmentPage

@OptIn(ExperimentalCoroutinesApi::class)
class RecruitmentExtendedInteractionTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun guildAndOtherResponsesWorkWhenProfileAndInteractionServiceIsSupported() = runTest {
        val base = FakeDutyRecruitmentService()
        val service = FullFakeService(base)
        val model = DutyRecruitmentViewModel(service, autoLoadList = false)

        model.selectBoard(RecruitmentBoardKind.Guild, loadList = false)
        model.selectDetail(12)
        advanceUntilIdle()
        assertTrue(model.canRespond)
        model.respond("Guild QQ")
        advanceUntilIdle()
        assertEquals(listOf(12 to "Guild QQ"), service.guildResponses)
        assertEquals("Guild Contact", model.state.value.responseContactInfo)
        assertTrue(model.state.value.communityDetail?.summary?.guild?.isResponded == true)

        model.selectBoard(RecruitmentBoardKind.Other, loadList = false)
        model.selectDetail(13)
        advanceUntilIdle()
        assertTrue(model.canRespond)
        model.respond("Other QQ")
        advanceUntilIdle()
        assertEquals(listOf(13 to "Other QQ"), service.otherResponses)
        assertEquals("Other Contact", model.state.value.responseContactInfo)
        assertTrue(model.state.value.communityDetail?.summary?.other?.isResponded == true)
    }

    @Test
    fun rolePlayStarToggleUpdatesDetailState() = runTest {
        val base = FakeDutyRecruitmentService()
        val service = FullFakeService(base)
        val model = DutyRecruitmentViewModel(service, autoLoadList = false)

        model.selectBoard(RecruitmentBoardKind.RolePlay, loadList = false)
        model.selectDetail(14)
        advanceUntilIdle()
        assertEquals(false, model.state.value.communityDetail?.summary?.rolePlay?.isStarred)

        model.toggleRolePlayStar()
        advanceUntilIdle()
        assertEquals(true, model.state.value.communityDetail?.summary?.rolePlay?.isStarred)

        model.toggleRolePlayStar()
        advanceUntilIdle()
        assertEquals(false, model.state.value.communityDetail?.summary?.rolePlay?.isStarred)
    }
}

private class FullFakeService(
    private val base: FakeDutyRecruitmentService,
) : RecruitmentInteractionService by base,
    RecruitmentResponseEligibilityService,
    RecruitmentActionEligibilityService,
    RecruitmentProfileAndInteractionService {

    override val canAttemptAuthenticatedWrites = true
    val guildResponses = mutableListOf<Pair<Int, String>>()
    val otherResponses = mutableListOf<Pair<Int, String>>()
    private var starred = false

    override suspend fun fetchDutyInteractionDetail(id: Int) =
        top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentInteractionDetail(
            base.fetchDutyRecruitmentDetail(id),
            false,
        )

    override suspend fun fetchCommunityInteractionDetail(id: Int, kind: CommunityRecruitmentKind) =
        top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentInteractionDetail(
            fetchCommunityRecruitmentDetail(id, kind),
            false,
        )

    override suspend fun fetchCommunityRecruitmentDetail(id: Int, kind: CommunityRecruitmentKind): CommunityRecruitmentDetail {
        val summary = when (kind) {
            CommunityRecruitmentKind.Guild -> {
                val card = GuildRecruitmentCard("Moon", "MOON", "陆行鸟", null, null, null, null, emptyList(), null)
                CommunityRecruitmentSummary(id, kind, "Moon", "Lead", null, null, null, null, null, guild = card)
            }
            CommunityRecruitmentKind.Other -> {
                val card = OtherRecruitmentCard("Maps", "Treasure", "Desc", "Author", null, null, null, null, 0)
                CommunityRecruitmentSummary(id, kind, "Treasure", "Author", null, null, null, null, null, other = card)
            }
            CommunityRecruitmentKind.RolePlay -> {
                val card = RolePlayRecruitmentCard("Cafe", listOf(RolePlayRecruitmentType.Light), "Bio", "20:00", emptyList(), null, isStarred = starred)
                CommunityRecruitmentSummary(id, kind, "Cafe", "Owner", null, null, null, null, null, rolePlay = card)
            }
            CommunityRecruitmentKind.Beginner -> base.fetchCommunityRecruitmentDetail(id, kind).summary
        }
        return CommunityRecruitmentDetail(summary, emptyList(), emptyList())
    }

    override suspend fun fetchUserDutyRecruitments(uuid: String, page: Int, limit: Int) =
        MyDutyRecruitmentPage(emptyList(), page, true)

    override suspend fun fetchUserCommunityRecruitments(uuid: String, kind: CommunityRecruitmentKind, page: Int, limit: Int) =
        UserCommunityRecruitmentPage(emptyList(), page, true)

    override suspend fun respondToGuildRecruitment(id: Int, contactInfo: String): String {
        guildResponses += id to contactInfo
        return "Guild Contact"
    }

    override suspend fun respondToOtherRecruitment(id: Int, contactInfo: String): String {
        otherResponses += id to contactInfo
        return "Other Contact"
    }

    override suspend fun toggleRolePlayStar(id: Int): Boolean {
        starred = !starred
        return starred
    }

    override suspend fun fetchStarredRolePlayRecruitments(): List<StarredRolePlayRecruitment> = emptyList()
}
