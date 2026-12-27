package top.cxmeow.risingstones.feature.glamour.domain

/** Ordered equipment slots expected by official glamour submission endpoints. */
enum class GlamourEquipmentSlot(val wireValue: String) {
    MainHand("MAIN_HAND"),
    Head("HEAD"),
    Body("BODY"),
    Gloves("GLOVES"),
    Legs("LEGS"),
    Feet("FEET"),
    OffHand("OFF_HAND"),
    Ears("EARS"),
    Neck("NECK"),
    Wrists("WRISTS"),
    FingerLeft("FINGER_LEFT"),
    FingerRight("FINGER_RIGHT"),
    ;

    companion object {
        val TrailingEmptySlots: List<String> = listOf("WAIST", "SOUL_CRYSTAL")

        fun fromWireValue(value: String?): GlamourEquipmentSlot? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/** Official submission validation limits; text lengths are counted in UTF-16 code units. */
object GlamourSubmissionLimits {
    const val Title: Int = 15
    const val Description: Int = 90
    const val Images: Int = 3
    const val Tags: Int = 6
    const val TagsPerCategory: Int = 3

    fun length(text: String): Int = text.length
}

data class GlamourSubmissionJob(val id: Int, val name: String)

data class GlamourSubmissionEquipment @JvmOverloads constructor(
    val id: Int,
    val name: String,
    val iconId: String? = null,
    val dyeCount: Int = 0,
    val jobs: List<GlamourSubmissionJob> = emptyList(),
    val raceIds: List<Int> = emptyList(),
    val genderIds: List<Int> = emptyList(),
    val blockedSlots: List<String> = emptyList(),
) {
    val effectiveDyeCount: Int get() = dyeCount.coerceIn(0, 2)
}

data class GlamourDyeOption @JvmOverloads constructor(
    val id: Int,
    val name: String,
    val color: String? = null,
) {
    val displayName: String
        get() = name.replace("染剂", "").trim()

    val displayColor: String?
        get() = color?.takeIf {
            it.startsWith("#") && it.length == 7 &&
                it.drop(1).all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
        }
}

data class GlamourDyeGroup(
    val id: Int,
    val name: String,
    val dyes: List<GlamourDyeOption>,
)

data class GlamourSubmissionAccessory @JvmOverloads constructor(
    val id: Int,
    val name: String,
    val iconId: String? = null,
)

data class GlamourEquipmentSelection @JvmOverloads constructor(
    val equipment: GlamourSubmissionEquipment,
    val dyes: List<GlamourDyeOption?> = listOf(null, null),
) {
    val normalizedDyes: List<GlamourDyeOption?>
        get() = List(2) { index ->
            if (index < equipment.effectiveDyeCount) dyes.getOrNull(index) else null
        }

    /** Dye IDs truncated to `equipment.effectiveDyeCount`, with `-1` for undyed slots. */
    val submittedDyeIds: List<Int>
        get() = normalizedDyes
            .take(equipment.effectiveDyeCount)
            .map { dye -> dye?.id?.takeIf { it >= 0 } ?: -1 }
}

enum class GlamourSubmissionField {
    Images,
    Title,
    Description,
    Race,
    Gender,
}

sealed interface GlamourSubmissionIssue {
    data object Required : GlamourSubmissionIssue
    data class TooLong(val maxLength: Int) : GlamourSubmissionIssue
}

data class GlamourSubmissionForm @JvmOverloads constructor(
    val title: String = "",
    val description: String = "",
    val raceId: Int? = null,
    val tribeId: Int? = null,
    val genderId: Int? = null,
    val tagIdsByCategory: Map<Int, List<Int>> = emptyMap(),
    val equipment: Map<GlamourEquipmentSlot, GlamourEquipmentSelection> = emptyMap(),
    val glasses: GlamourSubmissionAccessory? = null,
    val ornament: GlamourSubmissionAccessory? = null,
    val sharesToDynamics: Boolean = false,
) {
    val hasContent: Boolean
        get() = title.isNotEmpty() || description.isNotEmpty() || raceId != null ||
            genderId != null || equipment.isNotEmpty() || glasses != null ||
            ornament != null || tagIds.isNotEmpty()

    val tagIds: List<Int>
        get() = tagIdsByCategory.keys.sorted().flatMap { tagIdsByCategory[it].orEmpty() }

    fun tagIds(categoryId: Int): List<Int> = tagIdsByCategory[categoryId].orEmpty()

    fun canAddTag(categoryId: Int): Boolean =
        tagIds(categoryId).size < GlamourSubmissionLimits.TagsPerCategory &&
            tagIds.size < GlamourSubmissionLimits.Tags

    /** Returns updated form, or `null` if adding exceeds category (<= 3) or total (<= 6) limits. */
    fun tryToggleTag(tagId: Int, categoryId: Int): GlamourSubmissionForm? {
        val current = tagIds(categoryId)
        val updated = if (tagId in current) {
            current.filterNot { it == tagId }
        } else {
            if (!canAddTag(categoryId)) return null
            current + tagId
        }
        val nextMap = if (updated.isEmpty()) {
            tagIdsByCategory - categoryId
        } else {
            tagIdsByCategory + (categoryId to updated)
        }
        return copy(tagIdsByCategory = nextMap)
    }

    fun toggleTag(tagId: Int, categoryId: Int): GlamourSubmissionForm =
        tryToggleTag(tagId, categoryId) ?: this

    fun clearTags(categoryId: Int): GlamourSubmissionForm =
        copy(tagIdsByCategory = tagIdsByCategory - categoryId)

    fun reconcileTags(categories: List<GlamourTagCategory>): GlamourSubmissionForm {
        val reconciled = linkedMapOf<Int, List<Int>>()
        for (category in categories) {
            val known = category.tags.mapTo(hashSetOf(), GlamourTag::id)
            val kept = tagIds(category.id).filter { it in known }
            if (kept.isNotEmpty()) {
                reconciled[category.id] = kept
            }
        }
        return copy(tagIdsByCategory = reconciled)
    }

    val filledSlots: List<GlamourEquipmentSlot>
        get() = GlamourEquipmentSlot.entries.filter { it in equipment }

    val blockedSlots: Set<String>
        get() = equipment.values.flatMapTo(hashSetOf()) { it.equipment.blockedSlots }

    fun isSlotAvailable(slot: GlamourEquipmentSlot): Boolean = slot.wireValue !in blockedSlots

    fun canEquip(candidate: GlamourSubmissionEquipment): Boolean {
        val filled = filledSlots.mapTo(hashSetOf()) { it.wireValue }
        return candidate.blockedSlots.none { it in filled }
    }

    fun withEquipment(
        slot: GlamourEquipmentSlot,
        candidate: GlamourSubmissionEquipment,
        dyes: List<GlamourDyeOption?> = emptyList(),
    ): GlamourSubmissionForm {
        val truncatedDyes = List(2) { index ->
            if (index < candidate.effectiveDyeCount) dyes.getOrNull(index) else null
        }
        val selection = GlamourEquipmentSelection(equipment = candidate, dyes = truncatedDyes)
        return copy(equipment = equipment + (slot to selection))
    }

    fun withoutEquipment(slot: GlamourEquipmentSlot): GlamourSubmissionForm =
        copy(equipment = equipment - slot)

    val equipmentIds: Set<Int>
        get() = equipment.values.mapTo(hashSetOf()) { it.equipment.id }

    val jobs: List<GlamourSubmissionJob>
        get() = equipment[GlamourEquipmentSlot.MainHand]?.equipment?.jobs.orEmpty()

    val selectableRaceIds: Set<Int>?
        get() = intersectionOf(equipment.values.map { it.equipment.raceIds })

    val selectableGenderIds: Set<Int>?
        get() = intersectionOf(equipment.values.map { it.equipment.genderIds })

    fun selectRace(raceId: Int?, tribes: List<GlamourTribe>): GlamourSubmissionForm {
        val validTribeId = tribeId?.takeIf { id ->
            raceId != null && tribes.any { it.id == id && it.raceId == raceId }
        }
        return copy(raceId = raceId, tribeId = validTribeId)
    }

    fun issues(imageCount: Int): Map<GlamourSubmissionField, GlamourSubmissionIssue> {
        val issues = linkedMapOf<GlamourSubmissionField, GlamourSubmissionIssue>()
        if (imageCount <= 0) {
            issues[GlamourSubmissionField.Images] = GlamourSubmissionIssue.Required
        } else if (imageCount > GlamourSubmissionLimits.Images) {
            issues[GlamourSubmissionField.Images] =
                GlamourSubmissionIssue.TooLong(GlamourSubmissionLimits.Images)
        }
        if (title.trim().isEmpty()) {
            issues[GlamourSubmissionField.Title] = GlamourSubmissionIssue.Required
        } else if (GlamourSubmissionLimits.length(title) > GlamourSubmissionLimits.Title) {
            issues[GlamourSubmissionField.Title] =
                GlamourSubmissionIssue.TooLong(GlamourSubmissionLimits.Title)
        }
        if (GlamourSubmissionLimits.length(description) > GlamourSubmissionLimits.Description) {
            issues[GlamourSubmissionField.Description] =
                GlamourSubmissionIssue.TooLong(GlamourSubmissionLimits.Description)
        }
        if (raceId == null) {
            issues[GlamourSubmissionField.Race] = GlamourSubmissionIssue.Required
        }
        if (genderId == null) {
            issues[GlamourSubmissionField.Gender] = GlamourSubmissionIssue.Required
        }
        return issues
    }

    private companion object {
        fun intersectionOf(lists: Collection<List<Int>>): Set<Int>? {
            val iterator = lists.iterator()
            if (!iterator.hasNext()) return null
            val result = iterator.next().toMutableSet()
            while (iterator.hasNext()) {
                result.retainAll(iterator.next().toSet())
            }
            return result.takeIf { it.isNotEmpty() }
        }
    }
}

/** Local submission draft scoped per Rising Stones identity. */
data class GlamourSubmissionDraft @JvmOverloads constructor(
    val form: GlamourSubmissionForm = GlamourSubmissionForm(),
    val imageUrls: List<String> = emptyList(),
    val pendingImageCount: Int = 0,
) {
    /** Only toggling sharing without real content or images does not constitute a saved draft. */
    val isEmpty: Boolean
        get() = !form.hasContent && imageUrls.isEmpty() && pendingImageCount == 0
}

class GlamourSubmissionDraftUnreadableException(
    cause: Throwable? = null,
) : GlamourException("Stored glamour submission draft is unreadable") {
    init {
        if (cause != null) {
            initCause(cause)
        }
    }
}

interface GlamourSubmissionDraftStore {
    suspend fun loadDraft(identityScope: String): GlamourSubmissionDraft?
    suspend fun saveDraft(draft: GlamourSubmissionDraft, identityScope: String)
    suspend fun deleteDraft(identityScope: String)
}

/** Submission payload serialized into official `createGlamour` / `updateGlamour` form fields. */
data class GlamourSubmissionRequest @JvmOverloads constructor(
    val form: GlamourSubmissionForm,
    val imageUrls: List<String>,
    val fashionCoupon: Boolean? = null,
) {
    fun formFields(): List<Pair<String, String>> = buildList {
        add("main_image" to imageUrls.firstOrNull().orEmpty())
        add("images" to imageUrls.drop(1).joinToString(","))
        add("title" to form.title)
        add("desc" to form.description)
        add("race_ids" to (form.raceId?.toString() ?: ""))
        form.tribeId?.let { add("tribe_id" to it.toString()) }
        add("gender_ids" to (form.genderId?.toString() ?: ""))
        val tagIds = form.tagIds
        if (tagIds.isNotEmpty()) {
            add("tag_ids" to tagIds.joinToString(","))
        }
        add("is_share" to if (form.sharesToDynamics) "1" else "0")
        add("scope" to "1")
        add("job_ids" to form.jobs.joinToString(",") { it.id.toString() })
        add("equipments" to equipmentsJson(form.equipment))
        add("is_hidden" to "0")
        fashionCoupon?.let { add("fashion_coupon" to if (it) "1" else "0") }
        add("ornaments" to ornamentsJson(glassesId = form.glasses?.id, ornamentId = form.ornament?.id))
    }

    companion object {
        fun equipmentsJson(equipment: Map<GlamourEquipmentSlot, GlamourEquipmentSelection>): String {
            val entries = GlamourEquipmentSlot.entries.map { slot ->
                val selection = equipment[slot]
                if (selection == null) {
                    emptyEquipmentJson(slot.wireValue)
                } else {
                    val dyes = selection.submittedDyeIds.joinToString(",")
                    """{"equipment_id":${selection.equipment.id},"slot":"${slot.wireValue}","dye_ids":[$dyes]}"""
                }
            } + GlamourEquipmentSlot.TrailingEmptySlots.map(::emptyEquipmentJson)
            return "[${entries.joinToString(",")}]"
        }

        private fun emptyEquipmentJson(slot: String): String =
            """{"equipment_id":-1,"slot":"$slot","dye_ids":[]}"""

        fun ornamentsJson(glassesId: Int?, ornamentId: Int?): String =
            """[{"glasses_id":"${glassesId ?: -1}"},{"ornament_id":"${ornamentId ?: -1}"}]"""
    }
}

enum class GlamourSubmissionStatus(val rawValue: Int) {
    Deleted(0),
    Normal(1),
    Blocked(2),
    ReviewPending(3),
    ReviewRejected(4),
    ;

    companion object {
        fun fromRawValue(rawValue: Int?): GlamourSubmissionStatus? =
            entries.firstOrNull { it.rawValue == rawValue }
    }
}

data class GlamourSubmissionBaseline(
    val imageUrls: List<String>,
    val equipment: Map<GlamourEquipmentSlot, SlotValue>,
    val raceId: Int?,
    val tribeId: Int?,
    val genderId: Int?,
    val tagIds: Set<Int>,
    val glassesId: Int?,
    val ornamentId: Int?,
) {
    data class SlotValue(val equipmentId: Int, val dyeIds: List<Int>)

    constructor(form: GlamourSubmissionForm, imageUrls: List<String>) : this(
        imageUrls = imageUrls,
        equipment = form.equipment.mapValues { (_, selection) ->
            SlotValue(
                equipmentId = selection.equipment.id,
                dyeIds = selection.normalizedDyes.map { it?.id ?: -1 },
            )
        },
        raceId = form.raceId,
        tribeId = form.tribeId,
        genderId = form.genderId,
        tagIds = form.tagIds.toSet(),
        glassesId = form.glasses?.id,
        ornamentId = form.ornament?.id,
    )
}

data class GlamourSubmissionSource @JvmOverloads constructor(
    val id: Int,
    val authorUuid: String?,
    val status: GlamourSubmissionStatus?,
    val isHidden: Boolean,
    val hiddenReason: String?,
    val updatedAt: String?,
    val imageUrls: List<String>,
    val form: GlamourSubmissionForm,
    val hasFashionCoupon: Boolean = false,
    val mallFashionEquipmentIds: Set<Int> = emptySet(),
) {
    val isPendingReview: Boolean get() = status == GlamourSubmissionStatus.ReviewPending

    val baseline: GlamourSubmissionBaseline
        get() = GlamourSubmissionBaseline(form = form, imageUrls = imageUrls)
}

enum class GlamourSubmissionEligibility {
    Eligible,
    NotEligible,
    ;

    companion object {
        const val RegisterUrl: String =
            "https://ff14risingstones.web.sdo.com/pc/index.html#/glamourtestregister"
    }
}

class GlamourSubmissionUnconfirmedException :
    GlamourException("The Rising Stones glamour submission result could not be confirmed")

class GlamourImageUpload(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is GlamourImageUpload &&
            mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String = "GlamourImageUpload(mimeType=$mimeType, size=${bytes.size})"
}

data class GlamourSubmissionEquipmentQuery @JvmOverloads constructor(
    val slot: GlamourEquipmentSlot,
    val name: String = "",
    val page: Int = 1,
    val limit: Int = 20,
    val raceId: Int? = null,
    val genderId: Int? = null,
)

data class GlamourSubmissionEquipmentPage(
    val items: List<GlamourSubmissionEquipment>,
    val totalCount: Int?,
)

/** Optional extension for glamour publishing, editing, deleting, pinning, and lookup catalogs. */
interface GlamourSubmissionService : GlamourService {
    val canWriteGlamour: Boolean get() = false

    suspend fun fetchGlamourSubmissionEligibility(): GlamourSubmissionEligibility
    suspend fun fetchCurrentRisingStonesUuid(): String
    suspend fun fetchGlamourTribes(): List<GlamourTribe>
    suspend fun fetchGlamourDyes(): List<GlamourDyeGroup>
    suspend fun searchGlamourSubmissionEquipment(
        query: GlamourSubmissionEquipmentQuery,
    ): GlamourSubmissionEquipmentPage
    suspend fun fetchGlamourEquipment(id: Int): GlamourSubmissionEquipment
    suspend fun fetchGlamourSubmission(id: Int): GlamourSubmissionSource
    suspend fun uploadGlamourImage(image: GlamourImageUpload): String
    suspend fun createGlamour(request: GlamourSubmissionRequest): Int
    suspend fun updateGlamour(id: Int, updatedAt: String?, request: GlamourSubmissionRequest)
    suspend fun deleteGlamour(id: Int): String?
    suspend fun toggleGlamourPin(id: Int)
}
