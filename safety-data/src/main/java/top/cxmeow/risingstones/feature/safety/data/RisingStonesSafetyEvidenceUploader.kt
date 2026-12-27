package top.cxmeow.risingstones.feature.safety.data

import kotlinx.coroutines.CancellationException
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyEvidenceImage
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyEvidenceUploadService
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyException
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

/**
 * Evidence image uploader for safety reports and punishment appeals, reusing the shared
 * [RisingStonesImageUploadChannel.Dynamic] (`"dynamic"`) COS upload channel.
 */
class RisingStonesSafetyEvidenceUploader(
    private val imageUploader: RisingStonesImageUploading,
) : RisingStonesSafetyEvidenceUploadService {
    constructor(
        client: RisingStonesPublicApiClient,
        sessionProvider: RisingStonesSessionProvider,
    ) : this(
        imageUploader = RisingStonesImageUploader(
            client = client,
            sessionProvider = sessionProvider,
        ),
    )

    override suspend fun uploadEvidenceImage(image: RisingStonesSafetyEvidenceImage): String {
        return try {
            imageUploader.upload(
                image = RisingStonesImageUpload(
                    bytes = image.bytes,
                    mimeType = image.mimeType,
                ),
                channel = RisingStonesImageUploadChannel.Dynamic,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: RisingStonesImageUploadException.AuthenticationRequired) {
            throw RisingStonesSafetyException.AuthenticationRequired
        } catch (_: RisingStonesImageUploadException.IdentityConflict) {
            throw RisingStonesSafetyException.IdentityConflict
        } catch (error: RisingStonesImageUploadException.Rejected) {
            if (RisingStonesAuthFailureDetector.isAuthenticationFailure(error.code, error.serverMessage)) {
                throw RisingStonesSafetyException.AuthenticationRequired
            }
            throw RisingStonesSafetyException.Business(error.code, error.serverMessage)
        } catch (_: RisingStonesImageUploadException.InvalidImage) {
            throw RisingStonesSafetyException.Validation("Evidence image payload must not be empty")
        } catch (error: RisingStonesImageUploadException.UnsupportedMimeType) {
            throw RisingStonesSafetyException.Validation(
                "Unsupported evidence image MIME type: ${error.mimeType}",
            )
        } catch (_: RisingStonesImageUploadException) {
            throw RisingStonesSafetyException.EvidenceUploadFailed
        }
    }
}
