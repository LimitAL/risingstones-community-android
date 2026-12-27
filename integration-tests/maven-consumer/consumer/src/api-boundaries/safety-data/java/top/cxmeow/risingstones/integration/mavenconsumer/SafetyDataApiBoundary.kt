package top.cxmeow.risingstones.integration.mavenconsumer

import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.safety.data.RisingStonesSafetyApiService
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportCategory
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

suspend fun readPublishedReportCategories(
    client: RisingStonesPublicApiClient,
    session: RisingStonesSessionProvider?,
): List<RisingStonesReportCategory> =
    RisingStonesSafetyApiService(client, session).fetchReportCategories()
