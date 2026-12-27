package top.cxmeow.risingstones.feature.message.data

import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.feature.message.domain.*
import top.cxmeow.risingstones.network.*

class MessageInteractionParityTest {
    @Test fun mentionsPreserveRootFallbackDeletedRpAndAtPrefix() = runTest {
        val fixture = Fixture("""{"rows":[
          {"id":1,"from":3,"from_id":10,"from_root_id":20,"posts_type":1,"posts_title":"Post","posts_author_name":"Writer","part_name":"Board","content":"Hello","at_character_name":"Mentioned","uuid":"author","character_name":"Author","avatar":"https://static.web.sdo.com/a.png"},
          {"id":2,"from":4,"from_id":11,"from_root_id":0,"posts_type":2,"content":"<span class='at-text'>@Name</span>"},
          {"id":3,"from":3,"from_id":12,"posts_type":0},
          {"id":4,"from":6,"from_root_id":0,"rp_id":99,"rp_name":"RP"}
        ]}""")
        val page=fixture.service.readMessages(MessageQuery(MessageCategory.Mentions))
        assertTrue(page.hasMore)
        assertEquals(MessageTarget(MessageTargetKind.Post,20),page.items[0].target)
        assertEquals("Mentioned",page.items[0].interactionMention!!.mentionedName)
        assertEquals("Board · Writer",page.items[0].interactionMention!!.subject.detail)
        assertEquals("author",page.items[0].interactionMention!!.author!!.uuid)
        assertEquals(MessageTarget(MessageTargetKind.Guide,11),page.items[1].target)
        assertEquals(MessageMentionPlace.Comment,page.items[1].interactionMention!!.place)
        assertNull(page.items[1].interactionMention!!.mentionedName)
        assertTrue(page.items[2].interactionMention!!.subject.deleted);assertEquals(MessageTarget(MessageTargetKind.GuildPhoto,9),page.items[2].target)
        assertEquals(MessageTarget(MessageTargetKind.RolePlayRecruitment,99),page.items[3].target)
        assertEquals(1,fixture.requests.size)
    }
    @Test fun mentionDynamicVendorSpellingAndSparseInvalidRowsRemainPageable() = runTest {
        val fixture=Fixture("""{"count":0,"rows":[{"id":1,"from":2,"from_root_id":88,"dynamic_content":"<p>Body</p>","dynamic_author_name":"Writer","dynamic_avator":"https://static.web.sdo.com/avatar.png","created_at":"1794250000"},{}]}""")
        val page=fixture.service.readMessages(MessageQuery(MessageCategory.Mentions,page=3))
        assertEquals(2,page.items.size);assertFalse(page.hasMore)
        assertNull(page.items.last().interactionMention)
        assertEquals(Instant.ofEpochSecond(1794250000),page.items.first().createdAt)
        assertEquals("https://static.web.sdo.com/avatar.png",page.items.first().interactionMention!!.subject.coverUrl)
        fixture.data="""{"rows":[{}, {"from":0,"from_id":0,"from_root_id":0}]}"""
        val invalidPage=fixture.service.readMessages(MessageQuery(MessageCategory.Mentions))
        assertTrue(invalidPage.hasMore);assertTrue(invalidPage.items.all { it.interactionMention == null })
        fixture.data="""{"rows":[]}"""
        assertFalse(fixture.service.readMessages(MessageQuery(MessageCategory.Mentions)).hasMore)
    }
    @Test fun likesSeparateCommentSubjectFavoriteAndPhoto() = runTest {
        val fixture=Fixture("""[
          {"id":1,"like_from":4,"posts_id":7,"title":"Post","mask_content":"<p>Comment</p>","comment_pic":"https://static.web.sdo.com/comment.png","like_uuid":"liker","character_name":"Liker","from_avatar":"https://static.web.sdo.com/avatar.png"},
          {"id":2,"like_from":9,"glamour_id":8,"title":"Glamour","desc":"Description","main_image":"https://static.web.sdo.com/cover.png","favorite_uuid":"collector","like_uuid":"wrong","character_name":"Collector"},
          {"id":3,"like_from":6,"guild_photo_id":9},
          {"id":4,"like_from":99}
        ]""")
        val page=fixture.service.readMessages(MessageQuery(MessageCategory.Likes))
        assertFalse(page.hasMore)
        assertEquals(MessageLikeTargetKind.Comment,page.items[0].interactionLike!!.targetKind)
        assertEquals("<p>Comment</p>",page.items[0].interactionLike!!.commentHtml)
        assertEquals("Post",page.items[0].interactionLike!!.subject!!.titleHtml)
        assertEquals(listOf("https://static.web.sdo.com/comment.png"),page.items[0].imageUrls)
        assertEquals(MessageLikeAction.Favorite,page.items[1].interactionLike!!.action)
        assertEquals("collector",page.items[1].interactionLike!!.author!!.uuid)
        assertEquals("Description",page.items[1].interactionLike!!.subject!!.detail)
        assertNull(page.items[2].interactionLike!!.subject);assertEquals(MessageTarget(MessageTargetKind.GuildPhoto,9),page.items[2].target)
        assertEquals(MessageLikeTargetKind.Other,page.items[3].interactionLike!!.targetKind)
    }
    @Test fun recruitmentFourChannelsKeepResponderContactAndEndedGate() = runTest {
        for(channel in MessageRecruitmentChannel.entries) {
            val fixture=Fixture("""{"count":11,"rows":[{"recruit_response_id":1,"id":42,"status":1,"title":"Title","fb_name":"Duty","guild_name":"Guild","identity":2,"fb_type":"Raid","guild_tag":"TAG","category_name":"Event","uuid":"responder","character_name":"Responder","response_avatar":"https://static.web.sdo.com/responder.png","avatar":"https://static.web.sdo.com/wrong.png","contact_info_mask":" Private contact ","created_at":"1794250000"}]}""")
            val query=MessageQuery(MessageCategory.Recruitment,recruitmentChannel=channel)
            val page=fixture.service.readMessages(query);val item=page.items.single();val meta=item.recruitment!!
            assertTrue(page.hasMore);assertTrue(meta.isRecruiting)
            assertEquals("responder",meta.responder!!.uuid);assertEquals("https://static.web.sdo.com/responder.png",meta.responder!!.avatarUrl)
            assertEquals("Private contact",item.contactInformation?.trim())
            assertEquals(Instant.ofEpochSecond(1794250000),item.createdAt)
            assertEquals(MessageTarget(MessageTargetKind.Recruitment,42,channel),item.target)
            when(channel) {
                MessageRecruitmentChannel.Beginner -> {assertEquals(MessageResponseIdentity.LookingForMentor,meta.identity);assertEquals("Title",meta.title)}
                MessageRecruitmentChannel.Duty -> {assertEquals("Raid",meta.badge);assertEquals("Duty",meta.title)}
                MessageRecruitmentChannel.Guild -> {assertEquals("TAG",meta.badge);assertEquals("Guild",meta.title)}
                MessageRecruitmentChannel.Other -> assertEquals("Event",meta.badge)
            }
            fixture.data=fixture.data.replace("\"status\":1","\"status\":0")
            val ended=fixture.service.readMessages(query).items.single()
            assertEquals(item.target,ended.target);assertFalse(ended.recruitment!!.isRecruiting)
            assertEquals(item.key,ended.key)
        }
    }
    @Test fun invalidIdentitiesUrlsAndTimesDoNotInventActorOrNavigation() = runTest {
        val fixture=Fixture("""{"rows":[{"id":1,"from":6,"rp_id":-1,"uuid":true,"character_name":"Wrong","avatar":"https://untrusted.invalid/a.png","created_at":"NaN"}]}""")
        val item=fixture.service.readMessages(MessageQuery(MessageCategory.Mentions)).items.single()
        assertNull(item.interactionMention!!.author);assertNull(item.target);assertNull(item.createdAt)
        assertEquals(Instant.parse("2026-11-10T13:14:03Z"),interactionDate("2026-11-10 21:14:03"))
        for(value in listOf("0","-1","Infinity","1e100","bad"))assertNull(interactionDate(value))
    }
    @Test fun numericActorsMatchAuthorMapForAllThreeNewBoardsWithoutPrecisionLoss() = runTest {
        for (category in listOf(MessageCategory.Mentions,MessageCategory.Likes,MessageCategory.Recruitment)) {
            for (uuid in listOf("123", "922337203685477580812345")) {
                val row="""{"id":1,"recruit_response_id":1,"from":1,"from_id":8,"like_from":9,"uuid":$uuid,"favorite_uuid":$uuid,"character_name":"Author"}"""
                val fixture=Fixture(if(category==MessageCategory.Likes) "[$row]" else """{"rows":[$row]}""")
                val page=fixture.service.readMessagesWithAuthors(MessageQuery(category))
                val item=page.page.items.single()
                val author=item.interactionMention?.author ?: item.interactionLike?.author ?: item.recruitment?.responder
                assertEquals(uuid,author!!.uuid)
                assertEquals(MessageAuthorTarget.Community(uuid),page.authorsByKey[item.key])
            }
        }
    }
    @Test fun malformedOrMissingActorsNeverFallBackToRecordOrOtherActor() = runTest {
        for (uuid in listOf("true","false","0","-1","1.5","1e3","null","\"-\"","\"***\"")) {
            val fixture=Fixture("""[{"id":99,"like_from":9,"favorite_uuid":$uuid,"like_uuid":"wrong","character_name":"Author"}]""")
            val page=fixture.service.readMessagesWithAuthors(MessageQuery(MessageCategory.Likes))
            assertNull(page.page.items.single().interactionLike!!.author)
            assertFalse(page.authorsByKey.values.contains(MessageAuthorTarget.Community("wrong")))
        }
        val fixture=Fixture("""{"rows":[{"id":99,"from":1,"from_id":8,"uuid":123}]}""")
        val page=fixture.service.readMessagesWithAuthors(MessageQuery(MessageCategory.Mentions))
        assertNull(page.page.items.single().interactionMention!!.author)
        assertEquals(MessageAuthorTarget.Community("123"),page.authorsByKey[page.page.items.single().key])
    }
    private class Fixture(var data:String) {
        val requests=mutableListOf<RisingStonesHttpRequest>()
        val transport=object:RisingStonesHttpClient {
            override suspend fun execute(request:RisingStonesHttpRequest):RisingStonesHttpResponse {
                check(request.url.startsWith("https://synthetic.invalid/api/home/sysMsg/"))
                check(request.method==RisingStonesHttpMethod.Get)
                requests+=request
                return RisingStonesHttpResponse(200,emptyMap(),"""{"code":10000,"data":$data}""".encodeToByteArray())
            }
        }
        val provider=object:RisingStonesSessionProvider {
            override val capabilities=setOf(RisingStonesCapability.MessageRead)
            override suspend fun currentAuthorizer()=RisingStonesRequestAuthorizer { _, sink -> sink.set("X-Test-Authorization","synthetic") }
            override suspend fun refreshAuthorizer()=currentAuthorizer()
        }
        val service=MessageApiService(RisingStonesPublicApiClient(transport,listOf("https://synthetic.invalid")),provider)
    }
}
