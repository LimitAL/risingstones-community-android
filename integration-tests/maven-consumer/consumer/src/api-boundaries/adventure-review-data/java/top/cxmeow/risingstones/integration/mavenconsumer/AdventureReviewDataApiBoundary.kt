package top.cxmeow.risingstones.integration.mavenconsumer

import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.adventurereview.data.AdventureReviewApiService
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategory
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

suspend fun readPublishedAdventureReviewCategories(
    client: RisingStonesPublicApiClient,
    session: RisingStonesSessionProvider?,
): List<AdventureReviewCategory> =
    AdventureReviewApiService(client, session).fetchCategories()
