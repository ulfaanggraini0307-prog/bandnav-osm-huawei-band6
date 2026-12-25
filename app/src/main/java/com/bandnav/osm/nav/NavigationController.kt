package com.bandnav.osm.nav

import com.bandnav.osm.data.model.BandNotificationPayload
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.NavUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NavigationController {
    val engine = NavigationEngine()
    var pendingRoute: NavRoute? = null

    private val _navState = MutableStateFlow(NavUiState())
    val navState: StateFlow<NavUiState> = _navState.asStateFlow()

    fun updateState(newState: NavUiState) {
        _navState.value = newState
    }

    fun togglePause() {
        val current = _navState.value
        _navState.value = current.copy(isPaused = !current.isPaused)
    }

    fun setSimulationSpeed(speed: Float) {
        val current = _navState.value
        _navState.value = current.copy(simulationSpeed = speed.coerceIn(1f, 15f))
    }

    fun recordTestPayload(payload: BandNotificationPayload) {
        val current = _navState.value
        _navState.value = current.copy(
            lastBandPayload = payload,
            alertsSentCount = current.alertsSentCount + 1,
        )
    }
}
