package dev.mp.arcane.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.mp.arcane.services.routines.RoutineSessionManager
import dev.mp.arcane.util.NotificationHelper
import dev.mp.arcane.util.isPrefsInitialized
import dev.mp.arcane.util.prefs

class RoutineAlarmReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val safeContext = context.createDeviceProtectedStorageContext()
        if (!isPrefsInitialized) {
            prefs = safeContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        }
        RoutineSessionManager.evaluateAndSync(safeContext)
        NotificationHelper.syncRoutineNotification(safeContext)
    }
}

