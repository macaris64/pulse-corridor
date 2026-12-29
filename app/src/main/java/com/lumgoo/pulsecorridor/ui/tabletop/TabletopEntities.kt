package com.lumgoo.pulsecorridor.ui.tabletop

import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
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

/** Table, pads, route, hazard token and drop preview. Main thread only. */
class TabletopEntities {
    val root = Entity()
    private val token: Entity
    private val route: Entity
    private val routeBlocked: Entity
    private val previewClear: Entity
    private val previewBlocked: Entity

    init {
        root.setName("tabletop")
        root.moveTo(Point(0f, 0.75f, -2.25f))

        val top = box("table_top", Vector3(Tabletop.WIDTH, 0.02f, Tabletop.DEPTH), 0x3A4256)
        top.moveTo(Point(0f, -0.01f, 0f))
        root.addChild(top)

        listOf("pad_start" to Tabletop.padStart, "pad_end" to Tabletop.padEnd).forEach { (name, at) ->
            val pad = box(name, Vector3(0.12f, 0.02f, 0.12f), 0x35C46A)
            pad.moveTo(Point(at.x, 0.01f, at.z))
            root.addChild(pad)
        }

        route = routeBar("route", 0x3FA7FF)
        routeBlocked = routeBar("route_blocked", 0xFFB020)
        previewClear = outline("preview_clear", 0xFFFFFF)
        previewBlocked = outline("preview_blocked", 0xFF3B30)
        listOf(route, routeBlocked, previewClear, previewBlocked).forEach { root.addChild(it) }

        val size = Vector3(Tabletop.ZONE_HALF * 2, Tabletop.ZONE_HEIGHT, Tabletop.ZONE_HALF * 2)
        token = box("hazard_token", size, 0xE5372F)
        token.components.set(
            CollisionComponent(listOf(ShapeResource.createBox(size)), PhysicsMaterialResource()),
        )
        token.components.set(InteractableComponent())
        token.components.set(HoverEffectComponent())
        root.addChild(token)

        show(HazardState.InTray)
    }

    fun isToken(hit: Entity?): Boolean = hit != null && hit.id == token.id

    fun show(state: HazardState) {
        val at = state.position
        // Half size in the tray so it does not hide the city.
        val scale = if (state is HazardState.InTray) 0.5f else 1f
        token.transform().setScaleVector(Vector3(scale, scale, scale))
        token.moveTo(Point(at.x, at.y + Tabletop.ZONE_HEIGHT * scale / 2, at.z))

        val blocks = Tabletop.blocksRoute(at)
        val previewing = state is HazardState.Dragging && Tabletop.isOverTable(at)
        previewClear.enabled = previewing && !blocks
        previewBlocked.enabled = previewing && blocks
        previewClear.moveTo(Point(at.x, 0.004f, at.z))
        previewBlocked.moveTo(Point(at.x, 0.004f, at.z))

        val routeIsBlocked = state is HazardState.Placed && blocks
        route.enabled = !routeIsBlocked
        routeBlocked.enabled = routeIsBlocked
    }

    fun destroy() = root.destroy(true)

    private fun routeBar(name: String, color: Int): Entity {
        val a = Tabletop.padStart
        val b = Tabletop.padEnd
        val bar = box(name, Vector3(hypot(b.x - a.x, b.z - a.z), 0.012f, 0.012f), color)
        bar.moveTo(Point((a.x + b.x) / 2, Tabletop.ROUTE_ALTITUDE, (a.z + b.z) / 2))
        val yaw = Math.toDegrees(atan2(-(b.z - a.z), b.x - a.x).toDouble()).toFloat()
        bar.transform().setEulerAngles(EulerAngles(0f, yaw, 0f))
        return bar
    }

    /** A flat square frame showing where the zone will land. */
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
