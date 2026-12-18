package com.flightlog.aviation.service

enum class BackgroundRecoveryAction {
    START_LOCATION_FGS,
    START_DATA_SYNC_FGS,
    DEFER_TO_FOREGROUND
}

/**
 * Pure Android 11–16 (API 30–36) background foreground-service eligibility policy.
 *
 * Prevents:
 * - SecurityException from starting FOREGROUND_SERVICE_TYPE_LOCATION in background without
 *   ACCESS_BACKGROUND_LOCATION (strictly enforced on Android 14+).
 * - ForegroundServiceStartNotAllowedException & ForegroundServiceDidNotStartInTimeException on
 *   Android 15+ where BOOT_COMPLETED / MY_PACKAGE_REPLACED cannot start DATA_SYNC FGS and calling
 *   startForegroundService() without a legally promotable FGS type crashes the process after 5s.
 */
object BackgroundFgsRecoveryPolicy {
    private const val API_ANDROID_11 = 30
    private const val API_ANDROID_15 = 35

    fun decide(
        sdkInt: Int,
        hasFineOrCoarseLocation: Boolean,
        hasBackgroundLocation: Boolean,
        isBootOrPackageRestart: Boolean,
        dataSyncTimedOut: Boolean = false
    ): BackgroundRecoveryAction {
        val canUseLocationFromBackground = hasFineOrCoarseLocation &&
            (sdkInt < API_ANDROID_11 || hasBackgroundLocation)

        if (canUseLocationFromBackground) {
            return BackgroundRecoveryAction.START_LOCATION_FGS
        }

        if (sdkInt >= API_ANDROID_15 && (isBootOrPackageRestart || dataSyncTimedOut)) {
            return BackgroundRecoveryAction.DEFER_TO_FOREGROUND
        }

        return BackgroundRecoveryAction.START_DATA_SYNC_FGS
    }
}
