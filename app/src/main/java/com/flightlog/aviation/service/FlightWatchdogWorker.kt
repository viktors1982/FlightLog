package com.flightlog.aviation.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.flightlog.aviation.FlightLogApp
import java.util.concurrent.TimeUnit

class FlightWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FlightLogApp ?: return Result.success()
        val active = app.flightRepository.getActiveFlight()
        if (active == null) {
            app.settingsRepository.setActiveFlightId(-1L)
            cancel(applicationContext)
        } else if (!active.isSimulated && !LiveFlightTelemetryBus.telemetry.value.isRecording) {
            // Attempt crash recovery if service was killed while a live flight was active
            FlightTrackerService.attemptBackgroundRecovery(
                context = applicationContext,
                activeFlight = active,
                isBootOrPackageRestart = false
            )
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "flightlog_watchdog"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<FlightWatchdogWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
