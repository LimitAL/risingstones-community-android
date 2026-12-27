package top.cxmeow.risingstones.integration.mavenconsumer

import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.settings.data.RisingStonesSettingsApiService
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsSnapshot
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

suspend fun readPublishedSettings(
    client: RisingStonesPublicApiClient,
    session: RisingStonesSessionProvider,
): RisingStonesSettingsSnapshot =
    RisingStonesSettingsApiService(client, session).fetchSettings()
