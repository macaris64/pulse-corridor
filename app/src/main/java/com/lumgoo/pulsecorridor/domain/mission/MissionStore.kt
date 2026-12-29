package com.lumgoo.pulsecorridor.domain.mission

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the mission as a StateFlow. Route options are computed here because planning is local and
 * fast; all other effects go to [onEffect]. Call from one thread (the main thread in the app).
 */
class MissionStore(
    private val advisor: RouteAdvisor = RouteAdvisor(),
    private val onEffect: (MissionEffect) -> Unit = {},
) {
    private val reducer = MissionReducer(advisor)
    private val _state = MutableStateFlow(MissionModel())
    val state: StateFlow<MissionModel> = _state.asStateFlow()

    fun dispatch(event: MissionEvent) {
        val transition = reducer.reduce(_state.value, event)
        _state.value = transition.model
        transition.effects.forEach { effect ->
            if (effect is MissionEffect.ComputeOptions) {
                val options = advisor.options(_state.value)
                dispatch(MissionEvent.OptionsReady(effect.missionId, effect.revision, options))
            } else {
                onEffect(effect)
            }
        }
    }
}
