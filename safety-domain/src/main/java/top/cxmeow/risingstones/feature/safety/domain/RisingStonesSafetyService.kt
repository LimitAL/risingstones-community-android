package top.cxmeow.risingstones.feature.safety.domain

import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

/**
 * Optional contract for uploading report/appeal evidence images via the official `dynamic` COS channel.
 */
fun interface RisingStonesSafetyEvidenceUploadService {
    suspend fun uploadEvidenceImage(image: RisingStonesSafetyEvidenceImage): String
}

/**
 * Official Rising Stones Safety service covering reports, punishments/appeals,
 * user shield/block relations, and dynamic shielding.
 *
 * Community report category listing ([fetchReportCategories]) works anonymously;
 * all other operations require an authenticated session with [RisingStonesCapability.Safety].
 */
interface RisingStonesSafetyService : RisingStonesSafetyEvidenceUploadService {
    val canPerformSafetyActions: Boolean
        get() = false

    suspend fun fetchReportCategories(): List<RisingStonesReportCategory>

    suspend fun fetchGlamourReportCategories(): List<RisingStonesReportCategory>

    suspend fun submitReport(draft: RisingStonesReportDraft)

    suspend fun submitGlamourReport(draft: RisingStonesGlamourReportDraft)

    suspend fun submitAdventureReviewReport(draft: RisingStonesAdventureReviewReportDraft)

    suspend fun fetchCurrentPunishment(): RisingStonesPunishment?

    suspend fun submitAppeal(draft: RisingStonesAppealDraft)

    suspend fun blockUser(toUuid: String, type: RisingStonesBlockType)

    suspend fun unblockUser(toUuid: String, type: RisingStonesBlockType)

    suspend fun fetchBlockedUsers(
        page: Int = 1,
        limit: Int = DEFAULT_PAGE_LIMIT,
    ): RisingStonesBlockedUserPage

    suspend fun shieldDynamic(dynamicId: Int)

    suspend fun unshieldDynamic(dynamicId: Int)

    suspend fun fetchShieldedDynamics(
        page: Int = 1,
        limit: Int = DEFAULT_PAGE_LIMIT,
    ): RisingStonesShieldedDynamicPage

    override suspend fun uploadEvidenceImage(image: RisingStonesSafetyEvidenceImage): String {
        throw RisingStonesSafetyException.EvidenceUploadUnavailable
    }

    companion object {
        const val DEFAULT_PAGE_LIMIT: Int = 10
    }
}

fun RisingStonesSessionProvider.hasSafetyCapability(): Boolean =
    RisingStonesCapability.Safety in capabilities

fun RisingStonesSessionProvider?.requireSafetyCapability(): RisingStonesSessionProvider {
    val provider = this ?: throw RisingStonesSafetyException.AuthenticationRequired
    if (!provider.hasSafetyCapability()) {
        throw RisingStonesSafetyException.CapabilityUnavailable
    }
    return provider
}

sealed class RisingStonesSafetyException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    data object AuthenticationRequired :
        RisingStonesSafetyException("Rising Stones safety authentication is required")

    data object CapabilityUnavailable :
        RisingStonesSafetyException("Rising Stones safety capability is unavailable")

    data object IdentityConflict :
        RisingStonesSafetyException("Rising Stones identity is active on another device")

    data object MissingPayload :
        RisingStonesSafetyException("Rising Stones safety response is missing required payload")

    data object InvalidResponse :
        RisingStonesSafetyException("Invalid Rising Stones safety response")

    data object Network :
        RisingStonesSafetyException("Rising Stones safety transport failed")

    data object EvidenceUploadUnavailable :
        RisingStonesSafetyException("Rising Stones evidence image upload is not configured")

    data object EvidenceUploadFailed :
        RisingStonesSafetyException("Rising Stones evidence image upload failed")

    class Validation(val reason: String) :
        RisingStonesSafetyException("Invalid safety input: $reason")

    class Business(
        val code: Int?,
        val serverMessage: String? = null,
    ) : RisingStonesSafetyException(
        serverMessage?.takeIf(String::isNotBlank)
            ?: "Rising Stones safety request failed (${code ?: "unknown"})",
    )
}
