package top.cxmeow.risingstones.feature.glamour.data

import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeOption
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSelection
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraft
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftStore
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftUnreadableException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionJob

/** JSON codec for local glamour submission drafts, matching iOS draft persistence semantics. */
object GlamourSubmissionDraftJsonCodec {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun encodeForm(form: GlamourSubmissionForm): String =
        encodeFormObject(form).toString()

    fun decodeForm(raw: String): GlamourSubmissionForm = try {
        val root = json.parseToJsonElement(raw) as? JsonObject
            ?: throw GlamourSubmissionDraftUnreadableException()
        decodeFormObject(root)
    } catch (error: GlamourSubmissionDraftUnreadableException) {
        throw error
    } catch (error: Exception) {
        throw GlamourSubmissionDraftUnreadableException(error)
    }

    fun encodeDraft(draft: GlamourSubmissionDraft): String =
        buildJsonObject {
            put("form", encodeFormObject(draft.form))
            put(
                "imageUrls",
                buildJsonArray { draft.imageUrls.forEach { add(JsonPrimitive(it)) } },
            )
            put("pendingImageCount", draft.pendingImageCount)
        }.toString()

    fun decodeDraft(raw: String): GlamourSubmissionDraft = try {
        val root = json.parseToJsonElement(raw) as? JsonObject
            ?: throw GlamourSubmissionDraftUnreadableException()
        val formObj = root["form"] as? JsonObject
            ?: throw GlamourSubmissionDraftUnreadableException()
        val imageUrlsArray = root["imageUrls"] as? JsonArray
            ?: throw GlamourSubmissionDraftUnreadableException()
        val imageUrls = imageUrlsArray.map { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                ?: throw GlamourSubmissionDraftUnreadableException()
        }
        val pendingImageCount = (root["pendingImageCount"] as? JsonPrimitive)
            ?.takeIf { it.booleanOrNull == null }?.intOrNull ?: 0
        GlamourSubmissionDraft(
            form = decodeFormObject(formObj),
            imageUrls = imageUrls,
            pendingImageCount = pendingImageCount.coerceAtLeast(0),
        )
    } catch (error: GlamourSubmissionDraftUnreadableException) {
        throw error
    } catch (error: Exception) {
        throw GlamourSubmissionDraftUnreadableException(error)
    }

    private fun encodeFormObject(form: GlamourSubmissionForm): JsonObject =
        buildJsonObject {
            put("title", form.title)
            put("description", form.description)
            form.raceId?.let { put("raceId", it) }
            form.tribeId?.let { put("tribeId", it) }
            form.genderId?.let { put("genderId", it) }
            put(
                "tagIdsByCategory",
                buildJsonObject {
                    for ((categoryId, tagIds) in form.tagIdsByCategory) {
                        put(
                            categoryId.toString(),
                            buildJsonArray { tagIds.forEach { add(JsonPrimitive(it)) } },
                        )
                    }
                },
            )
            put(
                "equipment",
                buildJsonObject {
                    for ((slot, selection) in form.equipment) {
                        put(slot.wireValue, encodeEquipmentSelection(selection))
                    }
                },
            )
            form.glasses?.let { put("glasses", encodeAccessory(it)) }
            form.ornament?.let { put("ornament", encodeAccessory(it)) }
            put("sharesToDynamics", form.sharesToDynamics)
        }

    private fun decodeFormObject(obj: JsonObject): GlamourSubmissionForm {
        val title = obj.requireStringOrDefault("title", "")
        val description = obj.requireStringOrDefault("description", "")
        val raceId = obj.optionalInt("raceId")
        val tribeId = obj.optionalInt("tribeId")
        val genderId = obj.optionalInt("genderId")
        val tagIdsByCategory = decodeTagsMap(obj["tagIdsByCategory"])
        val equipment = decodeEquipmentMap(obj["equipment"])
        val glasses = decodeAccessory(obj["glasses"])
        val ornament = decodeAccessory(obj["ornament"])
        val sharesToDynamics = (obj["sharesToDynamics"] as? JsonPrimitive)?.booleanOrNull ?: false
        return GlamourSubmissionForm(
            title = title,
            description = description,
            raceId = raceId,
            tribeId = tribeId,
            genderId = genderId,
            tagIdsByCategory = tagIdsByCategory,
            equipment = equipment,
            glasses = glasses,
            ornament = ornament,
            sharesToDynamics = sharesToDynamics,
        )
    }

    private fun encodeEquipmentSelection(selection: GlamourEquipmentSelection): JsonObject =
        buildJsonObject {
            put("equipment", encodeEquipment(selection.equipment))
            put(
                "dyes",
                buildJsonArray {
                    selection.normalizedDyes.forEach { dye ->
                        if (dye == null) {
                            add(JsonNull)
                        } else {
                            add(
                                buildJsonObject {
                                    put("id", dye.id)
                                    put("name", dye.name)
                                    dye.color?.let { put("color", it) }
                                },
                            )
                        }
                    }
                },
            )
        }

    private fun encodeEquipment(equipment: GlamourSubmissionEquipment): JsonObject =
        buildJsonObject {
            put("id", equipment.id)
            put("name", equipment.name)
            equipment.iconId?.let { put("iconId", it) }
            put("dyeCount", equipment.effectiveDyeCount)
            put(
                "jobs",
                buildJsonArray {
                    equipment.jobs.forEach { job ->
                        add(
                            buildJsonObject {
                                put("id", job.id)
                                put("name", job.name)
                            },
                        )
                    }
                },
            )
            put("raceIds", buildJsonArray { equipment.raceIds.forEach { add(JsonPrimitive(it)) } })
            put("genderIds", buildJsonArray { equipment.genderIds.forEach { add(JsonPrimitive(it)) } })
            put(
                "blockedSlots",
                buildJsonArray { equipment.blockedSlots.forEach { add(JsonPrimitive(it)) } },
            )
        }

    private fun encodeAccessory(accessory: GlamourSubmissionAccessory): JsonObject =
        buildJsonObject {
            put("id", accessory.id)
            put("name", accessory.name)
            accessory.iconId?.let { put("iconId", it) }
        }

    private fun decodeTagsMap(element: JsonElement?): Map<Int, List<Int>> {
        if (element == null || element is JsonNull) return emptyMap()
        val obj = element as? JsonObject ?: throw GlamourSubmissionDraftUnreadableException()
        val result = linkedMapOf<Int, List<Int>>()
        for ((key, value) in obj) {
            val categoryId = key.toIntOrNull() ?: throw GlamourSubmissionDraftUnreadableException()
            val array = value as? JsonArray ?: throw GlamourSubmissionDraftUnreadableException()
            val ids = array.map { item ->
                (item as? JsonPrimitive)?.takeIf { it.booleanOrNull == null }?.intOrNull
                    ?: throw GlamourSubmissionDraftUnreadableException()
            }
            if (ids.isNotEmpty()) {
                result[categoryId] = ids
            }
        }
        return result
    }

    private fun decodeEquipmentMap(
        element: JsonElement?,
    ): Map<GlamourEquipmentSlot, GlamourEquipmentSelection> {
        if (element == null || element is JsonNull) return emptyMap()
        val obj = element as? JsonObject ?: throw GlamourSubmissionDraftUnreadableException()
        val result = linkedMapOf<GlamourEquipmentSlot, GlamourEquipmentSelection>()
        for ((key, value) in obj) {
            val slot = GlamourEquipmentSlot.fromWireValue(key)
                ?: throw GlamourSubmissionDraftUnreadableException()
            val selObj = value as? JsonObject ?: throw GlamourSubmissionDraftUnreadableException()
            val eqObj = selObj["equipment"] as? JsonObject
                ?: throw GlamourSubmissionDraftUnreadableException()
            val equipment = decodeEquipment(eqObj)
            val dyesArray = selObj["dyes"] as? JsonArray
                ?: throw GlamourSubmissionDraftUnreadableException()
            val dyes = dyesArray.map { dyeElem ->
                if (dyeElem is JsonNull) {
                    null
                } else {
                    val dyeObj = dyeElem as? JsonObject
                        ?: throw GlamourSubmissionDraftUnreadableException()
                    val id = dyeObj.requireInt("id")
                    val name = dyeObj.requireString("name")
                    val color = (dyeObj["color"] as? JsonPrimitive)
                        ?.takeIf { it.isString }?.contentOrNull
                    GlamourDyeOption(id = id, name = name, color = color)
                }
            }
            result[slot] = GlamourEquipmentSelection(equipment = equipment, dyes = dyes)
        }
        return result
    }

    private fun decodeEquipment(obj: JsonObject): GlamourSubmissionEquipment {
        val id = obj.requireInt("id")
        val name = obj.requireString("name")
        val iconId = (obj["iconId"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val dyeCount = obj.optionalInt("dyeCount") ?: 0
        val jobs = (obj["jobs"] as? JsonArray).orEmpty().map { element ->
            val jobObj = element as? JsonObject ?: throw GlamourSubmissionDraftUnreadableException()
            GlamourSubmissionJob(id = jobObj.requireInt("id"), name = jobObj.requireString("name"))
        }
        val raceIds = (obj["raceIds"] as? JsonArray).orEmpty().map {
            (it as? JsonPrimitive)?.takeIf { p -> p.booleanOrNull == null }?.intOrNull
                ?: throw GlamourSubmissionDraftUnreadableException()
        }
        val genderIds = (obj["genderIds"] as? JsonArray).orEmpty().map {
            (it as? JsonPrimitive)?.takeIf { p -> p.booleanOrNull == null }?.intOrNull
                ?: throw GlamourSubmissionDraftUnreadableException()
        }
        val blockedSlots = (obj["blockedSlots"] as? JsonArray).orEmpty().map {
            (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                ?: throw GlamourSubmissionDraftUnreadableException()
        }
        return GlamourSubmissionEquipment(
            id = id,
            name = name,
            iconId = iconId,
            dyeCount = dyeCount,
            jobs = jobs,
            raceIds = raceIds,
            genderIds = genderIds,
            blockedSlots = blockedSlots,
        )
    }

    private fun decodeAccessory(element: JsonElement?): GlamourSubmissionAccessory? {
        if (element == null || element is JsonNull) return null
        val obj = element as? JsonObject ?: throw GlamourSubmissionDraftUnreadableException()
        return GlamourSubmissionAccessory(
            id = obj.requireInt("id"),
            name = obj.requireString("name"),
            iconId = (obj["iconId"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull,
        )
    }

    private fun JsonObject.requireInt(key: String): Int =
        (this[key] as? JsonPrimitive)?.takeIf { it.booleanOrNull == null }?.intOrNull
            ?: throw GlamourSubmissionDraftUnreadableException()

    private fun JsonObject.optionalInt(key: String): Int? = when (val elem = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> elem.takeIf { it.booleanOrNull == null }?.intOrNull
            ?: throw GlamourSubmissionDraftUnreadableException()
        else -> throw GlamourSubmissionDraftUnreadableException()
    }

    private fun JsonObject.requireString(key: String): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?: throw GlamourSubmissionDraftUnreadableException()

    private fun JsonObject.requireStringOrDefault(key: String, default: String): String =
        when (val elem = this[key]) {
            null, JsonNull -> default
            is JsonPrimitive -> elem.takeIf { it.isString }?.contentOrNull
                ?: throw GlamourSubmissionDraftUnreadableException()
            else -> throw GlamourSubmissionDraftUnreadableException()
        }
}

/** In-memory JSON-backed draft store suitable for unit testing and wrapping by persistent host stores. */
class InMemoryGlamourSubmissionDraftStore : GlamourSubmissionDraftStore {
    private val drafts = ConcurrentHashMap<String, String>()

    override suspend fun loadDraft(identityScope: String): GlamourSubmissionDraft? =
        drafts[identityScope]?.let(GlamourSubmissionDraftJsonCodec::decodeDraft)

    override suspend fun saveDraft(draft: GlamourSubmissionDraft, identityScope: String) {
        if (draft.isEmpty) {
            drafts.remove(identityScope)
        } else {
            drafts[identityScope] = GlamourSubmissionDraftJsonCodec.encodeDraft(draft)
        }
    }

    override suspend fun deleteDraft(identityScope: String) {
        drafts.remove(identityScope)
    }

    fun putRawDraftForTesting(identityScope: String, json: String) {
        drafts[identityScope] = json
    }
}
