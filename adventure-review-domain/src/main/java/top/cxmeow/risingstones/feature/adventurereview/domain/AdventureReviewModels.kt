package top.cxmeow.risingstones.feature.adventurereview.domain

import java.time.Instant
import java.util.Locale
import kotlin.math.round
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerText

/** Adventure Review category (duties, store glamours, etc.). */
data class AdventureReviewCategory(
    val id: Int,
    val name: String,
    val englishName: String = "",
)

/** Summary item shared across home rails, category rankings, search results, and detail headers. */
data class AdventureReviewItem(
    val id: Int,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val imageUrl: String? = null,
    val onlineDate: Instant? = null,
    val qualificationText: String? = null,
    val scoreCount: Int = 0,
    val averageScore: Double? = null,
    val categoryNames: List<String> = emptyList(),
) {
    /** Average score formatted to one decimal place, or null if fewer than 10 ratings. */
    val averageScoreText: String?
        get() = averageScore?.let { String.format(Locale.US, "%.1f", it) }

    /** Average stars (0.0..5.0) rounded to the nearest half-star. */
    val averageStars: Double?
        get() = averageScore?.let { round(it) / 2.0 }

    /** High-rated qualified duty items earn laurel accents in detail score cards. */
    val isHighlyAcclaimed: Boolean
        get() = averageScore != null &&
            qualificationText != null &&
            averageScore >= ACCLAIMED_SCORE &&
            scoreCount >= ACCLAIMED_RATING_COUNT

    val scoreCountText: String
        get() = countText(scoreCount)

    companion object {
        private const val ACCLAIMED_SCORE = 9.5
        private const val ACCLAIMED_RATING_COUNT = 100

        fun countText(count: Int): String =
            if (count > 999) "999+" else count.toString()
    }
}

data class AdventureReviewItemPage(
    val items: List<AdventureReviewItem>,
    val totalCount: Int,
    val page: Int,
    val isSpoilerMasked: Boolean = false,
)

/** Heat ranking of an item within one category (ordered by rater count). */
data class AdventureReviewCategoryRank(
    val categoryId: Int,
    val categoryName: String,
    val rank: Int,
    val total: Int,
    val hotCount: Int,
)

/** One-to-five star rating distribution counts (index 0 = 1 star, index 4 = 5 stars). */
data class AdventureReviewScoreDistribution(
    val counts: List<Int>,
    val total: Int,
) {
    /** Floor percentages summing to 100, attributing remainder to the largest bucket (tie-breaking higher stars). */
    val percentages: List<Int>
        get() {
            val zeros = List(counts.size) { 0 }
            if (total <= 0 || counts.none { it > 0 }) return zeros
            val result = counts.map { it * 100 / total }.toMutableList()
            val remainder = 100 - result.sum()
            if (remainder > 0 && result.isNotEmpty()) {
                var largest = result.lastIndex
                for (index in result.indices.reversed()) {
                    if (result[index] > result[largest]) {
                        largest = index
                    }
                }
                result[largest] += remainder
            }
            return result
        }
}

data class AdventureReviewItemDetail(
    val item: AdventureReviewItem,
    val detailImageUrl: String? = null,
    val qualificationType: Int = 0,
    val commentCount: Int = 0,
    val categories: List<AdventureReviewCategory> = emptyList(),
    val ranks: List<AdventureReviewCategoryRank> = emptyList(),
    val distribution: AdventureReviewScoreDistribution,
    val itemShopUrl: String? = null,
    val itemShopSkuId: String? = null,
) {
    val id: Int get() = item.id
}

/** Five-tier rating label bucket matching the official 5-star breakdown. */
enum class AdventureReviewRatingTier(val level: Int, val labelKey: String) {
    Poor(1, "adventureReview.score.level1"),
    BelowAverage(2, "adventureReview.score.level2"),
    Okay(3, "adventureReview.score.level3"),
    Recommended(4, "adventureReview.score.level4"),
    HighlyRecommended(5, "adventureReview.score.level5");

    companion object {
        fun fromLevel(level: Int): AdventureReviewRatingTier = when (level) {
            1 -> Poor
            2 -> BelowAverage
            3 -> Okay
            4 -> Recommended
            else -> HighlyRecommended
        }
    }
}

/** Integer score 1..10 where 2 points equal 1 star. */
data class AdventureReviewScore(val value: Int) {
    init {
        require(value in 1..10) { "AdventureReviewScore must be in 1..10" }
    }

    val stars: Double get() = value / 2.0

    /** 1..5 bucket rounding half-stars upward (e.g., 7 -> 3.5 stars -> level 4). */
    val level: Int get() = (value + 1) / 2

    val ratingTier: AdventureReviewRatingTier get() = AdventureReviewRatingTier.fromLevel(level)

    companion object {
        fun of(value: Int): AdventureReviewScore? =
            if (value in 1..10) AdventureReviewScore(value) else null

        fun ofOrNull(value: Int): AdventureReviewScore? = of(value)

        fun fromStars(stars: Double): AdventureReviewScore? =
            of(round(stars * 2.0).toInt())
    }
}

data class AdventureReviewAuthor(
    val uuid: String,
    val characterName: String,
    val areaName: String = "",
    val groupName: String = "",
    val avatarUrl: String? = null,
    val adminTag: Int = 0,
) {
    val locationText: String
        get() = listOf(groupName, areaName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(" / ")
}

/** Rich-text segment inside a review or reply body, with optional spoiler span ID. */
data class AdventureReviewRichSegment(
    val id: Int,
    val content: Content,
    val spoilerId: Int? = null,
) {
    sealed interface Content {
        data class Text(val value: String) : Content
        data class Link(val text: String, val url: String) : Content
        data class Emoji(val number: Int) : Content
        data class Mention(val userId: String, val characterName: String, val text: String) : Content
    }
}

data class AdventureReviewReplyTarget(
    val uuid: String,
    val characterName: String,
)

/** Top-level review or nested reply. */
data class AdventureReviewComment(
    val id: Int,
    val itemId: Int,
    val rootId: Int,
    val parentId: Int,
    val author: AdventureReviewAuthor,
    val bodyText: String,
    val bodySegments: List<AdventureReviewRichSegment>,
    val imageUrls: List<String>,
    val createdAt: Instant? = null,
    val ipLocation: String? = null,
    val likeCount: Int = 0,
    val isLiked: Boolean = false,
    val isMine: Boolean = false,
    val childCount: Int = 0,
    val score: AdventureReviewScore? = null,
    val progressText: String? = null,
    val replyTo: AdventureReviewReplyTarget? = null,
) {
    val isReply: Boolean get() = rootId != 0 || parentId != 0

    /**
     * Plain text excerpt with inline `<span class="spoiler">` spans masked as `[剧透]`
     * for surfaces such as reply headers and report previews.
     */
    val spoilerMaskedBodyText: String
        get() {
            if (bodySegments.none { it.spoilerId != null }) {
                return if (bodySegments.isEmpty() && RisingStonesSpoilerText.containsSpoilerTag(bodyText)) {
                    RisingStonesSpoilerText.maskSpoilerPlainText(bodyText)
                } else {
                    bodyText
                }
            }
            val result = StringBuilder()
            var previousId: Int? = null
            for (segment in bodySegments) {
                val spoilerId = segment.spoilerId
                if (spoilerId != null) {
                    if (spoilerId != previousId) {
                        result.append(RisingStonesSpoilerText.DefaultInlinePlaceholder)
                    }
                } else {
                    when (val content = segment.content) {
                        is AdventureReviewRichSegment.Content.Text -> result.append(content.value)
                        is AdventureReviewRichSegment.Content.Link -> result.append(content.text)
                        is AdventureReviewRichSegment.Content.Emoji -> result.append("[emo${content.number}]")
                        is AdventureReviewRichSegment.Content.Mention -> result.append(content.text)
                    }
                }
                previousId = spoilerId
            }
            return result.toString()
        }

    /** Applies the toggle-like endpoint delta (>0 liked, <0 unliked, 0 unchanged). */
    fun applyLikeResult(value: Int): AdventureReviewComment {
        if (value == 0) return this
        val liked = value > 0
        if (liked == isLiked) return this
        return copy(
            likeCount = if (liked) likeCount + 1 else (likeCount - 1).coerceAtLeast(0),
            isLiked = liked,
        )
    }
}

data class AdventureReviewCommentPage(
    val comments: List<AdventureReviewComment>,
    val totalCount: Int,
    val page: Int,
)

data class AdventureReviewCommentContext(
    val comment: AdventureReviewComment,
    val parent: AdventureReviewComment? = null,
    val root: AdventureReviewComment? = null,
    val item: AdventureReviewItem? = null,
)

data class AdventureReviewSidebarSection(
    val category: AdventureReviewCategory,
    val items: List<AdventureReviewItem>,
)

data class AdventureReviewSidebar(
    val isSpoilerMasked: Boolean,
    val sections: List<AdventureReviewSidebarSection>,
)

data class AdventureReviewQualification(
    val isPassed: Boolean,
    val progressText: String? = null,
)

/** Comment sort order; top-level reviews and replies use distinct wire strings for hottest. */
enum class AdventureReviewCommentOrder(
    val commentQueryValue: String,
    val replyQueryValue: String,
) {
    Hottest("like_count", "hottest"),
    Latest("latest", "latest"),
    Earliest("earliest", "earliest"),
}

enum class AdventureReviewDynamicVisibility(val wireValue: String) {
    Everyone("1"),
    MutualFollowers("2"),
    OnlyMe("3"),
}

data class AdventureReviewDynamicSharing(
    val isEnabled: Boolean = false,
    val visibility: AdventureReviewDynamicVisibility = AdventureReviewDynamicVisibility.Everyone,
) {
    val isShareFormValue: String get() = if (isEnabled) "1" else "0"
    val scopeFormValue: String get() = if (isEnabled) visibility.wireValue else "0"

    companion object {
        val NotShared = AdventureReviewDynamicSharing()
    }
}

data class AdventureReviewMention(
    val uuid: String,
    val characterName: String,
)

data class AdventureReviewPublishDraft(
    val itemId: Int,
    val score: AdventureReviewScore,
    val contentHtml: String,
    val imageUrl: String? = null,
    val sharing: AdventureReviewDynamicSharing = AdventureReviewDynamicSharing.NotShared,
    val mentions: List<AdventureReviewMention> = emptyList(),
)

data class AdventureReviewReplyDraft(
    val rootId: Int,
    val parentId: Int,
    val contentHtml: String,
    val imageUrls: List<String> = emptyList(),
    val mentions: List<AdventureReviewMention> = emptyList(),
)

/** Normalized single image bytes ready for COS upload under the `adventure` channel. */
data class AdventureReviewImageUpload(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is AdventureReviewImageUpload && mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String = "AdventureReviewImageUpload(mimeType=$mimeType, size=${bytes.size})"
}

data class AdventureReviewReportCategory(
    val id: Int,
    val name: String,
)

data class AdventureReviewReportDraft(
    val commentId: String,
    val categoryId: Int,
    val note: String = "",
    val evidenceImageUrls: List<String> = emptyList(),
    val unfollowsAuthor: Boolean = false,
    val shieldsAuthor: Boolean = false,
    val hasAuthor: Boolean = true,
) {
    constructor(
        commentId: Int,
        categoryId: Int,
        note: String = "",
        evidenceImageUrls: List<String> = emptyList(),
        unfollowsAuthor: Boolean = false,
        shieldsAuthor: Boolean = false,
        hasAuthor: Boolean = true,
    ) : this(
        commentId = commentId.toString(),
        categoryId = categoryId,
        note = note,
        evidenceImageUrls = evidenceImageUrls,
        unfollowsAuthor = unfollowsAuthor,
        shieldsAuthor = shieldsAuthor,
        hasAuthor = hasAuthor,
    )

    companion object {
        const val NOTE_LIMIT = 200
        const val EVIDENCE_IMAGE_LIMIT = 9
    }
}

data class AdventureReviewLikeResult(val value: Int)

/** Supported comment emoji numbers in Rising Stones (1..46). */
val AdventureReviewCommentEmojiNumbers: IntRange = 1..46
