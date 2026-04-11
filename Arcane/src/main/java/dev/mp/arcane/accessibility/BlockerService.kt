package dev.mp.arcane.accessibility

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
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

    // Timer State
    private var globalAllowanceExpiry = 0L
    private var lastAllowedMinutes = 0
    private var pendingReblockRunnable: Runnable? = null

    private lateinit var promptSection: View
    private lateinit var timerSection: View
    private lateinit var finishedSection: View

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

    // --- UPDATED LOGIC ---
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val km = getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager

        // 1. HARD EXIT: Phone locked? Kill overlay immediately.
        if (km.isKeyguardLocked) {
            if (isOverlayShowing) removeBlockingOverlay()
            return
        }

        val pkg = event.packageName?.toString() ?: return

        // 2. SYSTEM & SELF PROTECTION
        if (pkg == "com.android.systemui" || pkg == packageName) {
            return
        }

        // 3. HOME SCREEN DETECTION: Always remove overlay on Home
        if (isLauncher(pkg)) {
            // We only keep the overlay on Home if it's the "Time's Up" session
            if (isOverlayShowing && currentlyBlockedPackage != "timeout_session") {
                removeBlockingOverlay()
            }
            return
        }

        // 4. TIMER BYPASS: If an allowance is active, hide overlay (unless it's the session end screen)
        if (System.currentTimeMillis() < globalAllowanceExpiry) {
            if (isOverlayShowing && currentlyBlockedPackage != "timeout_session") {
                removeBlockingOverlay()
            }
            return
        }

        // 5. SESSION LOCK: Let the "Time's Up" screen stay until dismissed.
        if (isOverlayShowing && currentlyBlockedPackage == "timeout_session") {
            return
        }

        // 6. WINDOW CHANGE FILTER
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        // 7. MASTER GATE: Focus Mode Check
        val isFocusModeActive = prefs.getBoolean("focus_mode", false)
        if (!isFocusModeActive) {
            if (isOverlayShowing) removeBlockingOverlay()
            return
        }

        // 8. BLOCK LOGIC
        if (BlockApps.isBlocked(pkg)) {
            showBlockingOverlay(pkg)
        } else {
            // If the current app is safe/whitelisted and we aren't in a timeout session, clean up.
            if (isOverlayShowing && currentlyBlockedPackage != "timeout_session") {
                removeBlockingOverlay()
            }
        }

        // 9. ROUTINE LOGIC (Fallback for usage limits)
        val blockReason = UsageTracker.checkBlockReason(this, pkg)
        if (blockReason != UsageTracker.BlockReason.NONE) {
            removeBlockingOverlay()
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    // Helper to detect current Home Screen
    private fun isLauncher(packageName: String): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return packageName == resolveInfo?.activityInfo?.packageName
    }

    private fun showBlockingOverlay(pkg: String) {
        if (isOverlayShowing && currentlyBlockedPackage == pkg) return
        if (isOverlayShowing && currentlyBlockedPackage == "timeout_session") return

        if (isOverlayShowing || blockingView != null) {
            removeBlockingOverlay()
        }

        currentlyBlockedPackage = pkg
        isOverlayShowing = true

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val inflater = LayoutInflater.from(this)
        blockingView = inflater.inflate(R.layout.overlay_block, null)

        promptSection = blockingView!!.findViewById(R.id.promptSection)
        timerSection = blockingView!!.findViewById(R.id.timerSection)
        finishedSection = blockingView!!.findViewById(R.id.finishedSection)

        val backAction = View.OnClickListener {
            performGlobalAction(GLOBAL_ACTION_HOME)
            removeBlockingOverlay()
        }

        blockingView!!.findViewById<Button>(R.id.btnBackToFocus).setOnClickListener(backAction)
        blockingView!!.findViewById<Button>(R.id.btnBackToFocus2).setOnClickListener(backAction)
        blockingView!!.findViewById<Button>(R.id.btnYes).setOnClickListener { showTimerSelection() }

        blockingView!!.findViewById<Button>(R.id.btn1min).setOnClickListener { allowForDuration(1) }
        blockingView!!.findViewById<Button>(R.id.btn5min).setOnClickListener { allowForDuration(5) }
        blockingView!!.findViewById<Button>(R.id.btn10min).setOnClickListener { allowForDuration(10) }
        blockingView!!.findViewById<Button>(R.id.btnAdd5min).setOnClickListener {
            frictionStep = 0
            startFrictionFlow()
        }

        if (pkg == "timeout_session") showFinished(lastAllowedMinutes) else showPrompt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager?.addView(blockingView, params)
        } catch (e: Exception) {
            Log.e("BlockerService", "Error adding overlay", e)
            isOverlayShowing = false
        }
    }

    private fun removeBlockingOverlay() {
        isOverlayShowing = false
        currentlyBlockedPackage = null
        frictionStep = 0

        try {
            if (blockingView != null && blockingView?.isAttachedToWindow == true) {
                windowManager?.removeViewImmediate(blockingView)
                blockingView = null
            }
        } catch (e: Exception) {
            Log.e("BlockerService", "Error removing overlay", e)
        }
    }

    private fun allowForDuration(minutes: Int) {
        val durationMillis = minutes * 60 * 1000L
        globalAllowanceExpiry = System.currentTimeMillis() + durationMillis
        lastAllowedMinutes = minutes

        removeBlockingOverlay()

        pendingReblockRunnable?.let { handler.removeCallbacks(it) }
        pendingReblockRunnable = Runnable {
            globalAllowanceExpiry = 0L
            if (prefs.getBoolean("focus_mode", false)) {
                showBlockingOverlay("timeout_session")
            }
            pendingReblockRunnable = null
        }
        handler.postDelayed(pendingReblockRunnable!!, durationMillis)
    }

    private fun startFrictionFlow() {
        val tvQuestion = blockingView?.findViewById<TextView>(R.id.tvAwarenessQuestion)
        val btnAdd5 = blockingView?.findViewById<Button>(R.id.btnAdd5min)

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
        awarenessText?.text = "$minutesCompleted minutes are up.\n\nWas that enough?"
        promptSection.visibility = View.GONE
        timerSection.visibility = View.GONE
        finishedSection.visibility = View.VISIBLE
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(routinePollRunnable)
        pendingReblockRunnable?.let { handler.removeCallbacks(it) }
        removeBlockingOverlay()
    }

    companion object {
        private const val ROUTINE_POLL_INTERVAL_MS = 30_000L
    }
}