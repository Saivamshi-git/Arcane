package dev.mp.arcane.accessibility

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.mp.arcane.R
import dev.mp.arcane.scheduleWatcher
import dev.mp.arcane.services.routines.RoutineSessionManager
import dev.mp.arcane.util.*
import dev.mp.arcane.util.NotificationHelper.BLOCKER_GROUP_KEY
import dev.mp.arcane.util.NotificationHelper.createNotificationChannel
import dev.mp.arcane.util.NotificationHelper.syncRoutineNotification

@SuppressLint("AccessibilityPolicy")
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    // Friction Overlay State
    private var windowManager: WindowManager? = null
    private var blockingView: View? = null
    private var isOverlayShowing = false
    private var frictionStep = 0
    private val maxFrictionSteps = 5
    private var currentlyBlockedPackage: String? = null
    private val temporaryAllowances = mutableMapOf<String, Long>()

    // --- Updated State Variables ---
    private var globalAllowanceExpiry = 0L // Changed from a Map to a single Long
    private var lastAllowedMinutes = 0

    private lateinit var promptSection: View
    private lateinit var timerSection: View
    private lateinit var finishedSection: View

    private var pendingReblockRunnable: Runnable? = null

    private val routinePollRunnable = object : Runnable {
        override fun run() {
            try {
                RoutineSessionManager.evaluateAndSync(this@BlockerService)
                syncRoutineNotification(this@BlockerService)
            } catch (e: Exception) {
                Log.e("BlockerService", "Routine poll error", e)
            }
            handler.postDelayed(this, ROUTINE_POLL_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        createNotificationChannel()

        if (!isPrefsInitialized) {
            val deviceContext = createDeviceProtectedStorageContext()
            prefs = deviceContext.getSharedPreferences("prefs", MODE_PRIVATE)
        }

        scheduleWatcher(this)
        handler.post(routinePollRunnable)
    }

    // 1. --- Updated onAccessibilityEvent ---
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val keyguardManager = getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager
        if (keyguardManager.isKeyguardLocked) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // A. GLOBAL ALLOWANCE CHECK: If timer is running, ignore everything
        if (System.currentTimeMillis() < globalAllowanceExpiry) {
            // If an overlay was somehow left hanging, clean it up
            if (isOverlayShowing && currentlyBlockedPackage != "timeout_session") {
                removeBlockingOverlay()
            }
            return
        }

        // B. OVERLAY PRIORITY: If the "Time's Up" screen is currently showing,
        // do NOT allow background apps to trigger a new "Hold Up" block.
        if (isOverlayShowing && currentlyBlockedPackage == "timeout_session") {
            return
        }

        // C. EVENT FILTERING: Only trigger blocks on actual App Switches or Window changes.
        // This prevents background content updates from re-triggering the overlay
        // immediately after the global timer hits zero.
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        // D. FOCUS MODE LOGIC
        if (prefs.getBoolean("focus_mode", false)) {
            if (Whitelist.isWhitelisted(pkg)) {
                removeBlockingOverlay()
                return
            }

            // If no timer is active and we just switched to/are in a blocked app:
            Log.d("BlockerService", "Blocking $pkg: Timer expired/inactive")
            showBlockingOverlay(pkg)
            return
        }

        // E. ROUTINE LOGIC (Standard Hard Block)
        val blockReason = UsageTracker.checkBlockReason(this, pkg)
        if (blockReason == UsageTracker.BlockReason.ROUTINE_LIMIT ||
            (blockReason != UsageTracker.BlockReason.NONE && !Whitelist.isWhitelisted(pkg))) {
            removeBlockingOverlay()
            performGlobalAction(GLOBAL_ACTION_HOME)
            showBlockedNotification(pkg, blockReason)
        }
    }
    // --- FRICTION OVERLAY METHODS ---

// 1. --- FRICTION OVERLAY METHODS ---

    private fun showBlockingOverlay(pkg: String) {
        // If an overlay is already showing:
        if (isOverlayShowing) {
            // If it's the "Time's Up" screen, don't let a normal app block overwrite it
            if (currentlyBlockedPackage == "timeout_session") return
            // If it's already showing for the same app, don't flicker/re-add
            if (currentlyBlockedPackage == pkg) return

            // Otherwise, remove old to show new
            removeBlockingOverlay()
        }

        currentlyBlockedPackage = pkg
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val inflater = LayoutInflater.from(this)
        blockingView = inflater.inflate(R.layout.overlay_block, null)

        // UI References
        promptSection = blockingView!!.findViewById(R.id.promptSection)
        timerSection = blockingView!!.findViewById(R.id.timerSection)
        finishedSection = blockingView!!.findViewById(R.id.finishedSection)

        // Shared listeners
        val backToFocusAction = View.OnClickListener {
            performGlobalAction(GLOBAL_ACTION_HOME)
            removeBlockingOverlay()
        }
        blockingView!!.findViewById<Button>(R.id.btnBackToFocus).setOnClickListener(backToFocusAction)
        blockingView!!.findViewById<Button>(R.id.btnBackToFocus2).setOnClickListener(backToFocusAction)
        blockingView!!.findViewById<Button>(R.id.btnYes).setOnClickListener { showTimerSelection() }

        // Timer Options
        blockingView!!.findViewById<Button>(R.id.btn1min).setOnClickListener { allowForDuration(1) }
        blockingView!!.findViewById<Button>(R.id.btn5min).setOnClickListener { allowForDuration(5) }
        blockingView!!.findViewById<Button>(R.id.btn10min).setOnClickListener { allowForDuration(10) }

        // Friction Flow
        blockingView!!.findViewById<Button>(R.id.btnAdd5min).setOnClickListener {
            frictionStep = 0
            startFrictionFlow()
        }

        // Logic to decide which screen to show
        if (pkg == "timeout_session") {
            showFinished(lastAllowedMinutes)
        } else {
            showPrompt()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager?.addView(blockingView, params)
            isOverlayShowing = true
        } catch (e: Exception) {
            Log.e("BlockerService", "Error adding overlay", e)
        }
    }

    private fun removeBlockingOverlay() {
        isOverlayShowing = false // Reset state immediately
        try {
            if (blockingView != null && blockingView?.isAttachedToWindow == true) {
                windowManager?.removeViewImmediate(blockingView)
            }
        } catch (e: Exception) {
            Log.e("BlockerService", "Error removing overlay", e)
        } finally {
            blockingView = null
            currentlyBlockedPackage = null
        }
    }

    private fun allowForDuration(minutes: Int) {
        val durationMillis = minutes * 60 * 1000L

        // Set global expiry
        globalAllowanceExpiry = System.currentTimeMillis() + durationMillis
        lastAllowedMinutes = minutes

        // Clear overlay so user can use the phone
        removeBlockingOverlay()

        // Refresh the re-block timer
        pendingReblockRunnable?.let { handler.removeCallbacks(it) }

        pendingReblockRunnable = Runnable {
            globalAllowanceExpiry = 0L // Timer is officially over

            if (prefs.getBoolean("focus_mode", false)) {
                // Show the "Finished" screen globally using the special tag
                showBlockingOverlay("timeout_session")
            }
            pendingReblockRunnable = null
        }

        handler.postDelayed(pendingReblockRunnable!!, durationMillis)
    }
    private fun startFrictionFlow() {
        val tvQuestion = blockingView?.findViewById<TextView>(R.id.tvAwarenessQuestion)
        val btnAdd5 = blockingView?.findViewById<Button>(R.id.btnAdd5min)
        val btnBack2 = blockingView?.findViewById<Button>(R.id.btnBackToFocus2)

        // Ensure the back button still works during the friction flow
        btnBack2?.setOnClickListener {
            performGlobalAction(GLOBAL_ACTION_HOME)
            removeBlockingOverlay()
        }

        if (frictionStep < maxFrictionSteps) {
            tvQuestion?.text = AwarenessQuestions.getRandomQuestion()
            lockButtonForFiveSeconds(btnAdd5, "Continue")
            btnAdd5?.setOnClickListener {
                frictionStep++
                startFrictionFlow()
            }
        } else {
            tvQuestion?.text = "You answered $maxFrictionSteps questions.\nStill want 5 more minutes?"
            lockButtonForFiveSeconds(btnAdd5, "Confirm 5 Minutes")
            btnAdd5?.setOnClickListener {
                frictionStep = 0
                allowForDuration(5)
            }
        }
    }

    private fun lockButtonForFiveSeconds(button: Button?, finalText: String) {
        var secondsRemaining = 5
        button?.isEnabled = false
        button?.text = "Wait ($secondsRemaining)"

        val runnable = object : Runnable {
            override fun run() {
                secondsRemaining--
                if (secondsRemaining > 0) {
                    button?.text = "Wait ($secondsRemaining)"
                    handler.postDelayed(this, 1000)
                } else {
                    button?.text = finalText
                    button?.isEnabled = true
                }
            }
        }
        handler.postDelayed(runnable, 1000)
    }



    private fun showPrompt() {
        promptSection.visibility = View.VISIBLE
        timerSection.visibility = View.GONE
        finishedSection.visibility = View.GONE
    }

    private fun showTimerSelection() {
        promptSection.visibility = View.GONE
        timerSection.visibility = View.VISIBLE
        finishedSection.visibility = View.GONE
    }

    private fun showFinished(minutesCompleted: Int) {
        val awarenessText = blockingView?.findViewById<TextView>(R.id.tvAwarenessQuestion)
        awarenessText?.text = buildString {
            append(minutesCompleted)
            append(" minute")
            if (minutesCompleted > 1) append("s")
            append(" are up.\n\nWas that enough?")
        }
        promptSection.visibility = View.GONE
        timerSection.visibility = View.GONE
        finishedSection.visibility = View.VISIBLE
    }

    @SuppressLint("MissingPermission")
    private fun showBlockedNotification(pkg: String, reason: UsageTracker.BlockReason) {
        val manager = NotificationManagerCompat.from(this)
        if (manager.areNotificationsEnabled().not()) return

        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }

        val contentText = when (reason) {
            UsageTracker.BlockReason.ROUTINE_LIMIT -> getString(R.string.blocked_by_routine, appName)
            else -> getString(R.string.reached_limit, appName)
        }

        val notification = NotificationCompat.Builder(this, BLOCKER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_blocked))
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setGroup(BLOCKER_GROUP_KEY)
            .setAutoCancel(true)
            .build()

        val summary = NotificationCompat.Builder(this, BLOCKER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setGroup(BLOCKER_GROUP_KEY)
            .setGroupSummary(true)
            .build()

        manager.notify(pkg.hashCode(), notification)
        manager.notify(NotificationHelper.BLOCKER_SUMMARY_ID, summary)
    }

    @SuppressLint("MissingPermission")
    private fun showFocusModeNotification(pkg: String) {
        FocusStats.recordBlockEvent(pkg, "focus_mode")
        if (NotificationManagerCompat.from(this).areNotificationsEnabled().not()) return
        if (!prefs.getBoolean("focus_reminders", true)) return

        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }

        val notification = NotificationCompat.Builder(this, BLOCKER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.distraction_blocked))
            .setContentText(getString(R.string.you_were_using, appName))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(this).notify(pkg.hashCode(), notification)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(routinePollRunnable)
        // Add this to stop any 5-minute timers from firing after the service dies
        pendingReblockRunnable?.let { handler.removeCallbacks(it) }
        removeBlockingOverlay()
    }

    companion object {
        private const val ROUTINE_POLL_INTERVAL_MS = 30_000L
    }
}