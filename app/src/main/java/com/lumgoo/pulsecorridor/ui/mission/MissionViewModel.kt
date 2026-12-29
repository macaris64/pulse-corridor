package com.lumgoo.pulsecorridor.ui.mission

import androidx.lifecycle.ViewModel
import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import com.lumgoo.pulsecorridor.domain.TokenKind
import com.lumgoo.pulsecorridor.domain.mission.Hazard
import com.lumgoo.pulsecorridor.domain.mission.MissionEvent
import com.lumgoo.pulsecorridor.domain.mission.MissionModel
import com.lumgoo.pulsecorridor.domain.mission.MissionStore
import com.lumgoo.pulsecorridor.domain.mission.RouteAdvisor
import com.lumgoo.pulsecorridor.domain.reduce
import com.lumgoo.pulsecorridor.domain.route.length
import com.lumgoo.pulsecorridor.domain.route.pointAlong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/** A ready-made command; these need no AI. */
data class Preset(val label: String, val originId: String, val destinationId: String)

val PRESETS = listOf(
    Preset("Deliver organ to City Hospital", "donor_center", "city_hospital"),
    Preset("Return run to Donor Center", "city_hospital", "donor_center"),
)

private const val ZONE_ID = "zone"
private const val GPS_ID = "gps"
private const val DRAINED_BATTERY = 25f

private val trayTokens = TokenKind.entries.associateWith { it.inTray }

class MissionViewModel : ViewModel() {
    val advisor = RouteAdvisor()
    private val store = MissionStore(advisor)
    val mission: StateFlow<MissionModel> = store.state

    private val _tokens = MutableStateFlow<Map<TokenKind, HazardState>>(trayTokens)
    val tokens: StateFlow<Map<TokenKind, HazardState>> = _tokens.asStateFlow()

    fun token(kind: TokenKind): HazardState = _tokens.value.getValue(kind)

    private fun setToken(kind: TokenKind, state: HazardState) = _tokens.update { it + (kind to state) }

    /** A drained battery cannot be undone, so its token stays put until reset. */
    fun canDrag(kind: TokenKind): Boolean =
        kind != TokenKind.BATTERY || token(kind) !is HazardState.Placed

    fun send(preset: Preset) {
        val missionId = mission.value.missionId
        store.dispatch(MissionEvent.SubmitCommand(preset.label))
        store.dispatch(MissionEvent.CommandParsed(missionId, preset.originId, preset.destinationId))
    }

    /** Hazards take effect when the token is released. */
    fun drag(kind: TokenKind, event: HazardEvent) {
        if (!canDrag(kind)) return
        val next = token(kind).reduce(event, kind)
        setToken(kind, next)
        if (event == HazardEvent.DragEnded) apply(kind, next)
    }

    private fun apply(kind: TokenKind, state: HazardState) {
        val placed = state is HazardState.Placed
        when (kind) {
            TokenKind.ZONE -> store.dispatch(
                if (placed) {
                    MissionEvent.AddHazard(Hazard.NoFlyZone(ZONE_ID, state.position))
                } else {
                    MissionEvent.RemoveHazard(ZONE_ID)
                },
            )
            TokenKind.GPS -> store.dispatch(
                if (placed) {
                    MissionEvent.AddHazard(Hazard.GpsInterference(GPS_ID))
                } else {
                    MissionEvent.RemoveHazard(GPS_ID)
                },
            )
            TokenKind.BATTERY -> if (placed) store.dispatch(MissionEvent.DrainBattery(DRAINED_BATTERY))
        }
    }

    private fun place(kind: TokenKind, at: Point) {
        if (!canDrag(kind)) return
        val state = HazardState.Placed(at)
        setToken(kind, state)
        apply(kind, state)
    }

    private fun remove(kind: TokenKind) {
        setToken(kind, kind.inTray)
        apply(kind, kind.inTray)
    }

    // Button fallbacks for every hazard.

    fun placeZoneOnRoute() {
        val model = mission.value
        val ahead = if (model.phase.isAirborne) {
            listOf(model.position) + model.remaining
        } else {
            listOf(Tabletop.padStart, Tabletop.padEnd)
        }
        val middle = ahead.pointAlong(0.5f) ?: return
        place(TokenKind.ZONE, middle.copy(y = 0f))
    }

    fun removeZone() = remove(TokenKind.ZONE)

    fun toggleGps() {
        if (token(TokenKind.GPS) is HazardState.Placed) {
            remove(TokenKind.GPS)
        } else {
            place(TokenKind.GPS, Point(0.45f, 0f, 0.3f))
        }
    }

    fun drainBattery() = place(TokenKind.BATTERY, Point(0.45f, 0f, 0.15f))

    fun approve(optionId: String) {
        val model = mission.value
        store.dispatch(MissionEvent.Approve(model.missionId, model.revision, optionId))
    }

    fun reject() {
        val model = mission.value
        store.dispatch(MissionEvent.Reject(model.missionId, model.revision))
    }

    fun tick(millis: Long) = store.dispatch(MissionEvent.Tick(millis))

    fun reset() {
        store.dispatch(MissionEvent.Reset)
        _tokens.value = trayTokens
    }

    fun padName(id: String?): String = when (id) {
        "donor_center" -> "Donor Center"
        "city_hospital" -> "City Hospital"
        "spare_north" -> "North spare pad"
        "spare_south" -> "South spare pad"
        else -> "a clear point"
    }

    fun etaSeconds(model: MissionModel): Int =
        ((listOf(model.position) + model.remaining).length() / advisor.config.speed).roundToInt()
}
