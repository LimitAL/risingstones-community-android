package top.cxmeow.risingstones.feature.glamour.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.arrayValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.asFlexibleInt
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.element
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.flexibleIntList
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.flexibleText
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.intValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.objectValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.q
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.stringValue
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeOption
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSelection
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourImageUpload
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEligibility
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionJob
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionSource
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionUnconfirmedException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTransportException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTribe
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesFormEncoding
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploading

internal class GlamourSubmissionApiDelegate(
    private val json: Json,
    private val nextTempSuid: () -> String,
    private val imageUploader: RisingStonesImageUploading?,
    private val performRead: suspend (
        strictSuccess: Boolean,
        requireAuth: Boolean,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ) -> JsonObject,
    private val performWrite: suspend (
        strictSuccess: Boolean,
        unconfirmedOnDecodeFailure: Boolean,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ) -> JsonObject,
    private val parseImageUrls: (JsonObject) -> List<String>,
) {
    suspend fun fetchEligibility(): GlamourSubmissionEligibility {
        val data = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamour/glamourTestUser",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data")
        return if (data?.intValue("is_test", "isTest") == 1) {
            GlamourSubmissionEligibility.Eligible
        } else {
            GlamourSubmissionEligibility.NotEligible
        }
    }

    suspend fun fetchCurrentUuid(): String {
        val data = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/userInfo/getUserInfo",
                headers = headers,
            )
        }.objectValue("data")
        val uuid = data?.flexibleText("uuid")?.trim()?.takeIf(String::isNotEmpty)
            ?: throw GlamourException.MissingPayload
        return uuid
    }

    suspend fun fetchTribes(): List<GlamourTribe> {
        val data = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/gameData/tribeList",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: return emptyList()
        val rows = data["list"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { it as? JsonObject }
            .sortedBy { it.intValue("sort") ?: 0 }
            .mapNotNull { item ->
                val id = item.intValue("id") ?: return@mapNotNull null
                val raceId = item.intValue("race_id", "raceId") ?: return@mapNotNull null
                val name = item.stringValue("name")?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                GlamourTribe(id = id, raceId = raceId, name = name)
            }
    }

    suspend fun fetchDyes(): List<GlamourDyeGroup> {
        val response = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/gameData/getDyesList",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val groups = response["data"] as? JsonArray ?: return emptyList()
        return groups.mapNotNull { element ->
            val group = element as? JsonObject ?: return@mapNotNull null
            val groupId = group.intValue("group_id", "groupId") ?: return@mapNotNull null
            val dyes = group.arrayValue("list").mapNotNull(::parseDyeOption)
            if (dyes.isEmpty()) return@mapNotNull null
            GlamourDyeGroup(
                id = groupId,
                name = group.stringValue("group_name", "groupName").orEmpty(),
                dyes = dyes,
            )
        }.sortedBy { it.id }
    }

    suspend fun searchEquipment(query: GlamourSubmissionEquipmentQuery): GlamourSubmissionEquipmentPage {
        val queryItems = buildList {
            add(q("page", query.page.coerceAtLeast(1)))
            add(q("limit", query.limit.coerceAtLeast(1)))
            add(q("name", query.name))
            add(q("equip_slot", query.slot.wireValue))
            query.raceId?.let { add(q("race_id", it)) }
            query.genderId?.let { add(q("gender_id", it)) }
            add(q("tempsuid", nextTempSuid()))
        }
        val data = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/gameData/searchEquip",
                query = queryItems,
                headers = headers,
            )
        }.objectValue("data")
        val items = data?.arrayValue("rows").orEmpty().mapNotNull(::parseEquipment)
        return GlamourSubmissionEquipmentPage(
            items = items,
            totalCount = data?.intValue("count"),
        )
    }

    suspend fun fetchEquipment(id: Int): GlamourSubmissionEquipment {
        val response = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/gameData/getEquipById",
                query = listOf(q("equip_id", id), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val equipment = response.arrayValue("data")
            .firstNotNullOfOrNull(::parseEquipment)
            ?: throw GlamourException.MissingPayload
        return equipment
    }

    suspend fun fetchSubmission(id: Int): GlamourSubmissionSource {
        val data = performRead(true, true) { headers ->
            RisingStonesApiRequest(
                path = "api/home/glamour/glamourDetail",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload

        val entries = data.arrayValue("equipments").mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val slot = GlamourEquipmentSlot.fromWireValue(item.stringValue("slot"))
                ?: return@mapNotNull null
            val equipmentId = item.intValue("equipment_id", "equipmentId")
                ?.takeIf { it > 0 } ?: return@mapNotNull null
            val dyeOptions = item.arrayValue("dyes").mapNotNull(::parseDyeOption)
            val dyes = item.arrayValue("dye_ids", "dyeIds").take(2).map { dyeElem ->
                val dyeId = dyeElem.asFlexibleInt()?.takeIf { it >= 0 } ?: return@map null
                dyeOptions.firstOrNull { it.id == dyeId }
                    ?: GlamourDyeOption(id = dyeId, name = "", color = null)
            }
            EquipmentEntry(slot = slot, equipmentId = equipmentId, dyes = dyes)
        }

        val detailsById = coroutineScope {
            entries.map { it.equipmentId }.distinct().map { equipmentId ->
                async { equipmentId to fetchEquipment(equipmentId) }
            }.awaitAll().toMap()
        }

        val userInfo = data.objectValue("user_info", "userInfo")
        val tribe = data.objectValue("tribe")
        val ornamentInfo = data.objectValue("ort_info", "ortInfo")

        val tagIdsByCategory = linkedMapOf<Int, MutableList<Int>>()
        for (tagElement in data.arrayValue("tags")) {
            val tagObj = tagElement as? JsonObject ?: continue
            val categoryId = tagObj.intValue("category_id", "categoryId") ?: continue
            val tagId = tagObj.intValue("tag_id", "tagId") ?: continue
            tagIdsByCategory.getOrPut(categoryId) { mutableListOf() }.add(tagId)
        }

        val equipmentMap = linkedMapOf<GlamourEquipmentSlot, GlamourEquipmentSelection>()
        for (entry in entries) {
            val equipment = detailsById[entry.equipmentId] ?: continue
            equipmentMap[entry.slot] = GlamourEquipmentSelection(equipment = equipment, dyes = entry.dyes)
        }

        val glasses = ornamentInfo?.parseAccessory("glasses")
        val ornament = ornamentInfo?.parseAccessory("ornament")
        val form = GlamourSubmissionForm(
            title = data.stringValue("title").orEmpty(),
            description = data.stringValue("desc").orEmpty(),
            raceId = data.flexibleIntList(json, "race_ids", "raceIds").firstOrNull(),
            tribeId = tribe?.intValue("tribe_id", "tribeId"),
            genderId = data.flexibleIntList(json, "gender_ids", "genderIds").firstOrNull(),
            tagIdsByCategory = tagIdsByCategory.mapValues { (_, ids) -> ids.toList() },
            equipment = equipmentMap,
            glasses = glasses,
            ornament = ornament,
        )

        val mallEquipmentIds = data.arrayValue("equipments").mapNotNullTo(hashSetOf()) { element ->
            val item = element as? JsonObject ?: return@mapNotNullTo null
            if (item.intValue("is_fashion", "isFashion") != 1) return@mapNotNullTo null
            item.intValue("equipment_id", "equipmentId")?.takeIf { it > 0 }
        }

        return GlamourSubmissionSource(
            id = id,
            authorUuid = data.stringValue("uuid") ?: userInfo?.stringValue("uuid"),
            status = GlamourSubmissionStatus.fromRawValue(data.intValue("status")),
            isHidden = data.intValue("is_hidden", "isHidden") == 1,
            hiddenReason = data.stringValue("mark_msg", "markMsg")?.trim()?.takeIf(String::isNotEmpty),
            updatedAt = data.flexibleText("updated_at", "updatedAt"),
            imageUrls = parseImageUrls(data),
            form = form,
            hasFashionCoupon = data.intValue("fashion_coupon", "fashionCoupon") == 1,
            mallFashionEquipmentIds = mallEquipmentIds,
        )
    }

    suspend fun uploadImage(image: GlamourImageUpload): String {
        val uploader = imageUploader ?: throw GlamourException.AuthenticationRequired
        return try {
            uploader.upload(
                image = RisingStonesImageUpload(bytes = image.bytes, mimeType = image.mimeType),
                channel = RisingStonesImageUploadChannel.Glamour,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RisingStonesImageUploadException.AuthenticationRequired) {
            throw GlamourException.AuthenticationRequired
        } catch (error: RisingStonesImageUploadException.IdentityConflict) {
            throw GlamourException.IdentityConflict
        } catch (error: RisingStonesImageUploadException.Rejected) {
            throw GlamourException.Business(error.code ?: -1, error.serverMessage)
        } catch (error: RisingStonesImageUploadException.InvalidImage) {
            throw IllegalArgumentException(error.message)
        } catch (error: RisingStonesImageUploadException.UnsupportedMimeType) {
            throw IllegalArgumentException(error.message)
        } catch (_: RisingStonesImageUploadException) {
            throw GlamourTransportException()
        }
    }

    suspend fun createGlamour(request: GlamourSubmissionRequest): Int {
        val response = performWrite(true, true) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = "api/home/glamour/createGlamour",
                query = listOf(q("tempsuid", tempSuid)),
                fields = request.formFields() + ("tempsuid" to tempSuid),
                headers = headers,
            )
        }
        val id = response.intValue("data")?.takeIf { it > 0 }
            ?: throw GlamourSubmissionUnconfirmedException()
        return id
    }

    suspend fun updateGlamour(id: Int, updatedAt: String?, request: GlamourSubmissionRequest) {
        performWrite(true, true) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = "api/home/glamour/updateGlamour",
                query = listOf(q("tempsuid", tempSuid)),
                fields = request.formFields() + listOf(
                    "id" to id.toString(),
                    "updated_at" to (updatedAt ?: ""),
                    "tempsuid" to tempSuid,
                ),
                headers = headers,
            )
        }
    }

    suspend fun deleteGlamour(id: Int): String? {
        val response = performWrite(true, false) { headers ->
            RisingStonesApiRequest.jsonDelete(
                path = "api/home/glamour/deleteGlamour",
                body = buildJsonObject { put("glamour_id", id.toString()) },
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        return response.stringValue("msg", "message")?.trim()?.takeIf(String::isNotEmpty)
    }

    suspend fun togglePin(id: Int) {
        performWrite(true, false) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = "api/home/glamour/updateUserTop",
                query = listOf(q("tempsuid", tempSuid)),
                fields = listOf("id" to id.toString(), "tempsuid" to tempSuid),
                headers = headers,
            )
        }
    }

    private fun parseDyeOption(element: JsonElement): GlamourDyeOption? {
        val item = element as? JsonObject ?: return null
        val id = item.intValue("id")?.takeIf { it >= 0 } ?: return null
        val name = item.stringValue("name")?.takeIf(String::isNotEmpty) ?: return null
        return GlamourDyeOption(id = id, name = name, color = item.stringValue("color"))
    }

    private fun parseEquipment(element: JsonElement): GlamourSubmissionEquipment? {
        val item = element as? JsonObject ?: return null
        val id = item.intValue("id") ?: return null
        val name = item.stringValue("name")?.takeIf(String::isNotEmpty) ?: return null
        val jobs = item.arrayValue("class_jobs", "classJobs").mapNotNull { jobElem ->
            val jobObj = jobElem as? JsonObject ?: return@mapNotNull null
            val jobId = jobObj.intValue("id") ?: return@mapNotNull null
            val jobName = jobObj.stringValue("name")?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            GlamourSubmissionJob(id = jobId, name = jobName)
        }
        val blockedSlots = item.arrayValue("equipSlotPolicies", "equip_slot_policies").mapNotNull { policyElem ->
            val policyObj = policyElem as? JsonObject ?: return@mapNotNull null
            if (policyObj.intValue("policy") != -1) return@mapNotNull null
            policyObj.stringValue("slot")?.takeIf(String::isNotEmpty)
        }
        return GlamourSubmissionEquipment(
            id = id,
            name = name,
            iconId = item.flexibleText("icon_id", "iconId", "icon"),
            dyeCount = (item.intValue("dye_count", "dyeCount") ?: 0).coerceIn(0, 2),
            jobs = jobs,
            raceIds = item.flexibleIntList(json, "race_ids", "raceIds"),
            genderIds = item.flexibleIntList(json, "gender_ids", "genderIds"),
            blockedSlots = blockedSlots,
        )
    }

    private fun JsonObject.parseAccessory(prefix: String): GlamourSubmissionAccessory? {
        val id = intValue("${prefix}_id", "${prefix}Id")?.takeIf { it > 0 } ?: return null
        val name = stringValue("${prefix}_name", "${prefix}Name")?.takeIf(String::isNotEmpty)
            ?: return null
        return GlamourSubmissionAccessory(
            id = id,
            name = name,
            iconId = stringValue("${prefix}_icon", "${prefix}Icon"),
        )
    }

    private data class EquipmentEntry(
        val slot: GlamourEquipmentSlot,
        val equipmentId: Int,
        val dyes: List<GlamourDyeOption?>,
    )
}
