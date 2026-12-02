package com.screencompanions.app.state

import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.VisibilityState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object CompanionRuntimeBus {

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _manualPaused = MutableStateFlow(false)
    val manualPaused: StateFlow<Boolean> = _manualPaused.asStateFlow()

    private val _visibilityState = MutableStateFlow(VisibilityState.PAUSED_LOCKED)
    val visibilityState: StateFlow<VisibilityState> = _visibilityState.asStateFlow()

    private val _screenMetrics = MutableStateFlow(ScreenMetrics())
    val screenMetrics: StateFlow<ScreenMetrics> = _screenMetrics.asStateFlow()

    private val _activePackage = MutableStateFlow("")
    val activePackage: StateFlow<String> = _activePackage.asStateFlow()

    private val _detectedHomePackage = MutableStateFlow("")
    val detectedHomePackage: StateFlow<String> = _detectedHomePackage.asStateFlow()

    private val _detectedLedges = MutableStateFlow<List<PlatformLedge>>(emptyList())
    val detectedLedges: StateFlow<List<PlatformLedge>> = _detectedLedges.asStateFlow()

    private val _quietPackages = MutableStateFlow<Set<String>>(emptySet())
    val quietPackages: StateFlow<Set<String>> = _quietPackages.asStateFlow()

    private val _enabledCharacterIds = MutableStateFlow(setOf("ace_aviator"))
    val enabledCharacterIds: StateFlow<Set<String>> = _enabledCharacterIds.asStateFlow()

    private val _characterScale = MutableStateFlow(1.0f)
    val characterScale: StateFlow<Float> = _characterScale.asStateFlow()

    private val _activityEnergy = MutableStateFlow(1.0f)
    val activityEnergy: StateFlow<Float> = _activityEnergy.asStateFlow()

    private val _biplaneIntervalMinutes = MutableStateFlow(10)
    val biplaneIntervalMinutes: StateFlow<Int> = _biplaneIntervalMinutes.asStateFlow()

    private val _commands = MutableSharedFlow<StageCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<StageCommand> = _commands.asSharedFlow()

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun setManualPaused(paused: Boolean) {
        _manualPaused.value = paused
    }

    fun updateVisibilityState(state: VisibilityState) {
        _visibilityState.value = state
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        _screenMetrics.value = metrics
    }

    fun updateActivePackage(pkg: String) {
        _activePackage.value = pkg
    }

    fun updateDetectedHomePackage(pkg: String) {
        _detectedHomePackage.value = pkg
    }

    fun updateDetectedLedges(ledges: List<PlatformLedge>) {
        _detectedLedges.value = ledges
    }

    fun syncPreferences(
        manualPaused: Boolean,
        quietPackages: Set<String>,
        enabledCharacterIds: Set<String>,
        characterScale: Float,
        activityEnergy: Float,
        biplaneIntervalMinutes: Int
    ) {
        _manualPaused.value = manualPaused
        _quietPackages.value = quietPackages
        _enabledCharacterIds.value = enabledCharacterIds
        _characterScale.value = characterScale.coerceIn(0.75f, 2.0f)
        _activityEnergy.value = activityEnergy.coerceIn(0.5f, 2.0f)
        _biplaneIntervalMinutes.value = biplaneIntervalMinutes.coerceIn(2, 60)
    }

    fun sendCommand(command: StageCommand) {
        _commands.tryEmit(command)
    }
}
