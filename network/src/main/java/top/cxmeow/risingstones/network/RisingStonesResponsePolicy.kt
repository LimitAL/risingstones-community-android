package top.cxmeow.risingstones.network

/**
 * Acceptance rule used by the official web client's shared response interceptor.
 *
 * Acceptance does not validate a payload or grant any session capability. Callers must still
 * validate their endpoint's data and preserve endpoint-specific outcomes.
 */
object RisingStonesResponsePolicy {
    const val SuccessCode: Int = 10000
    const val AlternateSuccessCode: Int = 10002
    const val IdentityConflictCode: Int = 10105

    /**
     * Backward-compatible alias for [acceptsWithFallback].
     */
    fun accepts(code: Int?): Boolean = acceptsWithFallback(code)

    /**
     * Strict acceptance check matching endpoints that only treat `10000` as success.
     */
    fun isStrictSuccess(code: Int?): Boolean = code == SuccessCode

    /**
     * Lenient acceptance check matching the official web client interceptor (`10000` or `10002`).
     */
    fun acceptsWithFallback(code: Int?): Boolean =
        code == SuccessCode || code == AlternateSuccessCode

    /**
     * Returns `true` when [code] indicates the session was claimed on another device (`10105`).
     */
    fun isIdentityConflict(code: Int?): Boolean = code == IdentityConflictCode
}
