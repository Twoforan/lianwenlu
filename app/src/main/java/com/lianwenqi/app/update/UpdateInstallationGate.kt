package com.lianwenqi.app.update

/** Short-lived deduplication shared by automatic, manual and notification installation paths. */
internal class UpdateInstallationGate(
    private val elapsedRealtime: () -> Long,
    private val cooldownMillis: Long = 1_500L
) {
    enum class Route { AUTHORIZATION, INSTALLER }
    private var workId: String? = null
    private val launchedAt = mutableMapOf<Route, Long>()

    @Synchronized fun claim(id: String, route: Route): Boolean {
        if (workId != id) {
            workId = id
            launchedAt.clear()
        }
        val now = elapsedRealtime()
        val previous = launchedAt[route]
        if (previous != null && now - previous in 0 until cooldownMillis) return false
        launchedAt[route] = now
        return true
    }
}
