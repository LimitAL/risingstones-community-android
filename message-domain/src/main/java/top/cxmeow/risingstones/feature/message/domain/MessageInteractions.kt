package top.cxmeow.risingstones.feature.message.domain

/** Display identity only; never an account credential or authorization owner. */
data class MessageInteractionAuthor(val uuid: String, val name: String, val location: String?, val avatarUrl: String?)
enum class MessageInteractionSubjectKind { Dynamic, Post, Guide, GuildPhoto, RolePlayRecruitment, Glamour, Other }
data class MessageInteractionSubject(val kind: MessageInteractionSubjectKind, val titleHtml: String?, val detail: String?, val coverUrl: String?, val deleted: Boolean = false)
enum class MessageMentionPlace { Content, Comment }
data class MessageMentionMetadata(val source: Int?, val author: MessageInteractionAuthor?, val place: MessageMentionPlace, val mentionedName: String?, val subject: MessageInteractionSubject)
enum class MessageLikeAction { Like, Favorite }
enum class MessageLikeTargetKind { Dynamic, Post, Guide, Comment, Photo, Glamour, Other }
data class MessageLikeMetadata(val source: Int, val author: MessageInteractionAuthor?, val action: MessageLikeAction, val targetKind: MessageLikeTargetKind, val commentHtml: String?, val commentImageUrl: String?, val subject: MessageInteractionSubject?)
data class MessageRecruitmentMetadata(val responder: MessageInteractionAuthor?, val recruitmentId: Int?, val title: String, val identity: MessageResponseIdentity?, val badge: String?, val isRecruiting: Boolean)
