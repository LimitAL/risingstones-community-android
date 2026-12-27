package top.cxmeow.risingstones.integration.mavenconsumer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.ui.compose.RisingStonesAdventureReviewHomeScreen

@Composable
fun PublishedAdventureReviewHomeScreen(
    service: AdventureReviewService,
    modifier: Modifier = Modifier,
) {
    RisingStonesAdventureReviewHomeScreen(
        service = service,
        onOpenCategory = {},
        onOpenItem = {},
        onNavigateBack = {},
        modifier = modifier,
    )
}
