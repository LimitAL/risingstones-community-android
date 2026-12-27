package top.cxmeow.risingstones.feature.dynamic.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.feature.dynamic.domain.*
import top.cxmeow.risingstones.network.*
import java.time.Instant

class DynamicParityDataTest {
    @Test
    fun parsesEnrichedOriginsMetadataEntryFieldsAndCommentFields() = runTest {
        val body = """
        {
          "code": 10000,
          "data": {
            "count": 6,
            "rows": [
              {
                "id": 101,
                "from": 11,
                "from_id": "900",
                "is_mine": 1,
                "ip_location": "上海",
                "is_spoiler": 1,
                "mask_time": "2026-10-12 20:38:44",
                "created_at": "2026-10-12 10:00:00",
                "mask_content": "<p>Review text</p>",
                "from_info": {
                  "item_id": 505,
                  "review_comment_id": 901,
                  "item_title": "Futures Rewritten",
                  "sub_title": "Ultimate Raid",
                  "score": 9,
                  "main_pic": "https://cdn.test/fru.png",
                  "mask_content": "<p>Great fight <span class=\"spoiler\"><span>phase 5</span></span>!</p>"
                }
              },
              {
                "id": 102,
                "from": 6,
                "from_id": "60",
                "created_at": "2026-10-14T09:02:10.000Z",
                "from_info": {
                  "id": 61,
                  "fb_name": "AAC Light-heavyweight M4S",
                  "fb_type": "零式",
                  "team_composition": "满编小队",
                  "response_num": 5,
                  "labelInfo": [{"name": "欢迎跨区"}],
                  "custom_label": "logs蓝紫,周二清CD"
                }
              },
              {
                "id": 103,
                "from": 7,
                "from_id": "70",
                "from_info": {
                  "guild_name": "Seventh Dawn",
                  "cover_pic": "https://cdn.test/fc.png",
                  "labelInfo": [{"name": "休闲"}],
                  "response_num": 2
                }
              },
              {
                "id": 104,
                "from": 8,
                "from_id": "80",
                "from_info": {
                  "rp_name": "Last Stand Cafe",
                  "profile": "Warm tea",
                  "custom_label": "轻RP",
                  "star_count": 12,
                  "comment_count": 4
                }
              },
              {
                "id": 105,
                "from": 2,
                "from_id": "10",
                "from_info": {
                  "posts_id": 222,
                  "title": "Guide Post",
                  "part_parent_name": "Jobs",
                  "part_name": "Paladin",
                  "like_count": 33,
                  "star_count": 14,
                  "comment_count": 7
                }
              },
              {
                "id": 106,
                "from": 5,
                "from_id": "50",
                "from_info": {
                  "title": "Looking for sprout",
                  "identity": "1",
                  "detail_mask": "<p>Help <span class=\"spoiler\"><span>secret</span></span></p>",
                  "response_num": 3
                }
              }
            ]
          }
        }
        """.trimIndent()

        val api = createService { body }
        val feed = api.fetchFeed(DynamicListQuery())
        assertEquals(6, feed.items.size)

        val review = feed.items[0]
        assertTrue(review.isMine)
        assertEquals("上海", review.ipLocation)
        assertTrue(review.isSpoiler)
        assertEquals(
            Instant.parse("2026-10-12T12:38:44Z"), // Asia/Shanghai 20:38:44 == UTC 12:38:44
            review.createdAt,
        )
        val reviewRef = review.reference!!
        assertEquals(DynamicOrigin.AdventureReview, reviewRef.origin)
        assertEquals("505", reviewRef.id)
        assertEquals("901", reviewRef.reviewCommentId)
        assertEquals("Futures Rewritten", reviewRef.title)
        assertEquals("Ultimate Raid", reviewRef.section)
        assertEquals(4.5, reviewRef.stars!!, 0.0)
        assertEquals("Great fight [剧透]!", reviewRef.description)
        assertEquals(listOf("https://cdn.test/fru.png"), reviewRef.imageUrls)

        val duty = feed.items[1]
        assertEquals(Instant.parse("2026-10-14T09:02:10Z"), duty.createdAt)
        assertEquals("61", duty.reference!!.id)
        assertEquals("AAC Light-heavyweight M4S", duty.reference!!.title)
        assertEquals("零式 · 满编小队", duty.reference!!.description)
        assertEquals(listOf("欢迎跨区", "logs蓝紫", "周二清CD"), duty.reference!!.labels)
        assertEquals("欢迎跨区 · logs蓝紫 · 周二清CD", duty.reference!!.section)
        assertEquals(5, duty.reference!!.responseCount)

        val guild = feed.items[2]
        assertEquals("70", guild.reference!!.id)
        assertEquals("Seventh Dawn", guild.reference!!.title)
        assertEquals(listOf("https://cdn.test/fc.png"), guild.reference!!.imageUrls)
        assertEquals(2, guild.reference!!.responseCount)

        val rp = feed.items[3]
        assertEquals("Last Stand Cafe", rp.reference!!.title)
        assertEquals("Warm tea", rp.reference!!.description)
        assertEquals(12, rp.reference!!.favoriteCount)
        assertEquals(4, rp.reference!!.commentCount)

        val post = feed.items[4]
        assertEquals("222", post.reference!!.id)
        assertEquals("Jobs · Paladin", post.reference!!.section)
        assertEquals(33, post.reference!!.likeCount)
        assertEquals(14, post.reference!!.favoriteCount)
        assertEquals(7, post.reference!!.commentCount)

        val beginner = feed.items[5]
        assertEquals("1", beginner.reference!!.section)
        assertEquals("Help [剧透]", beginner.reference!!.description)

        val commentBody = """
        {
          "code": 10000,
          "data": {
            "count": 1,
            "rows": [
              {
                "id": 99,
                "uuid": "u1",
                "character_name": "Author",
                "mask_content": "<p>Reply</p>",
                "is_like": 1,
                "is_dynamic_author": 1,
                "is_mine": 1,
                "ip_location": "四川"
              }
            ]
          }
        }
        """.trimIndent()
        val commentApi = createService { commentBody }
        val comments = commentApi.fetchComments(101, DynamicListQuery())
        val comment = comments.items.single()
        assertTrue(comment.isLiked)
        assertTrue(comment.isPostAuthor)
        assertTrue(comment.isMine)
        assertEquals("四川", comment.ipLocation)
    }

    private fun createService(handler: (RisingStonesHttpRequest) -> String): DynamicApiService {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest) =
                RisingStonesHttpResponse(200, emptyMap(), handler(request).encodeToByteArray())
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.DynamicRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "fixture-only")
            }
        }
        return DynamicApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)
    }
}
