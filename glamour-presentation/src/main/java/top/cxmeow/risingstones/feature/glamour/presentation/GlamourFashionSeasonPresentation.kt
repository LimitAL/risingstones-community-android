package top.cxmeow.risingstones.feature.glamour.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionExchangedRecord
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoods
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListOrder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPeriod
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecord
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSeasonService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionShippingAddress
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSignUpCondition
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionStylistStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListingSummary
import top.cxmeow.risingstones.feature.glamour.domain.GlamourService

data class GlamourFashionSeasonUiState(
    val period: GlamourFashionPeriod? = null,
    val order: GlamourFashionListOrder = GlamourFashionListOrder.All,
    val items: List<GlamourListingSummary> = emptyList(),
    val page: Int = 1,
    val pageTime: String? = null,
    val hasNextPage: Boolean = false,
    val isLoadingList: Boolean = false,
    val isLoadingMore: Boolean = false,
    val listError: String? = null,
    val stylistStatus: GlamourFashionStylistStatus? = null,
    val signUpCondition: GlamourFashionSignUpCondition? = null,
    val pointsRecords: List<GlamourFashionPointsRecord> = emptyList(),
    val pointsGoods: List<GlamourFashionGoods> = emptyList(),
    val exchangedRecords: List<GlamourFashionExchangedRecord> = emptyList(),
    val lastShippingAddress: GlamourFashionShippingAddress? = null,
    val isLoadingDashboard: Boolean = false,
    val isMutating: Boolean = false,
    val noticeMessage: String? = null,
    val error: String? = null,
)

class GlamourFashionSeasonViewModel(
    private val service: GlamourService,
) : ViewModel() {
    private val fashionService = service as? GlamourFashionSeasonService
    private val mutableState = MutableStateFlow(GlamourFashionSeasonUiState())
    val state: StateFlow<GlamourFashionSeasonUiState> = mutableState.asStateFlow()

    val supportsFashionSeason: Boolean
        get() = fashionService != null

    fun loadPeriodAndList(order: GlamourFashionListOrder = mutableState.value.order) {
        val fashion = fashionService ?: return
        mutableState.update { it.copy(order = order, isLoadingList = true, listError = null) }
        viewModelScope.launch {
            try {
                val (period, listPage) = coroutineScope {
                    val periodDeferred = async { runCatching { fashion.fetchFashionPeriod() }.getOrNull() }
                    val listDeferred = async {
                        fashion.fetchFashionGlamours(
                            GlamourFashionListQuery(page = 1, order = order),
                        )
                    }
                    periodDeferred.await() to listDeferred.await()
                }
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        period = period ?: it.period,
                        items = listPage.items.distinctBy(GlamourListingSummary::id),
                        page = 1,
                        pageTime = listPage.pageTime,
                        hasNextPage = listPage.hasNextPage,
                        isLoadingList = false,
                        listError = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isLoadingList = false, listError = error.message) }
            }
        }
    }

    fun loadMoreList() {
        val fashion = fashionService ?: return
        val current = mutableState.value
        if (!current.hasNextPage || current.isLoadingList || current.isLoadingMore) return
        val nextPage = current.page + 1
        mutableState.update { it.copy(isLoadingMore = true, listError = null) }
        viewModelScope.launch {
            try {
                val page = fashion.fetchFashionGlamours(
                    GlamourFashionListQuery(
                        page = nextPage,
                        order = current.order,
                        pageTime = current.pageTime,
                    ),
                )
                currentCoroutineContext().ensureActive()
                mutableState.update { state ->
                    val existingIds = state.items.mapTo(hashSetOf(), GlamourListingSummary::id)
                    state.copy(
                        items = state.items + page.items.filter { existingIds.add(it.id) },
                        page = nextPage,
                        pageTime = page.pageTime ?: state.pageTime,
                        hasNextPage = page.hasNextPage,
                        isLoadingMore = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isLoadingMore = false, listError = error.message) }
            }
        }
    }

    fun loadStylistDashboard() {
        val fashion = fashionService ?: return
        if (!service.hasCommunityIdentity) return
        mutableState.update { it.copy(isLoadingDashboard = true, error = null) }
        viewModelScope.launch {
            try {
                val status = fashion.fetchFashionStylistStatus()
                val condition = runCatching { fashion.fetchFashionSignUpCondition() }.getOrNull()
                val goods = runCatching { fashion.fetchFashionPointsGoods(page = 1, limit = 20).items }.getOrElse { emptyList() }
                val address = runCatching { fashion.fetchLastFashionShippingAddress() }.getOrNull()
                val records = runCatching { fashion.fetchFashionPointsRecords(page = 1, limit = 10).records }.getOrElse { emptyList() }
                val exchanged = runCatching { fashion.fetchFashionExchangedGoods(page = 1, limit = 20).records }.getOrElse { emptyList() }
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        stylistStatus = status,
                        signUpCondition = condition,
                        pointsGoods = goods,
                        lastShippingAddress = address,
                        pointsRecords = records,
                        exchangedRecords = exchanged,
                        isLoadingDashboard = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isLoadingDashboard = false, error = error.message) }
            }
        }
    }

    fun signUpStylist(autoAttachCoupon: Boolean, onSuccess: () -> Unit = {}) {
        val fashion = fashionService ?: return
        if (mutableState.value.isMutating) return
        mutableState.update { it.copy(isMutating = true, error = null, noticeMessage = null) }
        viewModelScope.launch {
            try {
                fashion.signUpFashionStylist(autoAttachCoupon)
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isMutating = false) }
                onSuccess()
                loadStylistDashboard()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isMutating = false, error = error.message) }
            }
        }
    }

    fun batchAttachCoupon(onSuccess: (Int) -> Unit = {}) {
        val fashion = fashionService ?: return
        if (mutableState.value.isMutating) return
        mutableState.update { it.copy(isMutating = true, error = null, noticeMessage = null) }
        viewModelScope.launch {
            try {
                val count = fashion.batchAttachFashionCoupon()
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isMutating = false) }
                onSuccess(count)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isMutating = false, error = error.message) }
            }
        }
    }

    fun exchangeGoods(
        goodsId: Int,
        shippingAddress: GlamourFashionShippingAddress? = null,
        onSuccess: (String?) -> Unit = {},
    ) {
        val fashion = fashionService ?: return
        if (mutableState.value.isMutating) return
        mutableState.update { it.copy(isMutating = true, error = null, noticeMessage = null) }
        viewModelScope.launch {
            try {
                val message = fashion.exchangeFashionGoods(goodsId, shippingAddress)
                currentCoroutineContext().ensureActive()
                mutableState.update {
                    it.copy(
                        isMutating = false,
                        noticeMessage = message,
                        lastShippingAddress = shippingAddress ?: it.lastShippingAddress,
                    )
                }
                onSuccess(message)
                loadStylistDashboard()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(isMutating = false, error = error.message) }
            }
        }
    }
}

class GlamourFashionSeasonViewModelFactory(
    private val service: GlamourService,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        GlamourFashionSeasonViewModel(service) as T
}
