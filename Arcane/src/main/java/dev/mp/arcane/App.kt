package dev.mp.arcane

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.*
import com.google.android.material.color.DynamicColors
import dev.mp.arcane.accessibility.BlockerService
import dev.mp.arcane.receivers.DailySummaryScheduler
import dev.mp.arcane.services.routines.RoutineAlarmScheduler
import dev.mp.arcane.services.routines.RoutineSessionManager
import dev.mp.arcane.data.GoalStorage
import dev.mp.arcane.util.*
import java.util.concurrent.TimeUnit

class App: Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()

        DynamicColors.applyToActivitiesIfAvailable(this)

        setupSafePreferences()

        AppLimits.init(this)
        Whitelist.init(this)
        BlockApps.init(this)
        FocusStats.init(this)
        GoalStorage.init(this)

        scheduleWatcher(this)

        RoutineSessionManager.evaluateAndSync(this)
        NotificationHelper.syncRoutineNotification(this)
        RoutineAlarmScheduler.scheduleAll(this, dev.mp.arcane.routine.Routines.getAll())

        if (prefs.getBoolean("daily_summary", false)) {
            DailySummaryScheduler.scheduleDailySummary(this)
        }

        setupCrashHandler()
    }

    private fun setupSafePreferences() {
        val deviceContext = createDeviceProtectedStorageContext()

        deviceContext.moveSharedPreferencesFrom(this, "prefs")

        prefs = deviceContext.getSharedPreferences("prefs", MODE_PRIVATE)
    }

    private fun setupCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("ArcaneApp", "CRITICAL CRASH: ${throwable.message}")
            throwable.printStackTrace()

            val intent = Intent(this, BlockerService::class.java)
            val pendingIntent = PendingIntent.getService(
                this,
                111,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager

            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + 1500,
                pendingIntent
            )

            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}


fun scheduleWatcher(context: Context) {
    val workRequest = PeriodicWorkRequestBuilder<ArcaneWorker>(
        15, TimeUnit.MINUTES,
        5, TimeUnit.MINUTES
    ).setConstraints(Constraints.NONE).build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "ArcaneSafetyNet",
        ExistingPeriodicWorkPolicy.KEEP,
        workRequest
    )
}
