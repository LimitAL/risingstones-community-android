package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.serialization.json.Json
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageCategory
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageUploadException
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageUploadInput
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageUploadService
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishLimits
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

/**
 * Wraps [RisingStonesImageUploading] for recruitment image uploads:
 * - Beginner, Other, and Guild use [RisingStonesImageUploadChannel.Posts].
 * - RolePlay uses [RisingStonesImageUploadChannel.Recruit] with a strict 2 MB limit.
 */
class RecruitmentImageUploadApiService(
    private val uploader: RisingStonesImageUploading,
) : RecruitmentImageUploadService {

    constructor(
        client: RisingStonesPublicApiClient,
        sessionProvider: RisingStonesSessionProvider,
        json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    ) : this(RisingStonesImageUploader(client = client, sessionProvider = sessionProvider, json = json))

    override suspend fun uploadImage(
        input: RecruitmentImageUploadInput,
        category: RecruitmentImageCategory,
    ): String {
        if (input.bytes.isEmpty()) {
            throw RecruitmentImageUploadException.EmptyImage()
        }
        val channel = channelFor(category)
        if (category == RecruitmentImageCategory.RolePlay &&
            input.bytes.size > RolePlayRecruitmentPublishLimits.MaximumImageByteCount
        ) {
            throw RecruitmentImageUploadException.ImageTooLarge(
                actualBytes = input.bytes.size,
                maxBytes = RolePlayRecruitmentPublishLimits.MaximumImageByteCount,
            )
        }
        return try {
            uploader.upload(RisingStonesImageUpload(input.bytes, input.mimeType), channel)
        } catch (error: RisingStonesImageUploadException.InvalidImage) {
            throw RecruitmentImageUploadException.EmptyImage()
        } catch (error: RisingStonesImageUploadException.UnsupportedMimeType) {
            throw RecruitmentImageUploadException.UnsupportedMimeType(error.mimeType)
        } catch (error: RisingStonesImageUploadException.AuthenticationRequired) {
            throw RecruitmentImageUploadException.AuthenticationRequired(error)
        } catch (error: RisingStonesImageUploadException.IdentityConflict) {
            throw RecruitmentImageUploadException.IdentityConflict(error.code, error.serverMessage, error)
        } catch (error: RisingStonesImageUploadException.Rejected) {
            throw RecruitmentImageUploadException.Rejected(error.code, error.serverMessage)
        } catch (error: RisingStonesImageUploadException) {
            throw RecruitmentImageUploadException.UploadFailed(error)
        }
    }

    companion object {
        fun channelFor(category: RecruitmentImageCategory): RisingStonesImageUploadChannel =
            when (category) {
                RecruitmentImageCategory.Beginner,
                RecruitmentImageCategory.Other,
                RecruitmentImageCategory.Guild -> RisingStonesImageUploadChannel.Posts
                RecruitmentImageCategory.RolePlay -> RisingStonesImageUploadChannel.Recruit
            }
    }
}
