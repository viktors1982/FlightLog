package com.flightlog.aviation.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.flightlog.aviation.FlightLogApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? FlightLogApp ?: return@launch
                val active = app.flightRepository.getActiveFlight()
                if (active != null && !active.isSimulated) {
                    FlightTrackerService.attemptBackgroundRecovery(
                        context = context,
                        activeFlight = active,
                        isBootOrPackageRestart = true
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
