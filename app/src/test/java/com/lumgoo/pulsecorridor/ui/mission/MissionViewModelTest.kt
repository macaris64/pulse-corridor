package com.lumgoo.pulsecorridor.ui.mission

import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.TokenKind
import com.lumgoo.pulsecorridor.domain.mission.Cause
import com.lumgoo.pulsecorridor.domain.mission.Phase
import com.lumgoo.pulsecorridor.domain.route.dashes
import com.lumgoo.pulsecorridor.domain.route.distanceTo
import com.lumgoo.pulsecorridor.domain.route.pointAlong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionViewModelTest {
    private val viewModel = MissionViewModel()

    private fun phase() = viewModel.mission.value.phase

    private fun takeOff() {
        viewModel.send(PRESETS.first())
        repeat(40) { viewModel.tick(100) }
    }

    private fun drop(kind: TokenKind, at: Point) {
        val from = viewModel.token(kind).position
        viewModel.drag(kind, HazardEvent.DragStarted)
        viewModel.drag(kind, HazardEvent.Dragged(at.x - from.x, 0f, at.z - from.z))
        viewModel.drag(kind, HazardEvent.DragEnded)
    }

    @Test
    fun presetTakesOffAndFlyingFinishesTheDelivery() {
        takeOff()
        assertEquals(Phase.EnRoute, phase())
        repeat(600) { viewModel.tick(100) }
        assertEquals(Phase.Arrived("city_hospital"), phase())
    }

    @Test
    fun zoneTakesEffectOnReleaseOnly() {
        takeOff()
        viewModel.drag(TokenKind.ZONE, HazardEvent.DragStarted)
        val from = TokenKind.ZONE.tray
        viewModel.drag(TokenKind.ZONE, HazardEvent.Dragged(-from.x, 0f, -0.03f - from.z))
        assertEquals(Phase.EnRoute, phase())
        viewModel.drag(TokenKind.ZONE, HazardEvent.DragEnded)
        assertTrue(phase() is Phase.AwaitingApproval)
    }

    @Test
    fun draggingTheZoneBackToTheTrayResumes() {
        takeOff()
        drop(TokenKind.ZONE, Point(0f, 0f, -0.03f))
        drop(TokenKind.ZONE, TokenKind.ZONE.tray)
        assertEquals(Phase.EnRoute, phase())
    }

    @Test
    fun buttonPlacesTheZoneOnTheRouteAheadAndApprovalFliesOn() {
        takeOff()
        viewModel.placeZoneOnRoute()
        val options = (phase() as Phase.AwaitingApproval).options
        viewModel.approve(options.first().id)
        assertEquals(Phase.EnRoute, phase())
    }

    @Test
    fun rejectStartsAnEmergencyLanding() {
        takeOff()
        viewModel.placeZoneOnRoute()
        viewModel.reject()
        assertEquals(Cause.REJECTED, (phase() as Phase.EmergencyLanding).cause)
    }

    @Test
    fun gpsButtonTogglesInterference() {
        takeOff()
        viewModel.toggleGps()
        assertEquals(Phase.Holding(Cause.GPS_INTERFERENCE), phase())
        viewModel.toggleGps()
        assertEquals(Phase.EnRoute, phase())
    }

    @Test
    fun drainedBatteryTokenStaysUntilReset() {
        takeOff()
        viewModel.drainBattery()
        assertFalse(viewModel.canDrag(TokenKind.BATTERY))
        viewModel.reset()
        assertEquals(Phase.Idle, phase())
        assertEquals(100f, viewModel.mission.value.battery, 0f)
        assertTrue(viewModel.tokens.value.values.all { it is HazardState.InTray })
    }

    @Test
    fun polylineHelpers() {
        val line = listOf(Point(0f, 0f, 0f), Point(0.1f, 0f, 0f), Point(0.1f, 0f, 0.1f))
        assertEquals(0f, line.pointAlong(0.5f)!!.distanceTo(line[1]), 1e-5f)
        val dashes = line.dashes(dash = 0.03f, gap = 0.02f)
        assertEquals(4, dashes.size)
        assertTrue(dashes.all { (a, b) -> a.distanceTo(b) <= 0.0301f })
    }
}
