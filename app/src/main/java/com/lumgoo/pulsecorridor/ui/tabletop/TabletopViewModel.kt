package com.lumgoo.pulsecorridor.ui.tabletop

import androidx.lifecycle.ViewModel
import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.reduce
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class TabletopViewModel : ViewModel() {
    private val _hazard = MutableStateFlow<HazardState>(HazardState.InTray)
    val hazard: StateFlow<HazardState> = _hazard.asStateFlow()

    fun onEvent(event: HazardEvent) = _hazard.update { it.reduce(event) }
}
