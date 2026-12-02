package com.screencompanions.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.screencompanions.app.data.CompanionPreferences
import com.screencompanions.app.engine.CompanionStageView
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.scanner.HomeIconScanner
import com.screencompanions.app.state.CompanionRuntimeBus
import com.screencompanions.app.visibility.VisibilityGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CompanionAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var stageView: CompanionStageView? = null
    private var visibilityGuard: VisibilityGuard? = null
    private var homeIconScanner: HomeIconScanner? = null
    private var serviceScope: CoroutineScope? = null

    private var currentBottomInsetPx: Int = 0

    override fun onServiceConnected() {
        super.onServiceConnected()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val scanner = HomeIconScanner(this).also { it.refreshDefaultLauncher() }
        homeIconScanner = scanner

        val stage = CompanionStageView(this)
        stageView = stage

        val guard = VisibilityGuard(this) { newState ->
            stage.onVisibilityChanged(newState)
        }
        visibilityGuard = guard

        attachTrustedPassthroughOverlay(stage)
        refreshScreenMetrics()
        guard.start()

        val prefs = CompanionPreferences(applicationContext)
        scope.launch {
            prefs.settingsFlow.collectLatest { settings ->
                CompanionRuntimeBus.syncPreferences(
                    manualPaused = settings.manualPaused,
                    quietPackages = settings.quietPackages,
                    enabledCharacterIds = settings.enabledCharacterIds,
                    characterScale = settings.characterScale,
                    activityEnergy = settings.activityEnergy,
                    biplaneIntervalMinutes = settings.biplaneIntervalMinutes
                )
                guard.reevaluate()
            }
        }

        scope.launch {
            CompanionRuntimeBus.manualPaused.collectLatest {
                guard.reevaluate()
            }
        }

        CompanionRuntimeBus.setServiceConnected(true)
        dispatchCurrentWindowSnapshot(null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        dispatchCurrentWindowSnapshot(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        homeIconScanner?.refreshDefaultLauncher()
        refreshScreenMetrics()
        dispatchCurrentWindowSnapshot(null)
    }

    override fun onInterrupt() {
        // Passthrough visual overlay emits no spoken feedback to interrupt
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownOverlayAndComponents()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownOverlayAndComponents()
        super.onDestroy()
    }

    private fun attachTrustedPassthroughOverlay(stage: CompanionStageView) {
        val wm = windowManager ?: return

        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = cutoutMode
            title = "ScreenCompanionsStage"
        }

        ViewCompat.setOnApplyWindowInsetsListener(stage) { _, insets ->
            val statusVisible = insets.isVisible(WindowInsetsCompat.Type.statusBars())
            val navBarBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            if (currentBottomInsetPx != navBarBottom) {
                currentBottomInsetPx = navBarBottom
                refreshScreenMetrics()
            }
            visibilityGuard?.onInsetsStatusBarVisibilityChanged(statusVisible)
            insets
        }

        runCatching { wm.addView(stage, params) }
    }

    private fun refreshScreenMetrics() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density

        val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }

        val metrics = ScreenMetrics(
            widthPx = widthPx,
            heightPx = heightPx,
            bottomInsetPx = currentBottomInsetPx,
            density = density
        )
        CompanionRuntimeBus.updateScreenMetrics(metrics)
        stageView?.updateScreenMetrics(metrics)
    }

    private fun dispatchCurrentWindowSnapshot(event: AccessibilityEvent?) {
        val scanner = homeIconScanner ?: return
        val guard = visibilityGuard ?: return

        val interactiveWindows = runCatching { windows.orEmpty() }.getOrDefault(emptyList())
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()

        val topAppPkg = interactiveWindows
            .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.root?.packageName?.toString()

        val candidatePkg = topAppPkg
            ?: activeRoot?.packageName?.toString()
            ?: event?.packageName?.toString()
            ?: CompanionRuntimeBus.activePackage.value

        val resolvedPkg = if (candidatePkg in IGNORED_TRANSIENT_PACKAGES) {
            CompanionRuntimeBus.activePackage.value
        } else {
            candidatePkg
        }

        if (resolvedPkg.isNotEmpty()) {
            CompanionRuntimeBus.updateActivePackage(resolvedPkg)
        }

        val isHome = scanner.isLauncherPackage(resolvedPkg)
        if (isHome) {
            scanner.onHomeWindowEvent(activeRoot, interactiveWindows)
        } else {
            scanner.clearElevatedLedges()
        }

        val metrics = CompanionRuntimeBus.screenMetrics.value
        guard.onWindowContextUpdated(
            foregroundPackage = resolvedPkg,
            isHomeLauncher = isHome,
            interactiveWindows = interactiveWindows,
            rootNode = activeRoot,
            screenWidth = metrics.widthPx,
            screenHeight = metrics.heightPx
        )
    }

    private fun teardownOverlayAndComponents() {
        CompanionRuntimeBus.setServiceConnected(false)
        CompanionRuntimeBus.updateVisibilityState(VisibilityState.PAUSED_LOCKED)

        serviceScope?.cancel()
        serviceScope = null

        visibilityGuard?.stop()
        visibilityGuard = null

        homeIconScanner?.destroy()
        homeIconScanner = null

        stageView?.let { view ->
            view.destroy()
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        stageView = null
        windowManager = null
    }

    companion object {
        private val IGNORED_TRANSIENT_PACKAGES = setOf(
            "com.android.systemui",
            "com.samsung.android.honeyboard",
            "com.google.android.inputmethod.latin"
        )
    }
}
