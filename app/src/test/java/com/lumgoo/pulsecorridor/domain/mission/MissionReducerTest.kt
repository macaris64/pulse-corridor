package com.lumgoo.pulsecorridor.domain.mission

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import com.lumgoo.pulsecorridor.domain.route.distanceTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One test per row of the state table, then the hazard and timer rules. */
class MissionReducerTest {
    private val advisor = RouteAdvisor()
    private val reducer = MissionReducer(advisor)

    private val midZone = Hazard.NoFlyZone("mid", Point(0f, 0f, -0.03f))
    private val destinationZone = Hazard.NoFlyZone("dest", Tabletop.padEnd)
    private val gps = Hazard.GpsInterference()

    private fun MissionModel.on(event: MissionEvent) = reducer.reduce(this, event)

    /** Applies the event and answers option requests, as MissionStore does. */
    private fun MissionModel.then(event: MissionEvent): MissionModel {
        val step = on(event)
        var model = step.model
        step.effects.filterIsInstance<MissionEffect.ComputeOptions>().forEach {
            model = model.then(MissionEvent.OptionsReady(it.missionId, it.revision, advisor.options(model)))
        }
        return model
    }

    private fun MissionModel.wait(millis: Long) = then(MissionEvent.Tick(millis))

    private fun planning() = MissionModel().then(MissionEvent.SubmitCommand("deliver"))

    private fun flying() = planning()
        .then(MissionEvent.CommandParsed(1, "donor_center", "city_hospital"))
        .wait(4_000)

    private fun awaiting() = flying().then(MissionEvent.AddHazard(midZone))

    private fun awaitingOnLowBattery() = flying().then(MissionEvent.DrainBattery(25f))

    private fun MissionModel.options() = (phase as Phase.AwaitingApproval).options

    private fun MissionModel.landingCause() = (phase as Phase.EmergencyLanding).cause

    private fun MissionModel.approve() =
        then(MissionEvent.Approve(missionId, revision, options().first().id))

    // State table

    @Test
    fun idleSubmitStartsPlanning() {
        val step = MissionModel().on(MissionEvent.SubmitCommand("deliver"))
        assertEquals(Phase.Planning(), step.model.phase)
        assertEquals(listOf(MissionEffect.Interpret(1, "deliver")), step.effects)
    }

    @Test
    fun parsedCommandTakesOff() {
        val model = flying()
        assertEquals(Phase.EnRoute, model.phase)
        assertTrue(model.position.y > 0f)
        assertTrue(model.battery < 100f)
    }

    @Test
    fun aiFailureUsesTheLocalParserOnce() {
        val step = planning().on(MissionEvent.InterpretationFailed(1))
        assertEquals(Phase.Planning(usedLocalFallback = true), step.model.phase)
        assertEquals(listOf(MissionEffect.ParseLocally(1)), step.effects)
    }

    @Test
    fun secondFailureOrUnclearCommandReturnsToIdle() {
        val failed = planning()
            .then(MissionEvent.InterpretationFailed(1))
            .then(MissionEvent.InterpretationFailed(1))
        assertEquals(Phase.Idle, failed.phase)
        assertTrue(failed.notice != null)

        val unclear = planning().then(MissionEvent.CommandUnclear(1, "Which hospital?"))
        assertEquals(Phase.Idle, unclear.phase)
        assertEquals("Which hospital?", unclear.notice)
    }

    @Test
    fun noRouteReturnsToIdleAndSaysWhy() {
        val model = planning()
            .then(MissionEvent.AddHazard(destinationZone))
            .then(MissionEvent.CommandParsed(1, "donor_center", "city_hospital"))
        assertEquals(Phase.Idle, model.phase)
        assertTrue(model.notice!!.contains("no-fly zone"))
    }

    @Test
    fun hazardOnTheRouteHoldsAndAsksForOptions() {
        val before = flying()
        val step = before.on(MissionEvent.AddHazard(midZone))
        assertEquals(Phase.Holding(Cause.NO_FLY_ZONE), step.model.phase)
        assertEquals(listOf(MissionEffect.ComputeOptions(1, before.revision + 1)), step.effects)
    }

    @Test
    fun hazardOffTheRouteDoesNotStopTheFlight() {
        val before = flying()
        val model = before.then(MissionEvent.AddHazard(Hazard.NoFlyZone("far", Point(-0.3f, 0f, -0.33f))))
        assertEquals(Phase.EnRoute, model.phase)
        assertEquals(before.revision + 1, model.revision)
    }

    @Test
    fun readyOptionsWaitForApproval() {
        val model = awaiting()
        assertEquals(listOf(OptionKind.REROUTE, OptionKind.RETURN_TO_ORIGIN), model.options().map { it.kind })
        assertEquals(0L, model.approvalMillis)
    }

    @Test
    fun noSafeOptionLands() {
        val held = flying().on(MissionEvent.AddHazard(midZone)).model
        val model = held.then(MissionEvent.OptionsReady(1, held.revision, emptyList()))
        assertEquals(Cause.NO_SAFE_OPTION, model.landingCause())
    }

    @Test
    fun removingTheCauseResumesTheOldRoute() {
        val before = flying()
        val held = before.on(MissionEvent.AddHazard(midZone)).model
        for (model in listOf(held, awaiting())) {
            val resumed = model.then(MissionEvent.RemoveHazard("mid"))
            assertEquals(Phase.EnRoute, resumed.phase)
            assertEquals(before.remaining, resumed.remaining)
            assertNull(resumed.approvalMillis)
        }
    }

    @Test
    fun approveFliesTheChosenRoute() {
        val model = awaiting()
        val approved = model.approve()
        assertEquals(Phase.EnRoute, approved.phase)
        assertEquals(model.options().first().waypoints.drop(1), approved.remaining)
    }

    @Test
    fun rejectLandsAtTheNearestSafePad() {
        val model = awaiting()
        val rejected = model.then(MissionEvent.Reject(1, model.revision))
        assertEquals(Cause.REJECTED, rejected.landingCause())
        assertEquals("donor_center", (rejected.phase as Phase.EmergencyLanding).padId)
    }

    @Test
    fun hazardChangeWhileWaitingDiscardsTheProposal() {
        val before = awaiting()
        val step = before.on(MissionEvent.AddHazard(destinationZone))
        assertEquals(Phase.Holding(Cause.NO_FLY_ZONE), step.model.phase)
        assertEquals(listOf(MissionEffect.ComputeOptions(1, before.revision + 1)), step.effects)
    }

    @Test
    fun noAnswerOnLowBatteryLands() {
        val almost = awaitingOnLowBattery().wait(19_999)
        assertTrue(almost.phase is Phase.AwaitingApproval)
        assertEquals(Cause.NO_ANSWER, almost.wait(1).landingCause())
    }

    @Test
    fun noAnswerAboveLowBatteryRepeatsTheAlert() {
        val step = awaiting().on(MissionEvent.Tick(20_000))
        assertTrue(step.model.phase is Phase.AwaitingApproval)
        assertEquals(listOf(MissionEffect.RepeatApprovalAlert), step.effects)
        assertEquals(0L, step.model.approvalMillis)
    }

    @Test
    fun criticalBatteryForcesLandingFromEveryAirborneState() {
        val held = flying().then(MissionEvent.AddHazard(gps))
        for (model in listOf(flying(), held, awaiting())) {
            val landing = model.then(MissionEvent.DrainBattery(15f))
            assertEquals(Cause.CRITICAL_BATTERY, landing.landingCause())
            // It cannot be rejected or approved away.
            assertEquals(landing, landing.then(MissionEvent.Reject(1, landing.revision)))
        }
    }

    @Test
    fun reachingTheDestinationArrives() {
        val model = flying().wait(120_000)
        assertEquals(Phase.Arrived("city_hospital"), model.phase)
        assertEquals(0f, model.position.distanceTo(Tabletop.padEnd), 1e-5f)
    }

    @Test
    fun touchdownIsLandedSafe() {
        val landing = awaiting().let { it.then(MissionEvent.Reject(1, it.revision)) }
        val down = landing.wait(120_000)
        assertEquals(Phase.LandedSafe("donor_center", Cause.REJECTED), down.phase)
        assertEquals(0f, down.position.y, 1e-5f)
    }

    @Test
    fun resetClearsEverything() {
        val before = awaitingOnLowBattery()
        val step = before.on(MissionEvent.Reset)
        assertEquals(MissionModel(missionId = 2), step.model)
        assertEquals(listOf(MissionEffect.CancelRequests), step.effects)
    }

    // Hazard rules

    @Test
    fun staleRepliesAreIgnored() {
        val model = awaiting()
        val id = model.options().first().id
        assertEquals(model, model.then(MissionEvent.Approve(1, model.revision - 1, id)))
        assertEquals(model, model.then(MissionEvent.Approve(0, model.revision, id)))
        assertEquals(model, model.then(MissionEvent.Reject(1, model.revision - 1)))

        val held = flying().on(MissionEvent.AddHazard(midZone)).model
        assertEquals(held, held.then(MissionEvent.OptionsReady(1, held.revision - 1, emptyList())))

        val reset = model.then(MissionEvent.Reset).then(MissionEvent.SubmitCommand("again"))
        assertEquals(reset, reset.then(MissionEvent.CommandParsed(1, "donor_center", "city_hospital")))
    }

    @Test
    fun gpsOutranksZonesAndCriticalOutranksGps() {
        val both = flying().then(MissionEvent.AddHazard(midZone)).then(MissionEvent.AddHazard(gps))
        assertEquals(Phase.Holding(Cause.GPS_INTERFERENCE), both.phase)
        assertEquals(Cause.CRITICAL_BATTERY, both.then(MissionEvent.DrainBattery(10f)).landingCause())
    }

    @Test
    fun gpsClearedInTimeResumes() {
        val model = flying()
            .then(MissionEvent.AddHazard(gps))
            .wait(9_999)
            .then(MissionEvent.RemoveHazard("gps"))
        assertEquals(Phase.EnRoute, model.phase)
        assertNull(model.gpsMillis)
    }

    @Test
    fun gpsTooLongLands() {
        val model = flying().then(MissionEvent.AddHazard(gps)).wait(10_000)
        assertEquals(Cause.GPS_INTERFERENCE, model.landingCause())
    }

    @Test
    fun gpsActiveAtTakeOffHolds() {
        val model = planning()
            .then(MissionEvent.AddHazard(gps))
            .then(MissionEvent.CommandParsed(1, "donor_center", "city_hospital"))
        assertEquals(Phase.Holding(Cause.GPS_INTERFERENCE), model.phase)
    }

    @Test
    fun lowBatteryOffersTheNearestReachablePad() {
        val model = awaitingOnLowBattery()
        val option = model.options().single()
        assertEquals(OptionKind.DIVERT, option.kind)
        assertEquals("donor_center", option.padId)
        assertTrue(option.batteryAtArrival >= 15f)

        // Once approved, the same low battery does not stop the flight again.
        assertEquals(Phase.EnRoute, model.approve().wait(500).phase)
    }

    @Test
    fun batteryRunningLowInFlightHolds() {
        val model = flying().then(MissionEvent.DrainBattery(30.5f)).wait(1_000)
        assertTrue(model.phase is Phase.AwaitingApproval)
    }

    @Test
    fun coveredDestinationOffersOriginOrNearestPad() {
        val options = flying().then(MissionEvent.AddHazard(destinationZone)).options()
        assertTrue(options.isNotEmpty())
        assertTrue(options.none { it.padId == "city_hospital" })
        assertEquals(OptionKind.RETURN_TO_ORIGIN, options.first().kind)
    }

    @Test
    fun coveredEmergencyPadIsReplaced() {
        val landing = awaiting().let { it.then(MissionEvent.Reject(1, it.revision)) }
        val moved = landing.then(MissionEvent.AddHazard(Hazard.NoFlyZone("home", Tabletop.padStart)))
        val phase = moved.phase as Phase.EmergencyLanding
        assertNotEquals("donor_center", phase.padId)
        assertEquals(Cause.REJECTED, phase.cause)
    }

    @Test
    fun withNoPadReachableItLandsAtAClearPoint() {
        val covered = advisor.map.pads.mapIndexed { i, pad -> Hazard.NoFlyZone("p$i", pad.position) }
        val model = flying().copy(hazards = covered)
        val plan = advisor.landing(model)
        assertNull(plan.padId)
        val spot = plan.waypoints.last()
        assertEquals(0f, spot.y, 0f)
        assertTrue(model.zones().none { it.contains(spot) })
    }

    // Timer tie-break

    @Test
    fun approvalTimerExpiringFirstLandsForNoAnswer() {
        val model = awaitingOnLowBattery().wait(15_000).then(MissionEvent.AddHazard(gps))
        assertEquals(15_000L, model.approvalMillis)
        assertEquals(Cause.NO_ANSWER, model.wait(5_000).landingCause())
    }

    @Test
    fun gpsTimerExpiringFirstLandsForGps() {
        val model = awaitingOnLowBattery().wait(2_000).then(MissionEvent.AddHazard(gps))
        assertEquals(Cause.GPS_INTERFERENCE, model.wait(10_000).landingCause())
    }

    @Test
    fun timersExpiringTogetherRecordGps() {
        val model = awaitingOnLowBattery().wait(10_000).then(MissionEvent.AddHazard(gps))
        assertEquals(Cause.GPS_INTERFERENCE, model.wait(10_000).landingCause())
    }

    @Test
    fun oneLongTickStillPicksTheEarlierTimer() {
        val model = awaitingOnLowBattery().wait(15_000).then(MissionEvent.AddHazard(gps))
        assertEquals(Cause.NO_ANSWER, model.wait(30_000).landingCause())
    }

    @Test
    fun criticalBatteryOverridesBothTimers() {
        val model = awaitingOnLowBattery().then(MissionEvent.AddHazard(gps)).copy(battery = 15.5f)
        assertEquals(Cause.CRITICAL_BATTERY, model.wait(30_000).landingCause())
    }

    @Test
    fun clearingGpsKeepsTheApprovalTimerAndANewProposalRestartsIt() {
        val both = awaitingOnLowBattery().wait(8_000).then(MissionEvent.AddHazard(gps)).wait(3_000)
        val cleared = both.on(MissionEvent.RemoveHazard("gps")).model
        assertNull(cleared.gpsMillis)
        assertEquals(11_000L, cleared.approvalMillis)

        val proposed = both.then(MissionEvent.RemoveHazard("gps"))
        assertTrue(proposed.phase is Phase.AwaitingApproval)
        assertEquals(0L, proposed.approvalMillis)
    }

    @Test
    fun storePublishesProposalsThroughItsStateFlow() {
        val store = MissionStore(advisor)
        store.dispatch(MissionEvent.SubmitCommand("deliver"))
        store.dispatch(MissionEvent.CommandParsed(1, "donor_center", "city_hospital"))
        store.dispatch(MissionEvent.Tick(4_000))
        store.dispatch(MissionEvent.AddHazard(midZone))
        assertTrue(store.state.value.phase is Phase.AwaitingApproval)
    }
}
