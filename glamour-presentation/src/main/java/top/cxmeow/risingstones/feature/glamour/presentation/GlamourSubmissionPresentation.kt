package top.cxmeow.risingstones.feature.glamour.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.feature.glamour.domain.GlamourBrowsingService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeOption
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionCouponDecision
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPeriod
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSeasonService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionStylistStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourImageUpload
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRace
import top.cxmeow.risingstones.feature.glamour.domain.GlamourService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionBaseline
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraft
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftStore
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftUnreadableException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEligibility
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionField
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionIssue
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionLimits
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionSource
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTagCategory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTribe

sealed interface GlamourSubmissionMode {
    data object Create : GlamourSubmissionMode
    data class Edit(val source: GlamourSubmissionSource) : GlamourSubmissionMode
}

data class GlamourSubmissionUiState(
    val mode: GlamourSubmissionMode = GlamourSubmissionMode.Create,
    val eligibility: GlamourSubmissionEligibility? = null,
    val isCheckingEligibility: Boolean = false,
    val races: List<GlamourRace> = emptyList(),
    val tribes: List<GlamourTribe> = emptyList(),
    val tagCategories: List<GlamourTagCategory> = emptyList(),
    val dyeGroups: List<GlamourDyeGroup> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val form: GlamourSubmissionForm = GlamourSubmissionForm(),
    val imageUrls: List<String> = emptyList(),
    val pendingUploadCount: Int = 0,
    val issues: Map<GlamourSubmissionField, GlamourSubmissionIssue> = emptyMap(),
    val period: GlamourFashionPeriod? = null,
    val stylistStatus: GlamourFashionStylistStatus? = null,
    val mallFashionStatus: Map<Int, Boolean> = emptyMap(),
    val attachesFashionCoupon: Boolean = false,
    val restorableDraft: GlamourSubmissionDraft? = null,
    val draftUnreadable: Boolean = false,
    val isSubmitting: Boolean = false,
    val unchangedHiddenSubmissionError: Boolean = false,
    val error: String? = null,
    val submittedGlamourId: Int? = null,
) {
    val isUploadingImages: Boolean get() = pendingUploadCount > 0
    val canAddImage: Boolean get() = imageUrls.size + pendingUploadCount < GlamourSubmissionLimits.Images

    val fashionCouponDecision: GlamourFashionCouponDecision
        get() {
            val editSource = (mode as? GlamourSubmissionMode.Edit)?.source
            return GlamourFashionCouponDecision(
                period = period,
                stylistStatus = stylistStatus,
                equipmentIds = form.equipmentIds,
                mallFashionStatus = mallFashionStatus,
                originalHasCoupon = editSource?.hasFashionCoupon == true,
                isAttaching = attachesFashionCoupon,
            )
        }

    val isUnchangedHiddenResubmission: Boolean
        get() {
            val source = (mode as? GlamourSubmissionMode.Edit)?.source ?: return false
            if (!source.isHidden) return false
            return GlamourSubmissionBaseline(form = form, imageUrls = imageUrls) == source.baseline
        }
}

class GlamourSubmissionViewModel(
    private val service: GlamourService,
    private val draftStore: GlamourSubmissionDraftStore? = null,
    private val identityScope: String? = null,
    initialMode: GlamourSubmissionMode = GlamourSubmissionMode.Create,
) : ViewModel() {
    private val submissionService = service as? GlamourSubmissionService
    private val browsingService = service as? GlamourBrowsingService
    private val fashionService = service as? GlamourFashionSeasonService

    private val mutableState = MutableStateFlow(
        when (initialMode) {
            GlamourSubmissionMode.Create -> GlamourSubmissionUiState()
            is GlamourSubmissionMode.Edit -> GlamourSubmissionUiState(
                mode = initialMode,
                form = initialMode.source.form,
                imageUrls = initialMode.source.imageUrls,
                mallFashionStatus = initialMode.source.mallFashionEquipmentIds.associateWith { true },
                attachesFashionCoupon = initialMode.source.hasFashionCoupon,
            )
        },
    )
    val state: StateFlow<GlamourSubmissionUiState> = mutableState.asStateFlow()

    val canWriteGlamour: Boolean
        get() = submissionService?.canWriteGlamour == true

    fun checkEligibility() {
        val submission = submissionService ?: return
        if (mutableState.value.isCheckingEligibility) return
        mutableState.update { it.copy(isCheckingEligibility = true, error = null) }
        viewModelScope.launch {
            try {
                val result = submission.fetchGlamourSubmissionEligibility()
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(eligibility = result, isCheckingEligibility = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isCheckingEligibility = false, error = error.message) }
            }
        }
    }

    fun loadCatalog() {
        val submission = submissionService ?: return
        if (mutableState.value.isLoadingCatalog) return
        mutableState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
        viewModelScope.launch {
            try {
                val (races, tribes, tags, dyes) = coroutineScope {
                    val racesDeferred = async { service.fetchRaces() }
                    val tribesDeferred = async { submission.fetchGlamourTribes() }
                    val tagsDeferred = async {
                        browsingService?.fetchTagCategories().orEmpty().filter { it.tags.isNotEmpty() }
                    }
                    val dyesDeferred = async { submission.fetchGlamourDyes() }
                    CatalogBundle(
                        races = racesDeferred.await(),
                        tribes = tribesDeferred.await(),
                        tags = tagsDeferred.await(),
                        dyes = dyesDeferred.await(),
                    )
                }
                currentCoroutineContext().ensureActive()
                mutableState.update { state ->
                    state.copy(
                        races = races,
                        tribes = tribes,
                        tagCategories = tags,
                        dyeGroups = dyes,
                        form = state.form.reconcileTags(tags),
                        isLoadingCatalog = false,
                        catalogError = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isLoadingCatalog = false, catalogError = error.message) }
            }
        }
    }

    fun loadFashionContext() {
        val fashion = fashionService ?: return
        viewModelScope.launch {
            val period = runCatching { fashion.fetchFashionPeriod() }.getOrNull()
            val stylist = runCatching { fashion.fetchFashionStylistStatus() }.getOrNull()
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(period = period, stylistStatus = stylist) }
            refreshMallFashionStatus()
        }
    }

    fun checkDraft() {
        val store = draftStore ?: return
        val scope = identityScope?.takeIf(String::isNotBlank) ?: return
        if (mutableState.value.mode != GlamourSubmissionMode.Create) return
        viewModelScope.launch {
            try {
                val loaded = store.loadDraft(scope)?.takeUnless { it.isEmpty }
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(restorableDraft = loaded, draftUnreadable = false) }
            } catch (_: GlamourSubmissionDraftUnreadableException) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(restorableDraft = null, draftUnreadable = true) }
            }
        }
    }

    fun restoreDraft() {
        val draft = mutableState.value.restorableDraft ?: return
        mutableState.update { state ->
            state.copy(
                form = draft.form.reconcileTags(state.tagCategories.ifEmpty { emptyList() })
                    .let { if (state.tagCategories.isEmpty()) draft.form else it },
                imageUrls = draft.imageUrls.take(GlamourSubmissionLimits.Images),
                restorableDraft = null,
            )
        }
        refreshMallFashionStatus()
    }

    fun discardDraft() {
        val store = draftStore
        val scope = identityScope?.takeIf(String::isNotBlank)
        mutableState.update { it.copy(restorableDraft = null, draftUnreadable = false) }
        if (store != null && scope != null) {
            viewModelScope.launch { runCatching { store.deleteDraft(scope) } }
        }
    }

    fun saveDraft() {
        val store = draftStore ?: return
        val scope = identityScope?.takeIf(String::isNotBlank) ?: return
        val state = mutableState.value
        if (state.mode != GlamourSubmissionMode.Create) return
        val draft = GlamourSubmissionDraft(
            form = state.form,
            imageUrls = state.imageUrls,
            pendingImageCount = state.pendingUploadCount,
        )
        viewModelScope.launch { runCatching { store.saveDraft(draft, scope) } }
    }

    fun updateTitle(title: String) = updateForm { it.copy(title = title) }
    fun updateDescription(description: String) = updateForm { it.copy(description = description) }
    fun selectRace(raceId: Int?) = updateForm { it.selectRace(raceId, mutableState.value.tribes) }
    fun selectTribe(tribeId: Int?) = updateForm { it.copy(tribeId = tribeId) }
    fun selectGender(genderId: Int?) = updateForm { it.copy(genderId = genderId) }
    fun toggleTag(tagId: Int, categoryId: Int): Boolean {
        val updated = mutableState.value.form.tryToggleTag(tagId, categoryId) ?: return false
        updateForm { updated }
        return true
    }

    fun setEquipment(
        slot: GlamourEquipmentSlot,
        equipment: GlamourSubmissionEquipment,
        dyes: List<GlamourDyeOption?> = emptyList(),
    ) {
        updateForm { it.withEquipment(slot, equipment, dyes) }
        refreshMallFashionStatus()
    }

    fun removeEquipment(slot: GlamourEquipmentSlot) {
        updateForm { it.withoutEquipment(slot) }
    }

    fun setGlasses(glasses: GlamourSubmissionAccessory?) = updateForm { it.copy(glasses = glasses) }
    fun setOrnament(ornament: GlamourSubmissionAccessory?) = updateForm { it.copy(ornament = ornament) }
    fun setSharesToDynamics(shares: Boolean) = updateForm { it.copy(sharesToDynamics = shares) }
    fun setAttachesFashionCoupon(attaches: Boolean) {
        mutableState.update { it.copy(attachesFashionCoupon = attaches) }
    }

    fun uploadImage(image: GlamourImageUpload) {
        val submission = submissionService ?: return
        if (!mutableState.value.canAddImage) return
        mutableState.update { it.copy(pendingUploadCount = it.pendingUploadCount + 1, error = null) }
        viewModelScope.launch {
            try {
                val url = submission.uploadGlamourImage(image)
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        imageUrls = (it.imageUrls + url).take(GlamourSubmissionLimits.Images),
                        pendingUploadCount = (it.pendingUploadCount - 1).coerceAtLeast(0),
                    )
                }
            } catch (cancelled: CancellationException) {
                mutableState.update { it.copy(pendingUploadCount = (it.pendingUploadCount - 1).coerceAtLeast(0)) }
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        pendingUploadCount = (it.pendingUploadCount - 1).coerceAtLeast(0),
                        error = error.message,
                    )
                }
            }
        }
    }

    fun removeImageAt(index: Int) {
        mutableState.update { state ->
            if (index !in state.imageUrls.indices) return@update state
            val next = state.imageUrls.toMutableList().apply { removeAt(index) }
            state.copy(imageUrls = next, unchangedHiddenSubmissionError = false)
        }
    }

    fun makeCoverImage(index: Int) {
        mutableState.update { state ->
            if (index !in state.imageUrls.indices || index == 0) return@update state
            val next = state.imageUrls.toMutableList()
            val chosen = next.removeAt(index)
            next.add(0, chosen)
            state.copy(imageUrls = next, unchangedHiddenSubmissionError = false)
        }
    }

    fun submit(onSuccess: (Int) -> Unit = {}) {
        val submission = submissionService ?: return
        val current = mutableState.value
        if (current.isSubmitting || current.isUploadingImages) return
        val issues = current.form.issues(current.imageUrls.size)
        if (issues.isNotEmpty()) {
            mutableState.update { it.copy(issues = issues) }
            return
        }
        if (current.isUnchangedHiddenResubmission) {
            mutableState.update { it.copy(unchangedHiddenSubmissionError = true) }
            return
        }
        val request = GlamourSubmissionRequest(
            form = current.form,
            imageUrls = current.imageUrls,
            fashionCoupon = current.fashionCouponDecision.submittedValue,
        )
        mutableState.update {
            it.copy(
                isSubmitting = true,
                issues = emptyMap(),
                unchangedHiddenSubmissionError = false,
                error = null,
            )
        }
        viewModelScope.launch {
            try {
                val resultId = when (val mode = current.mode) {
                    GlamourSubmissionMode.Create -> {
                        val id = submission.createGlamour(request)
                        val store = draftStore
                        val scope = identityScope?.takeIf(String::isNotBlank)
                        if (store != null && scope != null) {
                            runCatching { store.deleteDraft(scope) }
                        }
                        id
                    }
                    is GlamourSubmissionMode.Edit -> {
                        submission.updateGlamour(mode.source.id, mode.source.updatedAt, request)
                        mode.source.id
                    }
                }
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isSubmitting = false, submittedGlamourId = resultId) }
                onSuccess(resultId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isSubmitting = false, error = error.message) }
            }
        }
    }

    private fun updateForm(transform: (GlamourSubmissionForm) -> GlamourSubmissionForm) {
        mutableState.update { state ->
            state.copy(
                form = transform(state.form),
                issues = emptyMap(),
                unchangedHiddenSubmissionError = false,
            )
        }
    }

    private fun refreshMallFashionStatus() {
        val fashion = fashionService ?: return
        val idsToCheck = mutableState.value.form.equipmentIds
            .filter { it !in mutableState.value.mallFashionStatus }
        if (idsToCheck.isEmpty()) return
        viewModelScope.launch {
            val resolved = coroutineScope {
                idsToCheck.map { id ->
                    async { id to runCatching { fashion.isMallFashionItem(id) }.getOrNull() }
                }.awaitAll()
            }
            currentCoroutineContext().ensureActive()
            mutableState.update { state ->
                val updated = state.mallFashionStatus.toMutableMap()
                for ((id, isMall) in resolved) {
                    if (isMall != null) updated[id] = isMall
                }
                state.copy(mallFashionStatus = updated)
            }
        }
    }

    private data class CatalogBundle(
        val races: List<GlamourRace>,
        val tribes: List<GlamourTribe>,
        val tags: List<GlamourTagCategory>,
        val dyes: List<GlamourDyeGroup>,
    )
}

class GlamourSubmissionViewModelFactory(
    private val service: GlamourService,
    private val draftStore: GlamourSubmissionDraftStore? = null,
    private val identityScope: String? = null,
    private val initialMode: GlamourSubmissionMode = GlamourSubmissionMode.Create,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        GlamourSubmissionViewModel(service, draftStore, identityScope, initialMode) as T
}
