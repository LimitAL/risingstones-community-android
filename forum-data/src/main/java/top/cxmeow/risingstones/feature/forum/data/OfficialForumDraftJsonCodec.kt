package top.cxmeow.risingstones.feature.forum.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentMention
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDraftStore
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDraftUnreadableException
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDynamicSharing
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDynamicVisibility
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDocument
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostVoteDraft
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** JSON codec for local forum post & guide drafts, matching iOS draft formats. */
object OfficialForumDraftJsonCodec {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun encodeDocument(document: OfficialForumPostDocument): String =
        buildJsonObject {
            put("version", OfficialForumPostDocument.CurrentVersion)
            put(
                "blocks",
                buildJsonArray {
                    for (block in document.blocks) {
                        add(
                            buildJsonObject {
                                when (block) {
                                    is OfficialForumPostDocument.Block.Paragraph -> {
                                        put("type", "paragraph")
                                        put("children", encodeInlines(block.inlines))
                                    }
                                    is OfficialForumPostDocument.Block.Image -> {
                                        put("type", "image")
                                        put("url", block.url)
                                    }
                                }
                            },
                        )
                    }
                },
            )
        }.toString()

    fun decodeDocument(raw: String): OfficialForumPostDocument {
        if (raw.isEmpty()) return OfficialForumPostDocument()
        return try {
            val root = json.parseToJsonElement(raw) as? JsonObject
                ?: throw OfficialForumDraftUnreadableException()
            val version = (root["version"] as? JsonPrimitive)?.intOrNull
            val blocksArray = root["blocks"] as? JsonArray
                ?: throw OfficialForumDraftUnreadableException()
            if (version == null) {
                val legacyBlocks = blocksArray.map { element ->
                    val obj = element as? JsonObject ?: throw OfficialForumDraftUnreadableException()
                    val paragraphObj = obj["paragraph"] as? JsonObject
                        ?: throw OfficialForumDraftUnreadableException()
                    val text = (paragraphObj["_0"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostDocument.Block.Paragraph(
                        if (text.isEmpty()) emptyList() else listOf(OfficialForumPostDocument.Inline.Text(text)),
                    )
                }
                return OfficialForumPostDocument.fromBlocks(legacyBlocks)
            }
            if (version > OfficialForumPostDocument.CurrentVersion) {
                throw OfficialForumDraftUnreadableException()
            }
            val blocks = blocksArray.map { element ->
                val node = element as? JsonObject ?: throw OfficialForumDraftUnreadableException()
                when ((node["type"] as? JsonPrimitive)?.contentOrNull) {
                    "paragraph" -> {
                        val children = node["children"] as? JsonArray
                            ?: throw OfficialForumDraftUnreadableException()
                        OfficialForumPostDocument.Block.Paragraph(decodeInlines(children))
                    }
                    "image" -> {
                        val url = (node["url"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                            ?: throw OfficialForumDraftUnreadableException()
                        OfficialForumPostDocument.Block.Image(url)
                    }
                    else -> throw OfficialForumDraftUnreadableException()
                }
            }
            OfficialForumPostDocument.fromBlocks(blocks)
        } catch (e: OfficialForumDraftUnreadableException) {
            throw e
        } catch (e: Exception) {
            throw OfficialForumDraftUnreadableException(e)
        }
    }

    fun encodeVoteDraft(vote: OfficialForumPostVoteDraft): String =
        encodeVoteObject(vote).toString()

    fun decodeVoteDraft(raw: String): OfficialForumPostVoteDraft = try {
        val obj = json.parseToJsonElement(raw) as? JsonObject
            ?: throw OfficialForumDraftUnreadableException()
        decodeVoteObject(obj)
    } catch (e: OfficialForumDraftUnreadableException) {
        throw e
    } catch (e: Exception) {
        throw OfficialForumDraftUnreadableException(e)
    }

    fun encodePostDraft(draft: OfficialForumPostDraft): String =
        buildJsonObject {
            draft.partId?.let { put("partId", it) }
            put("title", draft.title)
            put("document", json.parseToJsonElement(encodeDocument(draft.document)))
            put("pendingImageCount", draft.pendingImageCount)
            put("sharesToDynamics", draft.sharing.isEnabled)
            put("dynamicVisibility", draft.sharing.visibility.wireValue)
            draft.vote?.let { put("vote", encodeVoteObject(it)) }
            put("isSpoiler", draft.isSpoiler)
        }.toString()

    fun decodePostDraft(raw: String): OfficialForumPostDraft = try {
        val root = json.parseToJsonElement(raw) as? JsonObject
            ?: throw OfficialForumDraftUnreadableException()
        val partId = (root["partId"] as? JsonPrimitive)?.intOrNull
        val title = (root["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val document = when (val docElem = root["document"]) {
            null, JsonNull -> OfficialForumPostDocument()
            is JsonObject -> decodeDocument(docElem.toString())
            is JsonPrimitive -> decodeDocument(docElem.content)
            else -> throw OfficialForumDraftUnreadableException()
        }
        val pendingImageCount = (root["pendingImageCount"] as? JsonPrimitive)?.intOrNull ?: 0
        val shares = (root["sharesToDynamics"] as? JsonPrimitive)?.booleanOrNull ?: false
        val visibility = OfficialForumDynamicVisibility.fromWireValue(
            (root["dynamicVisibility"] as? JsonPrimitive)?.contentOrNull,
        ) ?: OfficialForumDynamicVisibility.Everyone
        val vote = when (val voteElem = root["vote"]) {
            null, JsonNull -> null
            is JsonObject -> decodeVoteObject(voteElem)
            is JsonPrimitive -> decodeVoteDraft(voteElem.content)
            else -> throw OfficialForumDraftUnreadableException()
        }
        val isSpoiler = (root["isSpoiler"] as? JsonPrimitive)?.booleanOrNull ?: false
        OfficialForumPostDraft(
            partId = partId,
            title = title,
            document = document,
            pendingImageCount = pendingImageCount,
            sharing = OfficialForumDynamicSharing(shares, visibility),
            vote = vote,
            isSpoiler = isSpoiler,
        )
    } catch (e: OfficialForumDraftUnreadableException) {
        throw e
    } catch (e: Exception) {
        throw OfficialForumDraftUnreadableException(e)
    }

    fun encodeGuideDraft(draft: OfficialForumGuideDraft): String =
        buildJsonObject {
            draft.partId?.let { put("partId", it) }
            put("title", draft.title)
            put("document", json.parseToJsonElement(encodeDocument(draft.document)))
            draft.coverUrl?.let { put("coverUrl", it) }
            put("isCoverPending", draft.isCoverPending)
            put("pendingImageCount", draft.pendingImageCount)
            put("sharesToDynamics", draft.sharing.isEnabled)
            put("dynamicVisibility", draft.sharing.visibility.wireValue)
            put("isSpoiler", draft.isSpoiler)
        }.toString()

    fun decodeGuideDraft(raw: String): OfficialForumGuideDraft = try {
        val root = json.parseToJsonElement(raw) as? JsonObject
            ?: throw OfficialForumDraftUnreadableException()
        val partId = (root["partId"] as? JsonPrimitive)?.intOrNull
        val title = (root["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val document = when (val docElem = root["document"]) {
            null, JsonNull -> OfficialForumPostDocument()
            is JsonObject -> decodeDocument(docElem.toString())
            is JsonPrimitive -> decodeDocument(docElem.content)
            else -> throw OfficialForumDraftUnreadableException()
        }
        val coverUrl = (root["coverUrl"] as? JsonPrimitive)?.contentOrNull
        val isCoverPending = (root["isCoverPending"] as? JsonPrimitive)?.booleanOrNull ?: false
        val pendingImageCount = (root["pendingImageCount"] as? JsonPrimitive)?.intOrNull ?: 0
        val shares = (root["sharesToDynamics"] as? JsonPrimitive)?.booleanOrNull ?: false
        val visibility = OfficialForumDynamicVisibility.fromWireValue(
            (root["dynamicVisibility"] as? JsonPrimitive)?.contentOrNull,
        ) ?: OfficialForumDynamicVisibility.Everyone
        val isSpoiler = (root["isSpoiler"] as? JsonPrimitive)?.booleanOrNull ?: false
        OfficialForumGuideDraft(
            partId = partId,
            title = title,
            document = document,
            coverUrl = coverUrl,
            isCoverPending = isCoverPending,
            pendingImageCount = pendingImageCount,
            sharing = OfficialForumDynamicSharing(shares, visibility),
            isSpoiler = isSpoiler,
        )
    } catch (e: OfficialForumDraftUnreadableException) {
        throw e
    } catch (e: Exception) {
        throw OfficialForumDraftUnreadableException(e)
    }

    private fun encodeInlines(inlines: List<OfficialForumPostDocument.Inline>): JsonArray =
        buildJsonArray {
            for (inline in inlines) {
                add(
                    buildJsonObject {
                        when (inline) {
                            is OfficialForumPostDocument.Inline.Text -> {
                                put("type", "text")
                                put("text", inline.text)
                                if (inline.bold) put("bold", true)
                                inline.link?.let { put("link", it) }
                            }
                            is OfficialForumPostDocument.Inline.Emoji -> {
                                put("type", "emoji")
                                put("number", inline.number)
                            }
                            is OfficialForumPostDocument.Inline.Mention -> {
                                put("type", "mention")
                                put("uuid", inline.mention.uuid)
                                put("name", inline.mention.name)
                            }
                            is OfficialForumPostDocument.Inline.Image -> {
                                put("type", "image")
                                put("url", inline.url)
                            }
                            is OfficialForumPostDocument.Inline.Spoiler -> {
                                put("type", "spoiler")
                                put("children", encodeInlines(inline.children))
                            }
                        }
                    },
                )
            }
        }

    private fun decodeInlines(array: JsonArray): List<OfficialForumPostDocument.Inline> =
        array.map { element ->
            val child = element as? JsonObject ?: throw OfficialForumDraftUnreadableException()
            when ((child["type"] as? JsonPrimitive)?.contentOrNull) {
                "text" -> {
                    val text = (child["text"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    val bold = (child["bold"] as? JsonPrimitive)?.booleanOrNull ?: false
                    val link = (child["link"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                    OfficialForumPostDocument.Inline.Text(text, bold, link)
                }
                "emoji" -> {
                    val number = (child["number"] as? JsonPrimitive)?.intOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostDocument.Inline.Emoji(number)
                }
                "mention" -> {
                    val uuid = (child["uuid"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    val name = (child["name"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostDocument.Inline.Mention(OfficialForumCommentMention(uuid, name))
                }
                "image" -> {
                    val url = (child["url"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostDocument.Inline.Image(url)
                }
                "spoiler" -> {
                    val nested = child["children"] as? JsonArray
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostDocument.Inline.Spoiler(decodeInlines(nested))
                }
                else -> throw OfficialForumDraftUnreadableException()
            }
        }

    private fun encodeVoteObject(vote: OfficialForumPostVoteDraft): JsonObject =
        buildJsonObject {
            put("version", OfficialForumPostVoteDraft.CurrentVersion)
            put("question", vote.question)
            put("kind", vote.contentKind.wireValue)
            when (vote.contentKind) {
                OfficialForumPostVoteDraft.ContentKind.Text -> put(
                    "options",
                    buildJsonArray { vote.options.forEach { add(JsonPrimitive(it.text)) } },
                )
                OfficialForumPostVoteDraft.ContentKind.Picture -> put(
                    "pictures",
                    buildJsonArray {
                        vote.options.forEach { option ->
                            add(
                                buildJsonObject {
                                    val url = option.picture?.takeIf { it.isUploaded }?.remoteUrl
                                    if (url != null) put("url", url)
                                    put("description", option.text)
                                },
                            )
                        }
                    },
                )
            }
            put("selection", vote.selectionMode.wireValue)
            put("minimum", vote.rawStoredMinimumChoices)
            put("maximum", vote.rawStoredMaximumChoices)
            when (val deadline = vote.deadline) {
                OfficialForumPostVoteDraft.Deadline.Unlimited -> put("deadline", "unlimited")
                is OfficialForumPostVoteDraft.Deadline.DaysLater -> {
                    put("deadline", "days")
                    put("deadlineDays", deadline.days)
                }
                is OfficialForumPostVoteDraft.Deadline.At -> {
                    put("deadline", "date")
                    put("deadlineDate", deadline.instant.toEpochMilli() / 1000.0)
                }
            }
            val participation = vote.participation
            if (participation is OfficialForumPostVoteDraft.Participation.MinimumLevel) {
                put("minimumLevel", participation.level)
            }
        }

    private fun decodeVoteObject(obj: JsonObject): OfficialForumPostVoteDraft {
        val version = (obj["version"] as? JsonPrimitive)?.intOrNull
            ?: throw OfficialForumDraftUnreadableException()
        if (version > OfficialForumPostVoteDraft.CurrentVersion) {
            throw OfficialForumDraftUnreadableException()
        }
        val kindValue = (obj["kind"] as? JsonPrimitive)?.intOrNull ?: 1
        val contentKind = OfficialForumPostVoteDraft.ContentKind.fromWireValue(kindValue)
            ?: throw OfficialForumDraftUnreadableException()
        val options = when (contentKind) {
            OfficialForumPostVoteDraft.ContentKind.Text -> {
                val arr = obj["options"] as? JsonArray ?: throw OfficialForumDraftUnreadableException()
                arr.map { element ->
                    val text = (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostVoteDraft.Option(text = text)
                }
            }
            OfficialForumPostVoteDraft.ContentKind.Picture -> {
                val arr = obj["pictures"] as? JsonArray ?: throw OfficialForumDraftUnreadableException()
                arr.map { element ->
                    val stored = element as? JsonObject ?: throw OfficialForumDraftUnreadableException()
                    val url = (stored["url"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                    val desc = (stored["description"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        ?: throw OfficialForumDraftUnreadableException()
                    OfficialForumPostVoteDraft.Option(
                        text = desc,
                        picture = url?.let(OfficialForumPostVoteDraft.Picture::uploaded)
                            ?: OfficialForumPostVoteDraft.Picture(
                                OfficialForumPostVoteDraft.Picture.State.Failed(""),
                            ),
                    )
                }
            }
        }
        val selectionValue = (obj["selection"] as? JsonPrimitive)?.intOrNull
            ?: throw OfficialForumDraftUnreadableException()
        val selectionMode = OfficialForumPostVoteDraft.SelectionMode.fromWireValue(selectionValue)
            ?: throw OfficialForumDraftUnreadableException()
        val deadline = when ((obj["deadline"] as? JsonPrimitive)?.contentOrNull) {
            "unlimited" -> OfficialForumPostVoteDraft.Deadline.Unlimited
            "days" -> OfficialForumPostVoteDraft.Deadline.DaysLater(
                (obj["deadlineDays"] as? JsonPrimitive)?.intOrNull
                    ?: throw OfficialForumDraftUnreadableException(),
            )
            "date" -> {
                val seconds = (obj["deadlineDate"] as? JsonPrimitive)?.doubleOrNull
                    ?: throw OfficialForumDraftUnreadableException()
                OfficialForumPostVoteDraft.Deadline.At(Instant.ofEpochMilli((seconds * 1000.0).toLong()))
            }
            else -> throw OfficialForumDraftUnreadableException()
        }
        val question = (obj["question"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?: throw OfficialForumDraftUnreadableException()
        val min = (obj["minimum"] as? JsonPrimitive)?.intOrNull
            ?: throw OfficialForumDraftUnreadableException()
        val max = (obj["maximum"] as? JsonPrimitive)?.intOrNull
            ?: throw OfficialForumDraftUnreadableException()
        val minimumLevel = (obj["minimumLevel"] as? JsonPrimitive)?.intOrNull
        return OfficialForumPostVoteDraft(
            question = question,
            contentKind = contentKind,
            options = options,
            selectionMode = selectionMode,
            minimumChoices = min,
            maximumChoices = max,
            deadline = deadline,
            participation = minimumLevel?.let(OfficialForumPostVoteDraft.Participation::MinimumLevel)
                ?: OfficialForumPostVoteDraft.Participation.Anyone,
        )
    }
}

/** In-memory JSON-backed draft store suitable for testing or wrapping with DataStore/file storage. */
class InMemoryOfficialForumDraftStore : OfficialForumDraftStore {
    private val postDrafts = ConcurrentHashMap<String, String>()
    private val guideDrafts = ConcurrentHashMap<String, String>()

    override suspend fun loadPostDraft(identityScope: String): OfficialForumPostDraft? =
        postDrafts[identityScope]?.let(OfficialForumDraftJsonCodec::decodePostDraft)

    override suspend fun savePostDraft(draft: OfficialForumPostDraft, identityScope: String) {
        if (draft.isEmpty) {
            postDrafts.remove(identityScope)
        } else {
            postDrafts[identityScope] = OfficialForumDraftJsonCodec.encodePostDraft(draft)
        }
    }

    override suspend fun deletePostDraft(identityScope: String) {
        postDrafts.remove(identityScope)
    }

    override suspend fun loadGuideDraft(identityScope: String): OfficialForumGuideDraft? =
        guideDrafts[identityScope]?.let(OfficialForumDraftJsonCodec::decodeGuideDraft)

    override suspend fun saveGuideDraft(draft: OfficialForumGuideDraft, identityScope: String) {
        if (draft.isEmpty) {
            guideDrafts.remove(identityScope)
        } else {
            guideDrafts[identityScope] = OfficialForumDraftJsonCodec.encodeGuideDraft(draft)
        }
    }

    override suspend fun deleteGuideDraft(identityScope: String) {
        guideDrafts.remove(identityScope)
    }

    fun putRawPostDraftForTesting(identityScope: String, json: String) {
        postDrafts[identityScope] = json
    }

    fun putRawGuideDraftForTesting(identityScope: String, json: String) {
        guideDrafts[identityScope] = json
    }
}
