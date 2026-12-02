package com.screencompanions.app.ui

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.screencompanions.app.data.CompanionPreferences
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class QuickPauseTileService : TileService() {

    private var listeningScope: CoroutineScope? = null
    private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        val prefs = CompanionPreferences(applicationContext)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        listeningScope = scope

        scope.launch {
            combine(
                CompanionRuntimeBus.serviceConnected,
                prefs.settingsFlow
            ) { connected, settings ->
                connected to settings.manualPaused
            }.collect { (connected, paused) ->
                renderTileState(connected = connected, paused = paused)
            }
        }
    }

    override fun onStopListening() {
        listeningScope?.cancel()
        listeningScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val connected = CompanionRuntimeBus.serviceConnected.value
        if (!connected) {
            openHangarSetup()
            return
        }

        val nextPaused = !CompanionRuntimeBus.manualPaused.value
        CompanionRuntimeBus.setManualPaused(nextPaused)
        renderTileState(connected = true, paused = nextPaused)

        val prefs = CompanionPreferences(applicationContext)
        writeScope.launch {
            prefs.setManualPaused(nextPaused)
        }
    }

    override fun onDestroy() {
        listeningScope?.cancel()
        writeScope.cancel()
        super.onDestroy()
    }

    private fun renderTileState(connected: Boolean, paused: Boolean) {
        val tile = qsTile ?: return
        tile.label = "Screen Buddies"

        when {
            !connected -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Tap to set up"
            }
            paused -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Paused"
            }
            else -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Active"
            }
        }
        tile.updateTile()
    }

    private fun openHangarSetup() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
