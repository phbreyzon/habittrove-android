package dev.mrf.habittrove.service

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import dev.mrf.habittrove.HabitTroveApp
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.blockingRewardFor
import dev.mrf.habittrove.data.model.isAppBlocked
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class AppBlockerService : AccessibilityService() {
    private companion object {
        const val FOREGROUND_WATCHDOG_MS = 600L
        const val KICK_SUPPRESS_TIMEOUT_MS = 800L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val overlay by lazy { AppBlockOverlayManager(this) }

    private var state = AppState()
    private var lastForegroundPackage: String? = null

    // Package we just sent home. Events from it are ignored only while the
    // close transition is still in progress. As soon as another window (the
    // launcher or another app) takes over, blocking is re-armed so reopening
    // the blocked app immediately is caught again. The timeout covers
    // launchers that fail to emit a usable window event.
    private var kickedPackage: String? = null
    private var kickedAt = 0L

    private var homePackages: Set<String> = emptySet()
    private var inputMethodPackages: Set<String> = emptySet()
    private var lastPolicyRefresh = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        refreshPolicyCache()
        val store = (application as HabitTroveApp).store
        scope.launch {
            store.ensureLoaded()
            store.state.collect { newState ->
                state = newState
                onStateChanged()
            }
        }
        scope.launch {
            while (true) {
                delay(FOREGROUND_WATCHDOG_MS)
                checkForegroundWatchdog()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }
        val pkg = event.packageName?.toString() ?: return
        refreshPolicyCacheIfNeeded()

        if (pkg == packageName) {
            // Our own app (or the accessibility overlay) is in front. Do not hide
            // the overlay based on its own window event.
            if (!overlay.isShowing) lastForegroundPackage = pkg
            return
        }

        if (isNonBlockableWindow(pkg)) {
            // Once a launcher window is in front the kick transition is over,
            // so re-arm blocking for the next foreground app. Other system
            // windows (status/nav bars) can appear mid-transition, so they are
            // not enough on their own; the watchdog also re-arms.
            if (pkg in homePackages) kickedPackage = null
            if (overlay.isShowing) {
                // Transient windows (system UI surfaces, keyboard, the
                // launcher pausing while an app opens) arrive right after the
                // blocked app's window event. Hiding on them would tear the
                // overlay down and immediately re-show it. Only remove the
                // overlay when the home screen has really taken over.
                if (pkg in homePackages &&
                    event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    blockedAppLeftForeground()
                ) {
                    lastForegroundPackage = pkg
                    overlay.hide(animated = false)
                }
                return
            }
            lastForegroundPackage = pkg
            return
        }

        if (pkg == kickedPackage) {
            // We just sent this app home. Ignore its closing events until
            // another window takes over; the watchdog re-checks in case the
            // user reopens it before that happens.
            return
        }
        kickedPackage = null

        if (pkg == lastForegroundPackage) {
            if (state.settings.appBlockingEnabled && state.isAppBlocked(pkg)) {
                showBlockOverlay(pkg)
            }
            return
        }

        lastForegroundPackage = pkg
        evaluateForeground(pkg)
    }

    private fun onStateChanged() {
        if (!state.settings.appBlockingEnabled) {
            kickedPackage = null
            if (overlay.isShowing) overlay.hide(animated = false)
            return
        }
        val pkg = lastForegroundPackage ?: return
        if (pkg == packageName || isNonBlockableWindow(pkg)) {
            if (overlay.isShowing) overlay.hide(animated = false)
            return
        }
        if (state.isAppBlocked(pkg)) {
            if (!overlay.isShowing) showBlockOverlay(pkg)
        } else if (overlay.isShowing) {
            overlay.hide(animated = false)
        }
    }

    private fun evaluateForeground(packageName: String) {
        if (!state.settings.appBlockingEnabled) {
            kickedPackage = null
            if (overlay.isShowing) overlay.hide(animated = false)
            return
        }
        if (state.isAppBlocked(packageName)) {
            showBlockOverlay(packageName)
        } else if (overlay.isShowing) {
            overlay.hide(animated = false)
        }
    }

    private fun showBlockOverlay(packageName: String) {
        if (overlay.isShowing) {
            if (overlay.currentPackage == packageName) return
            overlay.hide(animated = false)
        }
        val reward = state.blockingRewardFor(packageName) ?: return
        val customCosts = reward.customCoinCosts.mapNotNull { cost ->
            val coin = state.customCoins.find { it.id == cost.coinId } ?: return@mapNotNull null
            BlockedCustomCost(icon = coin.icon, amount = cost.amount)
        }
        val info = BlockedAppInfo(
            packageName = packageName,
            appName = appLabel(packageName),
            rewardName = reward.name,
            coinCost = reward.coinCost,
            customCosts = customCosts,
            darkTheme = isNightMode(),
            dynamicColor = state.settings.dynamicColor,
        )
        overlay.show(info) { closeBlockedApp(packageName) }
    }

    private fun closeBlockedApp(packageName: String) {
        kickedPackage = packageName
        kickedAt = System.currentTimeMillis()
        overlay.hide(animated = false)
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    /**
     * Safety net for missed accessibility events. Events are the primary
     * signal, but if the user reopens a blocked app during the brief window
     * where the launcher event has not been delivered yet, or an app fails to
     * emit a window state change, this makes sure the blocker still comes back.
     */
    private fun checkForegroundWatchdog() {
        if (!state.settings.appBlockingEnabled) {
            kickedPackage = null
            if (overlay.isShowing) overlay.hide(animated = false)
            return
        }

        if (kickedPackage != null &&
            System.currentTimeMillis() - kickedAt > KICK_SUPPRESS_TIMEOUT_MS
        ) {
            kickedPackage = null
        }

        if (overlay.isShowing) return

        val pkg = currentForegroundPackage() ?: return
        if (pkg == packageName || isNonBlockableWindow(pkg)) {
            kickedPackage = null
            return
        }
        if (pkg == kickedPackage) {
            lastForegroundPackage = pkg
            return
        }

        kickedPackage = null
        lastForegroundPackage = pkg
        if (state.isAppBlocked(pkg)) showBlockOverlay(pkg)
    }

    private fun currentForegroundPackage(): String? = runCatching {
        rootInActiveWindow?.packageName?.toString()
    }.getOrNull()

    /**
     * True when the blocked app has visibly left the foreground, so a home
     * screen window really took over and the overlay may be removed. Used to
     * ignore transient launcher/system window events that would otherwise
     * destroy and immediately re-show the overlay (double-spawn flicker).
     */
    private fun blockedAppLeftForeground(): Boolean {
        val active = currentForegroundPackage() ?: return true
        if (active == lastForegroundPackage) return false // blocked app still in front
        if (active == packageName) return false // our overlay window: ambiguous, keep it
        return true
    }

    private fun appLabel(packageName: String): String = runCatching {
        val pm = packageManager
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun isNonBlockableWindow(packageName: String): Boolean {
        if (packageName == this.packageName) return true
        if (AppBlockingPolicy.isCriticalPackage(packageName)) return true
        if (packageName in homePackages) return true
        if (packageName in inputMethodPackages) return true
        return false
    }

    private fun refreshPolicyCacheIfNeeded() {
        val now = System.currentTimeMillis()
        if (now - lastPolicyRefresh > 10_000L) refreshPolicyCache()
    }

    private fun refreshPolicyCache() {
        lastPolicyRefresh = System.currentTimeMillis()
        homePackages = AppBlockingPolicy.homePackages(this)
        inputMethodPackages = AppBlockingPolicy.inputMethodPackages(this)
    }

    override fun onInterrupt() {
        overlay.hide(animated = false)
    }

    override fun onDestroy() {
        overlay.destroy()
        scope.cancel()
        super.onDestroy()
    }
}
