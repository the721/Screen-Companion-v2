package com.screencompanions.app.visibility

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus

class VisibilityGuard(
    private val context: Context,
    private val onStateChanged: (VisibilityState) -> Unit
) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val keyguardManager = context.getSystemService(KeyguardManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var isScreenInteractive: Boolean = true
    private var isDeviceLocked: Boolean = false
    private var isImmersiveFullscreen: Boolean = false
    private var insetsShowStatusBar: Boolean = true
    private var windowsShowStatusBar: Boolean = true

    private var hasMovieAudioStream: Boolean = false
    private var hasGeneralMediaAudioStream: Boolean = false
    private var hasVisibleVideoContainer: Boolean = false

    private var activePackage: String = ""
    private var isOnHomeLauncher: Boolean = false
    private var lastVideoTreeScanMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    evaluateAndPublish()
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    refreshLockAndScreenState()
                    evaluateAndPublish()
                }
            }
        }
    }

    private val audioPlaybackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            updateAudioSignals(configs.orEmpty())
            evaluateAndPublish()
        }
    }

    fun start() {
        refreshLockAndScreenState()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            context,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        audioManager?.let { am ->
            updateAudioSignals(am.activePlaybackConfigurations)
            am.registerAudioPlaybackCallback(audioPlaybackCallback, mainHandler)
        }

        evaluateAndPublish()
    }

    fun stop() {
        runCatching { context.unregisterReceiver(screenReceiver) }
        runCatching { audioManager?.unregisterAudioPlaybackCallback(audioPlaybackCallback) }
        mainHandler.removeCallbacksAndMessages(null)
    }

    fun onInsetsStatusBarVisibilityChanged(statusBarVisible: Boolean) {
        if (insetsShowStatusBar != statusBarVisible) {
            insetsShowStatusBar = statusBarVisible
            recomputeFullscreenFlag()
            evaluateAndPublish()
        }
    }

    fun onWindowContextUpdated(
        foregroundPackage: String,
        isHomeLauncher: Boolean,
        interactiveWindows: List<AccessibilityWindowInfo>,
        rootNode: AccessibilityNodeInfo?,
        screenWidth: Int,
        screenHeight: Int
    ) {
        refreshLockAndScreenState()

        val pkgChanged = activePackage != foregroundPackage
        activePackage = foregroundPackage
        isOnHomeLauncher = isHomeLauncher

        windowsShowStatusBar = detectSystemTopBarWindow(
            windows = interactiveWindows,
            screenWidth = screenWidth,
            screenHeight = screenHeight
        )
        recomputeFullscreenFlag()

        if (isHomeLauncher) {
            hasVisibleVideoContainer = false
        } else {
            val now = SystemClock.uptimeMillis()
            if (pkgChanged || now - lastVideoTreeScanMs >= VIDEO_SCAN_THROTTLE_MS) {
                lastVideoTreeScanMs = now
                hasVisibleVideoContainer = scanForExplicitVideoPlayerNode(
                    root = rootNode,
                    minAreaPx = (screenWidth * screenHeight * MIN_VIDEO_AREA_RATIO).toInt()
                )
            }
        }

        evaluateAndPublish()
    }

    fun reevaluate() {
        refreshLockAndScreenState()
        evaluateAndPublish()
    }

    private fun refreshLockAndScreenState() {
        isScreenInteractive = powerManager?.isInteractive ?: true
        isDeviceLocked = keyguardManager?.isKeyguardLocked ?: false
    }

    private fun recomputeFullscreenFlag() {
        isImmersiveFullscreen = !isOnHomeLauncher && (!insetsShowStatusBar || !windowsShowStatusBar)
    }

    private fun updateAudioSignals(configs: List<AudioPlaybackConfiguration>) {
        hasMovieAudioStream = configs.any { cfg ->
            cfg.audioAttributes.contentType == AudioAttributes.CONTENT_TYPE_MOVIE
        }
        hasGeneralMediaAudioStream = configs.any { cfg ->
            cfg.audioAttributes.usage == AudioAttributes.USAGE_MEDIA
        }
    }

    private fun detectSystemTopBarWindow(
        windows: List<AccessibilityWindowInfo>,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        if (windows.isEmpty()) return insetsShowStatusBar
        val rect = Rect()
        var fullScreenAppCoversTop = false
        var hasTopSystemBar = false

        for (window in windows) {
            window.getBoundsInScreen(rect)
            when (window.type) {
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    if (rect.top <= 4 && rect.width() >= screenWidth / 2 && rect.height() in 12..260) {
                        hasTopSystemBar = true
                    }
                }
                AccessibilityWindowInfo.TYPE_APPLICATION -> {
                    if (rect.top == 0 && rect.height() >= screenHeight - 4 && rect.width() >= screenWidth - 4) {
                        fullScreenAppCoversTop = true
                    }
                }
            }
        }
        return hasTopSystemBar || !fullScreenAppCoversTop
    }

    private fun scanForExplicitVideoPlayerNode(
        root: AccessibilityNodeInfo?,
        minAreaPx: Int
    ): Boolean {
        if (root == null || minAreaPx <= 0) return false
        var visited = 0
        val bounds = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int): Boolean {
            if (node == null || depth > MAX_VIDEO_SCAN_DEPTH || visited >= MAX_VIDEO_SCAN_NODES) {
                return false
            }
            visited++
            if (!node.isVisibleToUser) return false

            val cls = node.className?.toString().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty().lowercase()

            val isExplicitVideoWidget =
                cls == "android.widget.VideoView" ||
                    cls.endsWith(".PlayerView") ||
                    cls.endsWith(".StyledPlayerView") ||
                    viewId.contains("exo_subtitles") ||
                    viewId.contains("exo_content_frame") ||
                    viewId.contains("player_view") ||
                    viewId.contains("video_player")

            if (isExplicitVideoWidget) {
                node.getBoundsInScreen(bounds)
                val area = bounds.width().coerceAtLeast(0) * bounds.height().coerceAtLeast(0)
                if (area >= minAreaPx) return true
            }

            val count = node.childCount
            for (i in 0 until count) {
                if (walk(node.getChild(i), depth + 1)) return true
            }
            return false
        }

        return walk(root, 0)
    }

    private fun isPlayingVideoNow(): Boolean {
        if (hasMovieAudioStream) return true
        if (hasVisibleVideoContainer) return true
        if (hasGeneralMediaAudioStream && activePackage in KNOWN_VIDEO_FIRST_PACKAGES) return true
        return false
    }

    private fun evaluateAndPublish() {
        val nextState = when {
            !isScreenInteractive || isDeviceLocked -> VisibilityState.PAUSED_LOCKED
            CompanionRuntimeBus.manualPaused.value -> VisibilityState.PAUSED_MANUAL
            activePackage.isNotEmpty() && activePackage in CompanionRuntimeBus.quietPackages.value ->
                VisibilityState.PAUSED_QUIET_APP
            isImmersiveFullscreen -> VisibilityState.PAUSED_FULLSCREEN
            isPlayingVideoNow() -> VisibilityState.PAUSED_VIDEO
            isOnHomeLauncher -> VisibilityState.ACTIVE_HOME
            else -> VisibilityState.ACTIVE_APP
        }

        if (CompanionRuntimeBus.visibilityState.value != nextState) {
            CompanionRuntimeBus.updateVisibilityState(nextState)
            onStateChanged(nextState)
        }
    }

    companion object {
        private const val VIDEO_SCAN_THROTTLE_MS = 750L
        private const val MAX_VIDEO_SCAN_DEPTH = 10
        private const val MAX_VIDEO_SCAN_NODES = 90
        private const val MIN_VIDEO_AREA_RATIO = 0.16f

        private val KNOWN_VIDEO_FIRST_PACKAGES = setOf(
            "com.google.android.youtube",
            "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient",
            "com.disney.disneyplus",
            "com.hulu.plus",
            "com.wbd.stream",
            "tv.twitch.android.app",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "org.videolan.vlc",
            "com.mxtech.videoplayer.ad",
            "com.mxtech.videoplayer.pro",
            "com.sec.android.app.videoplayer"
        )
    }
}
