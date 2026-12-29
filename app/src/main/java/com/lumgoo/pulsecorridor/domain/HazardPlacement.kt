package com.lumgoo.pulsecorridor.domain

/** Where the hazard token is. A zone only counts once it is [Placed]. */
sealed interface HazardState {
    val position: Point

    data object InTray : HazardState {
        override val position = Tabletop.tray
    }

    data class Dragging(override val position: Point, val origin: HazardState) : HazardState

    data class Placed(override val position: Point) : HazardState
}

sealed interface HazardEvent {
    data object DragStarted : HazardEvent
    data class Dragged(val dx: Float, val dy: Float, val dz: Float) : HazardEvent
    data object DragEnded : HazardEvent
    data object DragCancelled : HazardEvent
    data object PlaceOnRoute : HazardEvent
    data object ReturnToTray : HazardEvent
}

fun HazardState.reduce(event: HazardEvent): HazardState = when (event) {
    HazardEvent.DragStarted ->
        if (this is HazardState.Dragging) this else HazardState.Dragging(position, this)
    is HazardEvent.Dragged ->
        if (this is HazardState.Dragging) {
            copy(
                position = Point(
                    position.x + event.dx,
                    maxOf(0f, position.y + event.dy),
                    position.z + event.dz,
                ),
            )
        } else {
            this
        }
    HazardEvent.DragEnded ->
        if (this !is HazardState.Dragging) {
            this
        } else if (Tabletop.isOverTable(position)) {
            HazardState.Placed(position.copy(y = 0f))
        } else {
            HazardState.InTray
        }
    HazardEvent.DragCancelled -> if (this is HazardState.Dragging) origin else this
    HazardEvent.PlaceOnRoute -> HazardState.Placed(
        Point(
            (Tabletop.padStart.x + Tabletop.padEnd.x) / 2,
            0f,
            (Tabletop.padStart.z + Tabletop.padEnd.z) / 2,
        ),
    )
    HazardEvent.ReturnToTray -> HazardState.InTray
}
