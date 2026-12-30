package com.lumgoo.pulsecorridor.ui.mission

import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import com.lumgoo.pulsecorridor.domain.TokenKind
import com.lumgoo.pulsecorridor.domain.mission.MissionModel
import com.lumgoo.pulsecorridor.domain.mission.Phase
import com.lumgoo.pulsecorridor.domain.mission.zones
import com.lumgoo.pulsecorridor.domain.route.Box
import com.lumgoo.pulsecorridor.domain.route.CityMap
import com.lumgoo.pulsecorridor.domain.route.collidesWith
import com.lumgoo.pulsecorridor.domain.route.dashes
import com.lumgoo.pulsecorridor.domain.route.distanceTo
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.hypot

private const val DEFAULT_PAD = "donor_center"

/** Table, city, drone, route corridor and hazard tray. Main thread only. */
class CityEntities(private val map: CityMap) {
    val root = Entity()
    private val tokens: Map<TokenKind, Entity>
    private val drone = Entity()
    private val bodies: List<Entity>
    private val preview: Entity
    private val cage: Entity
    private val previewBlocked: Entity
    private val corridor = SegmentPool("route", 0x3FA7FF, 0.012f, 24)
    private val stopped = SegmentPool("held", 0xFFB020, 0.012f, 24)
    private val emergency = SegmentPool("emergency", 0xFF3B30, 0.012f, 24)
    private val proposal = SegmentPool("proposal", 0xFFE14D, 0.01f, 90)

    init {
        root.setName("city")
        root.moveTo(Point(0f, 1.05f, -2.25f))

        add(box("table_top", Vector3(Tabletop.WIDTH, 0.02f, Tabletop.DEPTH), 0x2B3244), Point(0f, -0.01f, 0f))
        add(box("tray", Vector3(0.66f, 0.012f, 0.17f), 0x4A5268), Point(0.04f, -0.006f, Tabletop.tray.z))
        map.buildings.forEachIndexed { index, b -> addBuilding("building_$index", b) }
        map.pads.forEach { pad ->
            val hospital = pad.id == "donor_center" || pad.id == "city_hospital"
            val side = if (hospital) 0.13f else 0.08f
            val color = if (hospital) 0x35C46A else 0x4F8A8B
            add(box(pad.id, Vector3(side, 0.012f, side), color), pad.position.copy(y = 0.006f))
            if (pad.id == "city_hospital") {
                add(box("cross_x", Vector3(0.08f, 0.004f, 0.025f), 0xFFFFFF), pad.position.copy(y = 0.014f))
                add(box("cross_z", Vector3(0.025f, 0.004f, 0.08f), 0xFFFFFF), pad.position.copy(y = 0.015f))
            }
        }

        // White in flight, amber while stopped, red in an emergency.
        bodies = listOf(0xF2F5FF, 0xFFB020, 0xFF3B30).mapIndexed { index, color -> droneBody(index, color) }
        bodies.forEach { drone.addChild(it) }
        root.addChild(drone)

        tokens = TokenKind.entries.associateWith { token(it) }
        cage = zoneCage()
        root.addChild(cage)
        preview = outline("preview", 0xFFFFFF)
        previewBlocked = outline("preview_blocked", 0xFF3B30)
        root.addChild(preview)
        root.addChild(previewBlocked)
        listOf(corridor, stopped, emergency, proposal).forEach { root.addChild(it.parent) }
    }

    fun tokenFor(hit: Entity?): TokenKind? =
        hit?.let { target -> tokens.entries.firstOrNull { it.value.id == target.id }?.key }

    fun showTokens(states: Map<TokenKind, HazardState>, model: MissionModel) {
        preview.enabled = false
        previewBlocked.enabled = false
        cage.enabled = false
        states.forEach { (kind, state) ->
            val entity = tokens.getValue(kind)
            // Half size in the tray so tokens do not hide the city.
            val scale = if (kind == TokenKind.ZONE && state is HazardState.InTray) 0.5f else 1f
            // A placed zone is a flat plate inside a wire cage, so the drone stays visible.
            val flat = if (kind == TokenKind.ZONE && state is HazardState.Placed) 0.08f else 1f
            entity.transform().setScaleVector(Vector3(scale, scale * flat, scale))
            val height = if (kind == TokenKind.ZONE) Tabletop.ZONE_HEIGHT else 0.08f
            val at = state.position
            entity.moveTo(at.copy(y = at.y + height * scale * flat / 2))
            if (kind == TokenKind.ZONE && state is HazardState.Placed) {
                cage.enabled = true
                cage.moveTo(at.copy(y = 0f))
            }

            // The outline shows where a release would put the token, edge snapping included.
            val landing = if (state is HazardState.Dragging) Tabletop.dropPoint(at) else null
            if (landing != null) {
                val way = if (model.remaining.isEmpty()) emptyList() else listOf(model.position) + model.remaining
                val crosses = kind == TokenKind.ZONE && way.collidesWith(listOf(Box.noFlyZone(landing)))
                val frame = if (crosses) previewBlocked else preview
                frame.enabled = true
                frame.moveTo(landing.copy(y = 0.004f))
            }
        }
    }

    /** [selected] is the proposed route currently shown dashed. */
    fun showMission(model: MissionModel, selected: String?) {
        val phase = model.phase
        val onGround = model.originId == null
        val home = map.pad(DEFAULT_PAD)!!.position
        drone.moveTo((if (onGround) home else model.position).let { it.copy(y = it.y + 0.025f) })
        val body = when (phase) {
            is Phase.Holding, is Phase.AwaitingApproval -> 1
            is Phase.EmergencyLanding, is Phase.LandedSafe -> 2
            else -> 0
        }
        bodies.forEachIndexed { index, entity -> entity.enabled = index == body }

        val way = if (model.remaining.isEmpty()) emptyList() else listOf(model.position) + model.remaining
        val segments = way.zipWithNext()
        val blocked = way.collidesWith(model.zones())
        corridor.show(if (phase is Phase.EnRoute) segments else emptyList())
        stopped.show(
            if (phase is Phase.Holding || phase is Phase.AwaitingApproval || (blocked && phase is Phase.EnRoute)) {
                segments
            } else {
                emptyList()
            },
        )
        emergency.show(if (phase is Phase.EmergencyLanding) segments else emptyList())
        val option = (phase as? Phase.AwaitingApproval)?.options?.let { options ->
            options.firstOrNull { it.id == selected } ?: options.firstOrNull()
        }
        proposal.show(option?.waypoints?.dashes().orEmpty())
    }

    fun destroy() = root.destroy(true)

    /** Reusable thin boxes of unit length, stretched and turned to join two points. */
    private inner class SegmentPool(name: String, color: Int, thickness: Float, size: Int) {
        val parent = Entity().apply { setName(name) }
        private val pieces = List(size) { index ->
            val pivot = Entity().apply { setName("${name}_pivot_$index") }
            val bar = box("${name}_$index", Vector3(1f, thickness, thickness), color)
            pivot.addChild(bar)
            pivot.enabled = false
            parent.addChild(pivot)
            pivot to bar
        }

        fun show(segments: List<Pair<Point, Point>>) {
            pieces.forEachIndexed { index, (pivot, bar) ->
                val segment = segments.getOrNull(index)
                pivot.enabled = segment != null
                if (segment == null) return@forEachIndexed
                val (a, b) = segment
                pivot.moveTo(Point((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2))
                // Yaw on the pivot and pitch on the bar avoid any Euler order ambiguity.
                val yaw = atan2(-(b.z - a.z), b.x - a.x)
                val pitch = atan2(b.y - a.y, hypot(b.x - a.x, b.z - a.z))
                pivot.transform().setEulerAngles(EulerAngles(0f, Math.toDegrees(yaw.toDouble()).toFloat(), 0f))
                bar.transform().setEulerAngles(EulerAngles(0f, 0f, Math.toDegrees(pitch.toDouble()).toFloat()))
                bar.transform().setScaleVector(Vector3(maxOf(a.distanceTo(b), 0.001f), 1f, 1f))
            }
        }
    }

    private fun add(entity: Entity, at: Point) {
        entity.moveTo(at)
        root.addChild(entity)
    }

    private fun addBuilding(name: String, b: Box) {
        val size = Vector3(b.max.x - b.min.x, b.max.y - b.min.y, b.max.z - b.min.z)
        add(box(name, size, 0x8B93A7), Point((b.min.x + b.max.x) / 2, b.max.y / 2, (b.min.z + b.max.z) / 2))
        add(box("${name}_roof", Vector3(size.x, 0.004f, size.z), 0xC9CFDC), Point((b.min.x + b.max.x) / 2, b.max.y, (b.min.z + b.max.z) / 2))
    }

    /** Drawn larger than scale so it can be seen. */
    private fun droneBody(index: Int, color: Int): Entity {
        val body = Entity().apply { setName("drone_$index") }
        body.addChild(box("drone_${index}_hull", Vector3(0.045f, 0.022f, 0.045f), color))
        listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1).forEach { (x, z) ->
            val rotor = box("drone_${index}_rotor_${x}_$z", Vector3(0.034f, 0.006f, 0.034f), color)
            rotor.moveTo(Point(x * 0.036f, 0.012f, z * 0.036f))
            body.addChild(rotor)
        }
        return body
    }

    private fun token(kind: TokenKind): Entity {
        val (size, color) = when (kind) {
            TokenKind.ZONE ->
                Vector3(Tabletop.ZONE_HALF * 2, Tabletop.ZONE_HEIGHT, Tabletop.ZONE_HALF * 2) to 0xE5372F
            TokenKind.GPS -> Vector3(0.09f, 0.08f, 0.09f) to 0x9B59F6
            TokenKind.BATTERY -> Vector3(0.09f, 0.08f, 0.09f) to 0xF5C518
        }
        return box("token_${kind.name.lowercase()}", size, color).also {
            it.components.set(CollisionComponent(listOf(ShapeResource.createBox(size)), PhysicsMaterialResource()))
            it.components.set(InteractableComponent())
            it.components.set(HoverEffectComponent())
            root.addChild(it)
        }
    }

    /** Posts and a top frame marking the height of a placed zone. */
    private fun zoneCage(): Entity {
        val parent = Entity().apply { setName("zone_cage") }
        val half = Tabletop.ZONE_HALF
        val height = Tabletop.ZONE_HEIGHT
        listOf(-half to -half, -half to half, half to -half, half to half).forEachIndexed { index, (x, z) ->
            val post = box("zone_post_$index", Vector3(0.008f, height, 0.008f), 0xE5372F)
            post.moveTo(Point(x, height / 2, z))
            parent.addChild(post)
        }
        val top = outline("zone_top", 0xE5372F)
        top.enabled = true
        top.moveTo(Point(0f, height, 0f))
        parent.addChild(top)
        parent.enabled = false
        return parent
    }

    /** A flat square frame showing where a token will land. */
    private fun outline(name: String, color: Int): Entity {
        val frame = Entity().apply { setName(name) }
        val half = Tabletop.ZONE_HALF
        val side = half * 2
        listOf(
            Vector3(side, 0.008f, 0.012f) to Point(0f, 0f, -half),
            Vector3(side, 0.008f, 0.012f) to Point(0f, 0f, half),
            Vector3(0.012f, 0.008f, side) to Point(-half, 0f, 0f),
            Vector3(0.012f, 0.008f, side) to Point(half, 0f, 0f),
        ).forEachIndexed { index, (size, at) ->
            frame.addChild(box("${name}_$index", size, color).apply { moveTo(at) })
        }
        frame.enabled = false
        return frame
    }

    private fun box(name: String, size: Vector3, hex: Int): Entity {
        val material = UnlitMaterial.create().apply {
            setBaseColor(
                Color4((hex shr 16 and 0xFF) / 255f, (hex shr 8 and 0xFF) / 255f, (hex and 0xFF) / 255f, 1f),
            )
        }
        return Entity().apply {
            setName(name)
            components.set(ModelComponent(MeshResource.createBox(size), material))
        }
    }

    private fun Entity.moveTo(p: Point) = transform().setPosition(Vector3(p.x, p.y, p.z))

    private fun Entity.transform(): TransformComponent = components[TransformComponent::class.java]!!
}
