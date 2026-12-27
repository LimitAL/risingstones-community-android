package top.cxmeow.risingstones.feature.adventurereview.domain

/**
 * In-memory per-identity tracker recording whether the Adventure Review spoiler gate
 * has been acknowledged during the current app session.
 * Guests use a dedicated key (`null` identityKey) and switching characters re-prompts.
 */
class AdventureReviewSpoilerAcknowledgement {
    private val acknowledgedKeys = mutableSetOf<String>()

    @Synchronized
    fun isAcknowledged(identityKey: String?): Boolean =
        (identityKey ?: GUEST_KEY) in acknowledgedKeys

    @Synchronized
    fun acknowledge(identityKey: String?) {
        acknowledgedKeys.add(identityKey ?: GUEST_KEY)
    }

    @Synchronized
    fun reset(identityKey: String?) {
        acknowledgedKeys.remove(identityKey ?: GUEST_KEY)
    }

    @Synchronized
    fun clear() {
        acknowledgedKeys.clear()
    }

    private companion object {
        const val GUEST_KEY = "guest"
    }
}
