package top.cxmeow.risingstones.feature.adventurereview.data

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewAuthor
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategory
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategoryRank
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentContext
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewException
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewImageUpload
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemDetail
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewLikeResult
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewQualification
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyTarget
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReportCategory
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReportDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScoreDistribution
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSidebar
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSidebarSection
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesCosSigning
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy

class AdventureReviewApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider? = null,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
) : AdventureReviewService {

    override val canPerformAuthenticatedWrites: Boolean
        get() = sessionProvider != null && (
            RisingStonesCapability.ForumWrite in sessionProvider.capabilities ||
                RisingStonesCapability.AccountRead in sessionProvider.capabilities
            )

    override suspend fun fetchCategories(): List<AdventureReviewCategory> {
        var page = 1
        var rawCount = 0
        val seenIds = linkedSetOf<Int>()
        val categories = mutableListOf<AdventureReviewCategory>()
        while (true) {
            currentCoroutineContext().ensureActive()
            val payload = getPayload<RowsDto<CategoryDto>>(
                endpoint = "categoryList",
                query = listOf(q("page", page), q("limit", CATEGORY_LIMIT)),
            )
            val rows = payload.rows ?: throw AdventureReviewException.MissingPayload("rows")
            val previousCount = seenIds.size
            for (row in rows) {
                val category = row.toDomain() ?: continue
                if (seenIds.add(category.id)) {
                    categories += category
                }
            }
            rawCount += rows.size
            val total = payload.count.intValue
            if (page > 1 && rows.isNotEmpty() && seenIds.size == previousCount) {
                throw AdventureReviewException.MissingPayload("categoryList pagination")
            }
            if (rows.isEmpty() || rows.size < CATEGORY_LIMIT) {
                if (total != null && rawCount < total) {
                    throw AdventureReviewException.MissingPayload("categoryList pagination")
                }
                return categories
            }
            if (total != null && rawCount >= total) {
                return categories
            }
            page += 1
        }
    }

    override suspend fun fetchItems(
        categoryId: Int,
        page: Int,
        limit: Int,
    ): AdventureReviewItemPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val payload = getPayload<ItemListDto>(
            endpoint = "itemList",
            query = listOf(
                q("category_id", categoryId),
                q("page", safePage),
                q("limit", safeLimit),
            ),
        )
        val items = payload.list.orEmpty().mapNotNull { it.toDomain() }
        return AdventureReviewItemPage(
            items = items,
            totalCount = totalCount(payload.count.intValue, items.size, safePage, safeLimit),
            page = payload.page.intValue ?: safePage,
            isSpoilerMasked = payload.spoilerMask.intValue == 1,
        )
    }

    override suspend fun searchItems(
        keyword: String,
        page: Int,
        limit: Int,
    ): AdventureReviewItemPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val payload = getPayload<RowsDto<ItemDto>>(
            endpoint = "search",
            query = listOf(
                q("kw", keyword),
                q("page", safePage),
                q("limit", safeLimit),
            ),
        )
        val items = payload.rows.orEmpty().mapNotNull { it.toDomain() }
        return AdventureReviewItemPage(
            items = items,
            totalCount = totalCount(payload.count.intValue, items.size, safePage, safeLimit),
            page = safePage,
            isSpoilerMasked = false,
        )
    }

    override suspend fun fetchItemDetail(id: Int): AdventureReviewItemDetail {
        val dataElement = getRawData(
            endpoint = "itemDetail",
            query = listOf(q("id", id)),
            requireAuth = false,
        )
        val obj = dataElement as? JsonObject ?: throw AdventureReviewException.MissingPayload("data")
        val summary = json.decodeFromJsonElement<ItemDto>(obj)
        val detail = json.decodeFromJsonElement<ItemDetailDto>(obj)
        return detail.toDomain(summary) ?: throw AdventureReviewException.MissingPayload("data")
    }

    override suspend fun fetchComments(
        itemId: Int,
        order: AdventureReviewCommentOrder,
        page: Int,
        limit: Int,
    ): AdventureReviewCommentPage = commentPage(
        endpoint = "commentList",
        query = listOf(
            q("item_id", itemId),
            q("order", order.commentQueryValue),
            q("page", page.coerceAtLeast(1)),
            q("limit", limit.coerceAtLeast(1)),
        ),
        page = page,
        limit = limit,
    )

    override suspend fun fetchReplies(
        rootId: Int,
        order: AdventureReviewCommentOrder,
        page: Int,
        limit: Int,
    ): AdventureReviewCommentPage = commentPage(
        endpoint = "childCommentList",
        query = listOf(
            q("root_parent", rootId),
            q("order", order.replyQueryValue),
            q("page", page.coerceAtLeast(1)),
            q("limit", limit.coerceAtLeast(1)),
        ),
        page = page,
        limit = limit,
    )

    override suspend fun fetchCommentContext(id: Int): AdventureReviewCommentContext {
        val payload = getPayload<CommentContextDto>(
            endpoint = "commentDetail",
            query = listOf(q("id", id)),
        )
        val comment = payload.commentInfo.decodeObject<CommentDto>(json)?.toDomain()
            ?: throw AdventureReviewException.MissingPayload("commentInfo")
        val parent = payload.parentCommentInfo.decodeObject<CommentDto>(json)?.toDomain()
        val root = payload.rootCommentInfo.decodeObject<CommentDto>(json)?.toDomain()
        val item = payload.itemInfo.decodeObject<ItemDto>(json)?.toDomain()
        return AdventureReviewCommentContext(
            comment = comment,
            parent = parent,
            root = root,
            item = item,
        )
    }

    override suspend fun fetchSidebar(): AdventureReviewSidebar {
        val payload = getPayload<SidebarDto>(
            endpoint = "sidebar",
            query = emptyList(),
            requireAuth = true,
        )
        return AdventureReviewSidebar(
            isSpoilerMasked = payload.spoilerMask.intValue == 1,
            sections = payload.sidebar.orEmpty().mapNotNull { it.toDomain() },
        )
    }

    override suspend fun fetchQualification(itemId: Int): AdventureReviewQualification {
        val payload = getPayload<QualificationDto>(
            endpoint = "checkPublishQualification",
            query = listOf(q("id", itemId)),
            requireAuth = true,
        )
        val pass = payload.pass.flexibleText
        val passed = pass != null &&
            !pass.equals("0", ignoreCase = true) &&
            !pass.equals("false", ignoreCase = true) &&
            pass.isNotBlank()
        return AdventureReviewQualification(
            isPassed = passed,
            progressText = payload.progress.flexibleText.nonEmpty(),
        )
    }

    override suspend fun fetchMyReviews(
        itemId: Int,
        page: Int,
        limit: Int,
    ): AdventureReviewCommentPage = commentPage(
        endpoint = "myReviewComment",
        query = listOf(
            q("item_id", itemId),
            q("page", page.coerceAtLeast(1)),
            q("limit", limit.coerceAtLeast(1)),
        ),
        page = page,
        limit = limit,
        requireAuth = true,
    )

    override suspend fun publishReview(draft: AdventureReviewPublishDraft): Int {
        val fields = buildList {
            add("item_id" to draft.itemId.toString())
            add("score" to draft.score.value.toString())
            add("content" to draft.contentHtml)
            add("comment_pic" to draft.imageUrl.orEmpty())
            add("is_share" to draft.sharing.isShareFormValue)
            add("scope" to draft.sharing.scopeFormValue)
            addAll(draft.mentions.atInfoFormFields())
        }
        return submit("publish", fields)
    }

    override suspend fun submitReply(draft: AdventureReviewReplyDraft): Int {
        val fields = buildList {
            add("root_parent" to draft.rootId.toString())
            add("parent_id" to draft.parentId.toString())
            add("content" to draft.contentHtml)
            addAll(draft.mentions.atInfoFormFields())
            add("comment_pic" to draft.imageUrls.joinToString(","))
        }
        return submit("comment", fields)
    }

    override suspend fun toggleLike(commentId: Int): AdventureReviewLikeResult {
        val envelope = postForm(
            path = BASE_PATH + "like",
            fields = listOf("id" to commentId.toString()),
        )
        requireSuccess(envelope)
        return AdventureReviewLikeResult(envelope.data.intValue ?: 0)
    }

    override suspend fun deleteComment(id: Int) {
        val envelope = postForm(
            path = BASE_PATH + "delete",
            fields = listOf("id" to id.toString()),
        )
        if (envelope.code != 10000) {
            throw AdventureReviewException.Business(envelope.code, envelope.msg)
        }
    }

    override suspend fun uploadImage(image: AdventureReviewImageUpload): String {
        val extension = when (image.mimeType.lowercase()) {
            "image/png" -> "png"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> throw AdventureReviewException.ImageUploadFailed
        }
        val tokenData = getRawPath(
            path = TOKEN_PATH,
            query = listOf(q("channel", IMAGE_CHANNEL)),
            requireAuth = true,
            capability = RisingStonesCapability.ForumImageUpload,
        ) as? JsonObject ?: throw AdventureReviewException.ImageUploadFailed
        val credentials = tokenData["credentials"] as? JsonObject
            ?: throw AdventureReviewException.ImageUploadFailed
        val secretId = credentials.nonControlString("tmpSecretId")
            ?: throw AdventureReviewException.ImageUploadFailed
        val secretKey = credentials.nonControlString("tmpSecretKey")
            ?: throw AdventureReviewException.ImageUploadFailed
        val sessionToken = credentials.nonControlString("sessionToken")
            ?: throw AdventureReviewException.ImageUploadFailed
        val startTime = tokenData["startTime"].longValue ?: throw AdventureReviewException.ImageUploadFailed
        val expiredTime = tokenData["expiredTime"].longValue ?: throw AdventureReviewException.ImageUploadFailed
        val keyDir = tokenData["keyDir"].stringValue?.trimEnd('/') ?: throw AdventureReviewException.ImageUploadFailed
        if (!isValidKeyDirectory(keyDir) || startTime <= 0 || startTime >= expiredTime) {
            throw AdventureReviewException.ImageUploadFailed
        }
        val objectName = "${System.currentTimeMillis()}_${randomHex(16)}.$extension"
        val uploadUrl = "https://ff14risingstones.gcloud.com.cn/$keyDir/$objectName"
        val signature = runCatching {
            RisingStonesCosSigning.putAuthorization(
                url = uploadUrl,
                contentLength = image.bytes.size,
                secretId = secretId,
                secretKey = secretKey,
                startTime = startTime,
                expiredTime = expiredTime,
            )
        }.getOrElse { throw AdventureReviewException.ImageUploadFailed }

        val response = try {
            client.executeAbsolute(
                RisingStonesHttpRequest(
                    url = uploadUrl,
                    method = RisingStonesHttpMethod.Put,
                    headers = mapOf(
                        "Content-Type" to image.mimeType,
                        "Content-Length" to image.bytes.size.toString(),
                        "Authorization" to signature,
                        "x-cos-security-token" to sessionToken,
                    ),
                    body = image.bytes,
                    contentType = image.mimeType,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            throw AdventureReviewException.ImageUploadFailed
        }
        if (response.statusCode !in 200..299) {
            throw AdventureReviewException.ImageUploadFailed
        }
        return uploadUrl
    }

    override suspend fun fetchReportCategories(): List<AdventureReviewReportCategory> {
        val data = getRawPath(
            path = "api/home/reportAppeal/getCategoryList",
            query = listOf(q("tempsuid", temporarySessionId())),
            requireAuth = false,
        )
        val payload = runCatching {
            json.decodeFromJsonElement<RowsDto<ReportCategoryDto>>(data)
        }.getOrElse { throw AdventureReviewException.MissingPayload("reportCategories") }
        return payload.rows.orEmpty().mapNotNull { it.toDomain() }
    }

    override suspend fun submitReport(draft: AdventureReviewReportDraft) {
        val trimmedNote = draft.note.trim().take(AdventureReviewReportDraft.NOTE_LIMIT)
        val pics = draft.evidenceImageUrls
            .take(AdventureReviewReportDraft.EVIDENCE_IMAGE_LIMIT)
            .joinToString(",")
        val fields = buildList {
            add("comment_id" to draft.commentId.toString())
            add("category_id" to draft.categoryId.toString())
            add("content" to trimmedNote)
            add("pic_url" to pics)
            add("is_cancel_follow" to if (draft.unfollowsAuthor) "1" else "0")
            if (draft.shieldsAuthor && draft.hasAuthor) {
                add("is_shield" to "1")
            }
        }
        val envelope = postForm(path = BASE_PATH + "report", fields = fields)
        requireSuccess(envelope)
    }

    override suspend fun fetchMentionCandidates(): List<AdventureReviewAuthor> {
        val data = getRawPath(
            path = "api/home/userRelation/followList",
            query = listOf(q("page", 1), q("limit", 5000)),
            requireAuth = true,
            capability = RisingStonesCapability.AccountRead,
        ) as? JsonObject ?: throw AdventureReviewException.MissingPayload("followList")
        val rows = data["rows"] as? JsonArray ?: throw AdventureReviewException.MissingPayload("rows")
        return rows.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val uuid = obj["uuid"].stringValue?.takeIf(::isValidMentionIdentity) ?: return@mapNotNull null
            val name = obj["character_name"].stringValue?.takeIf(::isValidMentionIdentity)
                ?: return@mapNotNull null
            AdventureReviewAuthor(
                uuid = uuid,
                characterName = name,
                areaName = obj["area_name"].stringValue.orEmpty(),
                groupName = obj["group_name"].stringValue.orEmpty(),
                avatarUrl = AdventureReviewHtml.remoteUrl(obj["avatar"].stringValue),
            )
        }
    }

    private suspend fun commentPage(
        endpoint: String,
        query: List<RisingStonesApiQueryItem>,
        page: Int,
        limit: Int,
        requireAuth: Boolean = false,
    ): AdventureReviewCommentPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val payload = getPayload<RowsDto<CommentDto>>(
            endpoint = endpoint,
            query = query,
            requireAuth = requireAuth,
        )
        val rows = payload.rows.orEmpty()
        return AdventureReviewCommentPage(
            comments = rows.mapNotNull { it.toDomain() },
            totalCount = totalCount(payload.count.intValue, rows.size, safePage, safeLimit),
            page = safePage,
        )
    }

    private suspend inline fun <reified Payload> getPayload(
        endpoint: String,
        query: List<RisingStonesApiQueryItem>,
        requireAuth: Boolean = false,
    ): Payload {
        val data = getRawData(endpoint, query, requireAuth)
        return try {
            json.decodeFromJsonElement(data)
        } catch (_: SerializationException) {
            throw AdventureReviewException.MissingPayload("data")
        }
    }

    private suspend fun getRawData(
        endpoint: String,
        query: List<RisingStonesApiQueryItem>,
        requireAuth: Boolean,
    ): JsonElement = getRawPath(
        path = BASE_PATH + endpoint,
        query = query,
        requireAuth = requireAuth,
    )

    private suspend fun getRawPath(
        path: String,
        query: List<RisingStonesApiQueryItem>,
        requireAuth: Boolean,
        capability: RisingStonesCapability? = null,
    ): JsonElement {
        val requirement = if (requireAuth) {
            RisingStonesAuthenticationRequirement.Required
        } else {
            RisingStonesAuthenticationRequirement.Optional
        }
        var authorizer = sessionProvider?.currentAuthorizer()
        var headers = authorizer.buildHeaders(path, requirement, capability)
        if (requireAuth && headers.isEmpty()) {
            throw AdventureReviewException.AuthenticationRequired
        }

        for (attempt in 0..1) {
            val response = try {
                client.execute(
                    RisingStonesApiRequest(
                        path = path,
                        method = RisingStonesHttpMethod.Get,
                        query = query,
                        headers = headers,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (attempt == 0 && headers.isNotEmpty() && error.isHttpAuthFailure()) {
                    authorizer = sessionProvider?.refreshAuthorizer()
                    headers = authorizer.buildHeaders(path, requirement, capability)
                    if (!requireAuth || headers.isNotEmpty()) continue
                }
                if (error.isHttpAuthFailure() && requireAuth) {
                    throw AdventureReviewException.AuthenticationRequired
                }
                throw error
            }
            if (response.statusCode in setOf(401, 403)) {
                if (attempt == 0 && headers.isNotEmpty()) {
                    authorizer = sessionProvider?.refreshAuthorizer()
                    headers = authorizer.buildHeaders(path, requirement, capability)
                    if (!requireAuth || headers.isNotEmpty()) continue
                }
                if (requireAuth) throw AdventureReviewException.AuthenticationRequired
            }
            if (response.statusCode !in 200..299) {
                throw RisingStonesHttpException.ServerResponse(response.statusCode, response.body)
            }
            val envelope = decodeEnvelope(response.body)
            if (envelope.code == 10105) {
                throw AdventureReviewException.IdentityConflict
            }
            if (attempt == 0 && requireAuth && envelope.isAuthenticationFailure()) {
                authorizer = sessionProvider?.refreshAuthorizer()
                headers = authorizer.buildHeaders(path, requirement, capability)
                if (headers.isNotEmpty()) continue
            }
            requireSuccess(envelope)
            return envelope.data?.takeIf { it !is JsonNull }
                ?: throw AdventureReviewException.MissingPayload("data")
        }
        throw AdventureReviewException.AuthenticationRequired
    }

    private suspend fun postForm(
        path: String,
        fields: List<Pair<String, String>>,
    ): EnvelopeDto {
        val tempId = temporarySessionId()
        val allFields = fields + ("tempsuid" to tempId)
        val bodyBytes = encodeForm(allFields).encodeToByteArray()
        val query = listOf(q("tempsuid", tempId))
        val headers = sessionProvider?.currentAuthorizer().buildHeaders(
            path = path,
            requirement = RisingStonesAuthenticationRequirement.Required,
            capability = RisingStonesCapability.ForumWrite,
        )
        if (headers.isEmpty()) {
            throw AdventureReviewException.AuthenticationRequired
        }
        val response = client.execute(
            RisingStonesApiRequest(
                path = path,
                method = RisingStonesHttpMethod.Post,
                query = query,
                headers = headers,
                body = bodyBytes,
                contentType = "application/x-www-form-urlencoded; charset=utf-8",
            ),
        )
        if (response.statusCode in setOf(401, 403)) {
            throw AdventureReviewException.AuthenticationRequired
        }
        if (response.statusCode !in 200..299) {
            throw RisingStonesHttpException.ServerResponse(response.statusCode, response.body)
        }
        val envelope = decodeEnvelope(response.body)
        if (envelope.code == 10105) {
            throw AdventureReviewException.IdentityConflict
        }
        return envelope
    }

    private suspend fun submit(
        endpoint: String,
        fields: List<Pair<String, String>>,
    ): Int {
        val envelope = try {
            postForm(BASE_PATH + endpoint, fields)
        } catch (error: CancellationException) {
            throw error
        } catch (error: AdventureReviewException) {
            throw error
        } catch (_: SerializationException) {
            throw AdventureReviewException.PublishUnconfirmed
        }
        requireSuccess(envelope)
        val created = runCatching {
            envelope.data?.let { json.decodeFromJsonElement<CreatedDto>(it) }
        }.getOrNull()
        return created?.id?.intValue?.takeIf { it > 0 }
            ?: throw AdventureReviewException.PublishUnconfirmed
    }

    private fun decodeEnvelope(body: ByteArray): EnvelopeDto = try {
        json.decodeFromString(body.decodeToString())
    } catch (_: SerializationException) {
        throw AdventureReviewException.MissingPayload("envelope")
    }

    private fun requireSuccess(envelope: EnvelopeDto) {
        if (!RisingStonesResponsePolicy.accepts(envelope.code)) {
            throw AdventureReviewException.Business(envelope.code, envelope.msg)
        }
    }

    private suspend fun RisingStonesRequestAuthorizer?.buildHeaders(
        path: String,
        requirement: RisingStonesAuthenticationRequirement,
        capability: RisingStonesCapability? = null,
    ): Map<String, String> {
        if (this == null) return emptyMap()
        val headers = linkedMapOf<String, String>()
        authorize(
            context = RisingStonesRequestContext(
                path = path,
                requirement = requirement,
                capability = capability,
            ),
            sink = RisingStonesHeaderSink(headers::put),
        )
        return headers
    }

    private fun List<AdventureReviewMention>.atInfoFormFields(): List<Pair<String, String>> {
        val valid = distinct().filter {
            isValidMentionIdentity(it.uuid) && isValidMentionIdentity(it.characterName)
        }
        return valid.flatMapIndexed { index, mention ->
            listOf(
                "atInfo[$index][uuid]" to mention.uuid,
                "atInfo[$index][character_name]" to mention.characterName,
            )
        }
    }

    companion object {
        private const val BASE_PATH = "api/home/adventureReview/"
        private const val TOKEN_PATH = "api/common/getCOSTokenI"
        private const val IMAGE_CHANNEL = "adventure"
        private const val CATEGORY_LIMIT = 15

        private val secureRandom = SecureRandom()

        private fun q(name: String, value: Any?) =
            RisingStonesApiQueryItem(name, value?.toString())

        private fun totalCount(reported: Int?, rowCount: Int, page: Int, limit: Int): Int {
            if (reported != null) return reported
            val loaded = (page.coerceAtLeast(1) - 1) * limit.coerceAtLeast(1) + rowCount
            return if (rowCount >= limit.coerceAtLeast(1)) loaded + 1 else loaded
        }

        private fun encodeForm(fields: List<Pair<String, String>>): String =
            fields.joinToString("&") { (name, value) ->
                "${URLEncoder.encode(name, StandardCharsets.UTF_8.name())}=" +
                    URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            }

        private fun temporarySessionId(): String =
            UUID.randomUUID().toString().replace("-", "").take(16)

        private fun randomHex(length: Int): String {
            val bytes = ByteArray((length + 1) / 2)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }.take(length)
        }

        private fun isValidKeyDirectory(dir: String): Boolean =
            dir.startsWith("adventure/") &&
                dir.split('/').all { segment ->
                    segment.isNotEmpty() &&
                        segment !in setOf(".", "..") &&
                        segment.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in ".-_" }
                }

        private fun isValidMentionIdentity(value: String): Boolean =
            value.isNotBlank() && value.none(Char::isISOControl)

        internal fun parseItemShopSkuId(sqmallUrl: String?): String? {
            val clean = sqmallUrl?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val uri = runCatching { URI(clean) }.getOrNull() ?: return null
            val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
            if (host != "qu.sdo.com") return null
            val path = uri.path?.trimEnd('/') ?: return null
            if (!path.startsWith("/product-detail/")) return null
            val sku = path.substringAfterLast('/')
            return sku.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
        }
    }
}

// MARK: - DTOs

@Serializable
private data class EnvelopeDto(
    val code: Int? = null,
    val msg: String? = null,
    val data: JsonElement? = null,
) {
    fun isAuthenticationFailure(): Boolean = code in setOf(401, 403, 10001, 10003, 10004, 10005, 10403)
}

@Serializable
private data class RowsDto<Row>(
    val count: JsonElement = JsonNull,
    val rows: List<Row>? = null,
)

@Serializable
private data class CategoryDto(
    val id: JsonElement = JsonNull,
    val name: String? = null,
    @SerialName("name_en") val nameEn: String? = null,
) {
    fun toDomain(): AdventureReviewCategory? {
        val categoryId = id.intValue ?: return null
        val categoryName = name.nonEmpty() ?: return null
        return AdventureReviewCategory(
            id = categoryId,
            name = categoryName,
            englishName = nameEn.orEmpty(),
        )
    }
}

@Serializable
private data class ItemDto(
    val id: JsonElement = JsonNull,
    val title: String? = null,
    @SerialName("sub_title") val subTitle: String? = null,
    @SerialName("main_pic") val mainPic: String? = null,
    @SerialName("thumb_pic") val thumbPic: String? = null,
    @SerialName("online_time") val onlineTime: String? = null,
    @SerialName("qual_text") val qualText: String? = null,
    @SerialName("score_count") val scoreCount: JsonElement = JsonNull,
    @SerialName("avg_score") val avgScore: JsonElement = JsonNull,
    @SerialName("category_names") val categoryNames: String? = null,
) {
    fun toDomain(
        categoriesOverride: List<String>? = null,
    ): AdventureReviewItem? {
        val itemId = id.intValue ?: return null
        val itemTitle = title.nonEmpty() ?: return null
        val categories = categoriesOverride ?: categoryNames.orEmpty()
            .split(',')
            .mapNotNull { it.nonEmpty() }
        return AdventureReviewItem(
            id = itemId,
            title = itemTitle,
            subtitle = subTitle.nonEmpty().orEmpty(),
            thumbnailUrl = AdventureReviewHtml.remoteUrl(thumbPic),
            imageUrl = AdventureReviewHtml.remoteUrl(mainPic),
            onlineDate = onlineTime.risingStonesInstant(),
            qualificationText = qualText.nonEmpty(),
            scoreCount = scoreCount.intValue ?: 0,
            averageScore = avgScore.doubleValue,
            categoryNames = categories,
        )
    }
}

@Serializable
private data class ItemListDto(
    val list: List<ItemDto>? = null,
    val count: JsonElement = JsonNull,
    val page: JsonElement = JsonNull,
    @SerialName("spoiler_mask") val spoilerMask: JsonElement = JsonNull,
)

@Serializable
private data class ItemDetailDto(
    @SerialName("detail_pic") val detailPic: String? = null,
    @SerialName("qual_type") val qualType: JsonElement = JsonNull,
    val seg1: JsonElement = JsonNull,
    val seg2: JsonElement = JsonNull,
    val seg3: JsonElement = JsonNull,
    val seg4: JsonElement = JsonNull,
    val seg5: JsonElement = JsonNull,
    @SerialName("comment_count") val commentCount: JsonElement = JsonNull,
    val categories: List<CategoryDto>? = null,
    @SerialName("category_ranks") val categoryRanks: List<RankDto>? = null,
    @SerialName("sqmall_url") val sqmallUrl: String? = null,
) {
    fun toDomain(summary: ItemDto): AdventureReviewItemDetail? {
        val categoryList = categories.orEmpty().mapNotNull { it.toDomain() }
        val item = summary.toDomain(categoriesOverride = categoryList.map { it.name }) ?: return null
        return AdventureReviewItemDetail(
            item = item,
            detailImageUrl = AdventureReviewHtml.remoteUrl(detailPic),
            qualificationType = qualType.intValue ?: 0,
            commentCount = commentCount.intValue ?: 0,
            categories = categoryList,
            ranks = categoryRanks.orEmpty().mapNotNull { it.toDomain() },
            distribution = AdventureReviewScoreDistribution(
                counts = listOf(seg1, seg2, seg3, seg4, seg5).map { it.intValue ?: 0 },
                total = item.scoreCount,
            ),
            itemShopUrl = AdventureReviewHtml.remoteUrl(sqmallUrl),
            itemShopSkuId = AdventureReviewApiService.parseItemShopSkuId(sqmallUrl),
        )
    }
}

@Serializable
private data class RankDto(
    @SerialName("category_id") val categoryId: JsonElement = JsonNull,
    @SerialName("category_name") val categoryName: String? = null,
    val rank: JsonElement = JsonNull,
    val total: JsonElement = JsonNull,
    @SerialName("hot_count") val hotCount: JsonElement = JsonNull,
) {
    fun toDomain(): AdventureReviewCategoryRank? {
        val catId = categoryId.intValue ?: return null
        val rankValue = rank.intValue ?: return null
        return AdventureReviewCategoryRank(
            categoryId = catId,
            categoryName = categoryName.orEmpty(),
            rank = rankValue,
            total = total.intValue ?: 0,
            hotCount = hotCount.intValue ?: 0,
        )
    }
}

@Serializable
private data class CommentDto(
    val id: JsonElement = JsonNull,
    @SerialName("item_id") val itemId: JsonElement = JsonNull,
    @SerialName("root_parent") val rootParent: JsonElement = JsonNull,
    @SerialName("parent_id") val parentId: JsonElement = JsonNull,
    val uuid: JsonElement = JsonNull,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    val avatar: String? = null,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
    @SerialName("mask_content") val maskContent: String? = null,
    @SerialName("comment_pic") val commentPic: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("ip_location") val ipLocation: String? = null,
    @SerialName("like_count") val likeCount: JsonElement = JsonNull,
    @SerialName("is_like") val isLike: JsonElement = JsonNull,
    @SerialName("is_mine") val isMine: JsonElement = JsonNull,
    @SerialName("children_count") val childrenCount: JsonElement = JsonNull,
    @SerialName("child_count") val childCount: JsonElement = JsonNull,
    val score: JsonElement = JsonNull,
    val progress: JsonElement = JsonNull,
    @SerialName("to_uuid") val toUuid: JsonElement = JsonNull,
    @SerialName("to_cname") val toCname: String? = null,
) {
    fun toDomain(): AdventureReviewComment? {
        val commentId = id.intValue ?: return null
        val content = maskContent.orEmpty()
        val targetName = toCname.nonEmpty()
        return AdventureReviewComment(
            id = commentId,
            itemId = itemId.intValue ?: 0,
            rootId = rootParent.intValue ?: 0,
            parentId = parentId.intValue ?: 0,
            author = AdventureReviewAuthor(
                uuid = uuid.flexibleText.orEmpty(),
                characterName = characterName.nonEmpty().orEmpty(),
                areaName = areaName.orEmpty(),
                groupName = groupName.orEmpty(),
                avatarUrl = AdventureReviewHtml.remoteUrl(avatar),
                adminTag = adminTag.intValue ?: 0,
            ),
            bodyText = AdventureReviewHtml.plainText(content),
            bodySegments = AdventureReviewHtml.richSegments(content),
            imageUrls = (AdventureReviewHtml.imageUrls(content) + AdventureReviewHtml.imageUrls(commentPic))
                .distinct(),
            createdAt = createdAt.risingStonesInstant(),
            ipLocation = ipLocation.nonEmpty(),
            likeCount = likeCount.intValue ?: 0,
            isLiked = isLike.intValue == 1,
            isMine = isMine.intValue == 1,
            childCount = childrenCount.intValue ?: childCount.intValue ?: 0,
            score = score.intValue?.let { AdventureReviewScore.of(it) },
            progressText = progress.flexibleText.nonEmpty(),
            replyTo = targetName?.let {
                AdventureReviewReplyTarget(
                    uuid = toUuid.flexibleText.orEmpty(),
                    characterName = it,
                )
            },
        )
    }
}

@Serializable
private data class CommentContextDto(
    val commentInfo: JsonElement = JsonNull,
    val parentCommentInfo: JsonElement = JsonNull,
    val rootCommentInfo: JsonElement = JsonNull,
    val itemInfo: JsonElement = JsonNull,
)

@Serializable
private data class SidebarDto(
    @SerialName("spoiler_mask") val spoilerMask: JsonElement = JsonNull,
    val sidebar: List<SidebarSectionDto>? = null,
)

@Serializable
private data class SidebarSectionDto(
    @SerialName("category_id") val categoryId: JsonElement = JsonNull,
    @SerialName("category_name") val categoryName: String? = null,
    val items: List<ItemDto>? = null,
) {
    fun toDomain(): AdventureReviewSidebarSection? {
        val catId = categoryId.intValue ?: return null
        val name = categoryName.nonEmpty() ?: return null
        return AdventureReviewSidebarSection(
            category = AdventureReviewCategory(id = catId, name = name, englishName = ""),
            items = items.orEmpty().mapNotNull { it.toDomain() },
        )
    }
}

@Serializable
private data class QualificationDto(
    val pass: JsonElement = JsonNull,
    val progress: JsonElement = JsonNull,
)

@Serializable
private data class CreatedDto(
    val id: JsonElement = JsonNull,
)

@Serializable
private data class ReportCategoryDto(
    val id: JsonElement = JsonNull,
    val name: String? = null,
) {
    fun toDomain(): AdventureReviewReportCategory? {
        val catId = id.intValue ?: return null
        val catName = name.nonEmpty() ?: return null
        return AdventureReviewReportCategory(id = catId, name = catName)
    }
}

private inline fun <reified T> JsonElement.decodeObject(json: Json): T? {
    val obj = this as? JsonObject ?: return null
    return runCatching { json.decodeFromJsonElement<T>(obj) }.getOrNull()
}

private val JsonElement?.intValue: Int?
    get() = when (this) {
        is JsonPrimitive -> intOrNull ?: contentOrNull?.trim()?.toIntOrNull()
        else -> null
    }

private val JsonElement?.longValue: Long?
    get() = when (this) {
        is JsonPrimitive -> longOrNull ?: contentOrNull?.trim()?.toLongOrNull()
        else -> null
    }

private val JsonElement?.doubleValue: Double?
    get() = when (this) {
        is JsonPrimitive -> {
            if (this is JsonNull) null
            else if (isString) contentOrNull?.trim()?.toDoubleOrNull()
            else doubleOrNull
        }
        else -> null
    }

private val JsonElement?.stringValue: String?
    get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf(String::isNotBlank)

private val JsonElement?.flexibleText: String?
    get() = when (this) {
        is JsonPrimitive -> when {
            this is JsonNull -> null
            isString -> contentOrNull
            booleanOrNull != null -> booleanOrNull.toString()
            else -> contentOrNull
        }
        else -> null
    }

private fun JsonObject.nonControlString(key: String): String? =
    this[key].stringValue?.takeIf { it.none(Char::isISOControl) }

private fun String?.nonEmpty(): String? = this?.trim()?.takeIf(String::isNotEmpty)

private fun Exception.isHttpAuthFailure(): Boolean =
    this is RisingStonesHttpException.ServerResponse && statusCode in setOf(401, 403)

private fun String?.risingStonesInstant(): Instant? {
    val value = nonEmpty() ?: return null
    return runCatching { Instant.parse(value) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
        ?: runCatching {
            LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                .atZone(ZoneId.of("Asia/Shanghai")).toInstant()
        }.getOrNull()
}
