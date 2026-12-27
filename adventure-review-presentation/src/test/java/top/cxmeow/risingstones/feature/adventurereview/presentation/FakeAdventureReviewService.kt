package top.cxmeow.risingstones.feature.adventurereview.presentation

import java.time.Instant
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewAuthor
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategory
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentContext
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewImageUpload
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemDetail
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewLikeResult
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewQualification
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScoreDistribution
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSidebar

internal class FakeAdventureReviewService : AdventureReviewService {
    override var canPerformAuthenticatedWrites: Boolean = true

    var categories: List<AdventureReviewCategory> = listOf(
        AdventureReviewCategory(1, "高难度副本", "High-End Duties"),
        AdventureReviewCategory(2, "商城外观", "Online Store"),
    )
    val itemPages = mutableMapOf<Pair<Int, Int>, AdventureReviewItemPage>()
    val searchPages = mutableMapOf<Pair<String, Int>, AdventureReviewItemPage>()
    var detail: AdventureReviewItemDetail = sampleDetail(204)
    val commentPages = mutableMapOf<Pair<AdventureReviewCommentOrder, Int>, AdventureReviewCommentPage>()
    val replyPages = mutableMapOf<Triple<Int, AdventureReviewCommentOrder, Int>, AdventureReviewCommentPage>()
    var myReviewsPage: AdventureReviewCommentPage = AdventureReviewCommentPage(emptyList(), 0, 1)
    var qualification: AdventureReviewQualification = AdventureReviewQualification(true, "已通关")
    var commentContexts = mutableMapOf<Int, AdventureReviewCommentContext>()

    var failCategories: Throwable? = null
    var failItems: Throwable? = null
    var failSearch: Throwable? = null
    var failDetail: Throwable? = null
    var failComments: Throwable? = null
    var failReplies: Throwable? = null
    var failQualification: Throwable? = null
    var failLike: Throwable? = null
    var failDelete: Throwable? = null
    var failPublish: Throwable? = null
    var failReply: Throwable? = null

    var likeResultValue: Int = 1
    var nextPublishedId: Int = 9001
    var nextReplyId: Int = 9101
    val deletedIds = mutableListOf<Int>()
    val publishedDrafts = mutableListOf<AdventureReviewPublishDraft>()
    val submittedReplies = mutableListOf<AdventureReviewReplyDraft>()

    override suspend fun fetchCategories(): List<AdventureReviewCategory> {
        failCategories?.let { throw it }
        return categories
    }

    override suspend fun fetchItems(categoryId: Int, page: Int, limit: Int): AdventureReviewItemPage {
        failItems?.let { throw it }
        return itemPages[categoryId to page] ?: AdventureReviewItemPage(
            items = listOf(sampleItem(categoryId * 100 + page, "条目 $categoryId-$page")),
            totalCount = 1,
            page = page,
            isSpoilerMasked = false,
        )
    }

    override suspend fun searchItems(keyword: String, page: Int, limit: Int): AdventureReviewItemPage {
        failSearch?.let { throw it }
        return searchPages[keyword to page] ?: AdventureReviewItemPage(
            items = emptyList(),
            totalCount = 0,
            page = page,
        )
    }

    override suspend fun fetchItemDetail(id: Int): AdventureReviewItemDetail {
        failDetail?.let { throw it }
        return detail
    }

    override suspend fun fetchComments(
        itemId: Int,
        order: AdventureReviewCommentOrder,
        page: Int,
        limit: Int,
    ): AdventureReviewCommentPage {
        failComments?.let { throw it }
        return commentPages[order to page] ?: AdventureReviewCommentPage(emptyList(), 0, page)
    }

    override suspend fun fetchReplies(
        rootId: Int,
        order: AdventureReviewCommentOrder,
        page: Int,
        limit: Int,
    ): AdventureReviewCommentPage {
        failReplies?.let { throw it }
        return replyPages[Triple(rootId, order, page)] ?: AdventureReviewCommentPage(emptyList(), 0, page)
    }

    override suspend fun fetchCommentContext(id: Int): AdventureReviewCommentContext =
        commentContexts[id] ?: throw IllegalArgumentException("Missing context $id")

    override suspend fun fetchSidebar(): AdventureReviewSidebar = AdventureReviewSidebar(false, emptyList())

    override suspend fun fetchQualification(itemId: Int): AdventureReviewQualification {
        failQualification?.let { throw it }
        return qualification
    }

    override suspend fun fetchMyReviews(itemId: Int, page: Int, limit: Int): AdventureReviewCommentPage =
        myReviewsPage

    override suspend fun publishReview(draft: AdventureReviewPublishDraft): Int {
        failPublish?.let { throw it }
        publishedDrafts += draft
        return nextPublishedId++
    }

    override suspend fun submitReply(draft: AdventureReviewReplyDraft): Int {
        failReply?.let { throw it }
        submittedReplies += draft
        return nextReplyId++
    }

    override suspend fun toggleLike(commentId: Int): AdventureReviewLikeResult {
        failLike?.let { throw it }
        return AdventureReviewLikeResult(likeResultValue)
    }

    override suspend fun deleteComment(id: Int) {
        failDelete?.let { throw it }
        deletedIds += id
    }

    override suspend fun uploadImage(image: AdventureReviewImageUpload): String =
        "https://ff14risingstones.gcloud.com.cn/adventure/uploaded.png"
}

internal fun sampleItem(id: Int, title: String = "绝龙诗"): AdventureReviewItem = AdventureReviewItem(
    id = id,
    title = title,
    subtitle = "绝境战",
    scoreCount = 120,
    averageScore = 9.6,
    qualificationText = "通关副本即可点评",
    categoryNames = listOf("高难度副本"),
)

internal fun sampleDetail(id: Int): AdventureReviewItemDetail = AdventureReviewItemDetail(
    item = sampleItem(id),
    qualificationType = 2,
    commentCount = 2,
    categories = listOf(AdventureReviewCategory(1, "高难度副本")),
    ranks = emptyList(),
    distribution = AdventureReviewScoreDistribution(listOf(2, 3, 5, 10, 100), 120),
)

internal fun sampleComment(
    id: Int,
    rootId: Int = 0,
    parentId: Int = 0,
    childCount: Int = 0,
    score: Int? = if (rootId == 0) 9 else null,
    likeCount: Int = 3,
    isLiked: Boolean = false,
    isMine: Boolean = false,
    bodyText: String = "点评内容 $id",
    createdAt: Instant = Instant.parse("2026-09-20T10:00:00Z"),
): AdventureReviewComment = AdventureReviewComment(
    id = id,
    itemId = 204,
    rootId = rootId,
    parentId = parentId,
    author = AdventureReviewAuthor("uuid-$id", "冒险者$id", "陆行鸟", "红玉海"),
    bodyText = bodyText,
    bodySegments = emptyList(),
    imageUrls = emptyList(),
    createdAt = createdAt,
    likeCount = likeCount,
    isLiked = isLiked,
    isMine = isMine,
    childCount = childCount,
    score = score?.let { AdventureReviewScore.of(it) },
)
