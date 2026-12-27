package top.cxmeow.risingstones.feature.message.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MessageModelsAbiTest {
    @Test
    fun messageQueryTargetAndCommunityMessagePreserveLegacyAbi() {
        val queryCtor = MessageQuery::class.java.getConstructor(
            MessageCategory::class.java,
            Int::class.javaPrimitiveType,
            MessageCommentChannel::class.java,
            MessageRecruitmentChannel::class.java,
        )
        val q0 = queryCtor.newInstance(
            MessageCategory.Responses,
            2,
            MessageCommentChannel.Received,
            MessageRecruitmentChannel.Duty,
        )
        assertEquals(MessageQuery.DefaultPageLimit, q0.limit)
        assertEquals(MessageRecruitmentChannel.Beginner, MessageRecruitmentChannel.OfficialDefault)

        val qWithLimit = MessageQuery(MessageCategory.Comments, limit = 25)
        val queryCopy = MessageQuery::class.java.getMethod(
            "copy",
            MessageCategory::class.java,
            Int::class.javaPrimitiveType,
            MessageCommentChannel::class.java,
            MessageRecruitmentChannel::class.java,
        )
        assertEquals(25, (queryCopy.invoke(qWithLimit, MessageCategory.Likes, 3, MessageCommentChannel.Sent, MessageRecruitmentChannel.Other) as MessageQuery).limit)

        val targetCtor = MessageTarget::class.java.getConstructor(
            MessageTargetKind::class.java,
            Int::class.javaPrimitiveType,
            MessageRecruitmentChannel::class.java,
        )
        val t0 = targetCtor.newInstance(MessageTargetKind.Post, 42, null)
        assertNull(t0.commentId)
        assertNull(t0.rootId)
        val tWithAnchor = MessageTarget(MessageTargetKind.Post, 42, null, commentId = 9, rootId = 5)
        val targetCopy = MessageTarget::class.java.getMethod(
            "copy",
            MessageTargetKind::class.java,
            Int::class.javaPrimitiveType,
            MessageRecruitmentChannel::class.java,
        )
        val copiedTarget = targetCopy.invoke(tWithAnchor, MessageTargetKind.Guide, 43, null) as MessageTarget
        assertEquals(9, copiedTarget.commentId)
        assertEquals(5, copiedTarget.rootId)

        val report = MessageReportMetadata(2, "42", "u-1", "Hero", excerpt = "Summary")
        val msg = CommunityMessage(
            key = "k",
            category = MessageCategory.Mentions,
            authorName = "Hero",
            authorLocation = "A / W",
            title = "Title",
            contentHtml = "Body",
            contextHtml = "",
            imageUrls = emptyList(),
            createdAt = null,
            target = tWithAnchor,
            officialLink = null,
            contactInformation = null,
            comment = null,
            system = null,
            reportTarget = report,
        )
        val msgCopy = CommunityMessage::class.java.getMethod(
            "copy",
            String::class.java,
            MessageCategory::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            List::class.java,
            java.time.Instant::class.java,
            MessageTarget::class.java,
            String::class.java,
            String::class.java,
            MessageCommentMetadata::class.java,
            MessageSystemMetadata::class.java,
        )
        val copiedMsg = msgCopy.invoke(
            msg,
            "k2", MessageCategory.Mentions, "Hero", "A", "T2", "B2", "", emptyList<String>(),
            null, t0, null, null, null, null,
        ) as CommunityMessage
        assertSame(report, copiedMsg.reportTargetMetadata())

        val longText = "a ".repeat(100)
        val excerpt = MessageReportMetadata.formatExcerpt(longText)
        assertEquals(MessageReportMetadata.ExcerptLimit + 1, excerpt.length)
        assertEquals('…', excerpt.last())
    }
}
