package top.cxmeow.risingstones.feature.profile.domain

/** Raw optional aggregates from this profile response, independent of loaded relation lists. */
data class ProfileReadCounts(val following: Long?, val followers: Long?, val liked: Long?) {
    init { require(listOfNotNull(following, followers, liked).all { it >= 0 }) }
}
/** Additive projection: published CommunityProfile and ProfileGuildSnapshot ABI stays intact. */
data class ProfileReadSnapshot @JvmOverloads constructor(
    val profile: CommunityProfile,
    val guild: ProfileGuildReference?,
    val counts: ProfileReadCounts,
    /** Null means missing/malformed badge facts; empty means no displayed badges, not no owned badges. */
    val badges: List<ProfileBadge>? = null,
    val relation: Int? = null,
    val guildTag: String? = null,
) {
    val followState: RisingStonesFollowState?
        get() = RisingStonesFollowState.fromRelation(relation)

    val guildDisplayName: String?
        get() {
            val guildName = guild?.name
                ?: profile.facts.firstOrNull { it.kind == ProfileFactKind.Guild }?.value
            return ProfileGuildReference.formatGuildDisplayName(guildName, guildTag ?: guild?.tag)
        }

    fun copy(profile: CommunityProfile, guild: ProfileGuildReference?, counts: ProfileReadCounts): ProfileReadSnapshot =
        ProfileReadSnapshot(profile, guild, counts, badges, relation, guildTag)

    fun copy(
        profile: CommunityProfile,
        guild: ProfileGuildReference?,
        counts: ProfileReadCounts,
        badges: List<ProfileBadge>?,
    ): ProfileReadSnapshot =
        ProfileReadSnapshot(profile, guild, counts, badges, relation, guildTag)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: ProfileReadSnapshot,
            profile: CommunityProfile?,
            guild: ProfileGuildReference?,
            counts: ProfileReadCounts?,
            mask: Int,
            marker: Any?,
        ): ProfileReadSnapshot =
            source.copy(
                if (mask and 1 != 0) source.profile else requireNotNull(profile),
                if (mask and 2 != 0) source.guild else guild,
                if (mask and 4 != 0) source.counts else requireNotNull(counts),
            )

        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: ProfileReadSnapshot,
            profile: CommunityProfile?,
            guild: ProfileGuildReference?,
            counts: ProfileReadCounts?,
            badges: List<ProfileBadge>?,
            mask: Int,
            marker: Any?,
        ): ProfileReadSnapshot =
            source.copy(
                if (mask and 1 != 0) source.profile else requireNotNull(profile),
                if (mask and 2 != 0) source.guild else guild,
                if (mask and 4 != 0) source.counts else requireNotNull(counts),
                if (mask and 8 != 0) source.badges else badges,
            )
    }
}
