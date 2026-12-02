package com.screencompanions.app.scanner

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs

class HomeIconScanner(
    private val service: AccessibilityService
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val knownLauncherPackages = LinkedHashSet<String>()

    private var defaultLauncherPackage: String = ""
    private var lastScanUptimeMs: Long = 0L
    private var trailingScanScheduled: Boolean = false
    private var lastPublishedLedges: List<PlatformLedge> = emptyList()

    private val trailingScanRunnable = Runnable {
        trailingScanScheduled = false
        val freshWindows = runCatching { service.windows.orEmpty() }.getOrDefault(emptyList())
        val freshRoot = runCatching { service.rootInActiveWindow }.getOrNull()
        performScan(freshRoot, freshWindows)
    }

    fun refreshDefaultLauncher() {
        val pm = service.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

        knownLauncherPackages.clear()

        val resolvedDefault = resolveDefaultHomeActivity(pm, homeIntent)
            ?.activityInfo
            ?.packageName
            ?.takeIf { it !in SYSTEM_RESOLVER_PACKAGES }
            .orEmpty()

        val allHomeResolves = queryAllHomeActivities(pm, homeIntent)
        for (info in allHomeResolves) {
            val pkg = info.activityInfo?.packageName.orEmpty()
            if (pkg.isNotEmpty() && pkg !in SYSTEM_RESOLVER_PACKAGES) {
                knownLauncherPackages.add(pkg)
            }
        }

        defaultLauncherPackage = when {
            resolvedDefault.isNotEmpty() -> {
                knownLauncherPackages.add(resolvedDefault)
                resolvedDefault
            }
            knownLauncherPackages.isNotEmpty() -> knownLauncherPackages.first()
            else -> ""
        }

        CompanionRuntimeBus.updateDetectedHomePackage(defaultLauncherPackage)
    }

    fun isLauncherPackage(packageName: String): Boolean {
        if (packageName.isEmpty()) return false
        if (knownLauncherPackages.isEmpty()) {
            refreshDefaultLauncher()
        }
        return packageName == defaultLauncherPackage || packageName in knownLauncherPackages
    }

    fun onHomeWindowEvent(
        activeRoot: AccessibilityNodeInfo?,
        interactiveWindows: List<AccessibilityWindowInfo>
    ) {
        val now = SystemClock.uptimeMillis()
        val elapsed = now - lastScanUptimeMs

        if (elapsed >= LEADING_IMMEDIATE_THRESHOLD_MS) {
            performScan(activeRoot, interactiveWindows)
        }

        if (!trailingScanScheduled) {
            trailingScanScheduled = true
            mainHandler.postDelayed(trailingScanRunnable, SWIPE_SETTLE_DEBOUNCE_MS)
        }
    }

    fun clearElevatedLedges() {
        mainHandler.removeCallbacks(trailingScanRunnable)
        trailingScanScheduled = false
        if (lastPublishedLedges.isNotEmpty()) {
            lastPublishedLedges = emptyList()
            CompanionRuntimeBus.updateDetectedLedges(emptyList())
        }
    }

    fun destroy() {
        clearElevatedLedges()
    }

    private fun performScan(
        fallbackRoot: AccessibilityNodeInfo?,
        interactiveWindows: List<AccessibilityWindowInfo>
    ) {
        lastScanUptimeMs = SystemClock.uptimeMillis()
        val metrics = CompanionRuntimeBus.screenMetrics.value

        if (isSystemShadeExpanded(interactiveWindows, metrics.heightPx)) {
            if (lastPublishedLedges.isNotEmpty()) {
                lastPublishedLedges = emptyList()
                CompanionRuntimeBus.updateDetectedLedges(emptyList())
            }
            return
        }

        val launcherRoot = findLauncherWindowRoot(interactiveWindows)
            ?: fallbackRoot?.takeIf { isLauncherPackage(it.packageName?.toString().orEmpty()) }

        if (launcherRoot == null) {
            return
        }

        val extracted = ShortcutGeometryExtractor.extractLedges(
            root = launcherRoot,
            metrics = metrics
        )

        if (!areLedgeListsEquivalent(lastPublishedLedges, extracted)) {
            lastPublishedLedges = extracted
            CompanionRuntimeBus.updateDetectedLedges(extracted)
        }
    }

    private fun findLauncherWindowRoot(
        windows: List<AccessibilityWindowInfo>
    ): AccessibilityNodeInfo? {
        for (window in windows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = window.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            return if (isLauncherPackage(pkg)) root else null
        }
        return null
    }

    private fun isSystemShadeExpanded(
        windows: List<AccessibilityWindowInfo>,
        screenHeightPx: Int
    ): Boolean {
        if (windows.isEmpty() || screenHeightPx <= 0) return false
        val rect = Rect()
        val shadeThresholdPx = (screenHeightPx * 0.45f).toInt()

        for (window in windows) {
            if (window.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                val pkg = window.root?.packageName?.toString().orEmpty()
                if (pkg == "com.android.systemui") {
                    window.getBoundsInScreen(rect)
                    if (rect.height() >= shadeThresholdPx) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun areLedgeListsEquivalent(
        oldList: List<PlatformLedge>,
        newList: List<PlatformLedge>
    ): Boolean {
        if (oldList.size != newList.size) return false
        for (i in oldList.indices) {
            val a = oldList[i]
            val b = newList[i]
            if (a.id != b.id) return false
            if (abs(a.bounds.left - b.bounds.left) > JITTER_TOLERANCE_PX) return false
            if (abs(a.bounds.top - b.bounds.top) > JITTER_TOLERANCE_PX) return false
            if (abs(a.bounds.right - b.bounds.right) > JITTER_TOLERANCE_PX) return false
        }
        return true
    }

    private fun resolveDefaultHomeActivity(pm: PackageManager, intent: Intent): ResolveInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
    }

    private fun queryAllHomeActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
    }

    companion object {
        private const val LEADING_IMMEDIATE_THRESHOLD_MS = 180L
        private const val SWIPE_SETTLE_DEBOUNCE_MS = 120L
        private const val JITTER_TOLERANCE_PX = 3f

        private val SYSTEM_RESOLVER_PACKAGES = setOf(
            "android",
            "com.android.settings"
        )
    }
}
