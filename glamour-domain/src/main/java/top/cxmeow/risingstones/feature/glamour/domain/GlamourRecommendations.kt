package top.cxmeow.risingstones.feature.glamour.domain

/** Query for detail-page related glamour recommendations using the first race and gender ID. */
data class GlamourRecommendationQuery(
    val raceId: Int,
    val genderId: Int,
) {
    companion object {
        fun from(raceIds: List<Int>, genderIds: List<Int>): GlamourRecommendationQuery? {
            val raceId = raceIds.firstOrNull() ?: return null
            val genderId = genderIds.firstOrNull() ?: return null
            return GlamourRecommendationQuery(raceId = raceId, genderId = genderId)
        }

        fun from(detail: GlamourDetail): GlamourRecommendationQuery? =
            from(detail.raceIds, detail.genderIds)
    }
}

object GlamourRecommendations {
    const val VisibleLimit: Int = 3

    /** Excludes [excludingId] and duplicate IDs while preserving server order, capped at [limit]. */
    fun select(
        rows: List<GlamourListingSummary>,
        excludingId: Int,
        limit: Int = VisibleLimit,
    ): List<GlamourListingSummary> {
        if (limit <= 0) return emptyList()
        val seen = hashSetOf(excludingId)
        val result = mutableListOf<GlamourListingSummary>()
        for (row in rows) {
            if (seen.add(row.id)) {
                result += row
                if (result.size >= limit) break
            }
        }
        return result
    }
}

sealed interface GlamourRecommendationsState {
    data object Idle : GlamourRecommendationsState
    data object Loading : GlamourRecommendationsState
    data class Loaded(val items: List<GlamourListingSummary>) : GlamourRecommendationsState
    data object Hidden : GlamourRecommendationsState
}

/** Optional extension for related glamour recommendations and single-item accessory lookups. */
interface GlamourRecommendationService : GlamourService {
    suspend fun fetchRecommendedGlamours(query: GlamourRecommendationQuery): List<GlamourListingSummary>
    suspend fun fetchGlassesById(id: Int): GlamourAccessorySearchResult?
    suspend fun fetchOrnamentById(id: Int): GlamourAccessorySearchResult?
}
