package com.lumgoo.pulsecorridor.domain

/** Where a hazard token is. A hazard only counts once its token is [Placed]. */
sealed interface HazardState {
    val position: Point

    data class InTray(override val position: Point) : HazardState

    data class Dragging(override val position: Point, val origin: HazardState) : HazardState

    data class Placed(override val position: Point) : HazardState
}

enum class TokenKind(val tray: Point) {
    ZONE(Tabletop.tray),
    GPS(Point(0.05f, 0f, Tabletop.tray.z)),
    BATTERY(Point(0.27f, 0f, Tabletop.tray.z)),
    ;

    val inTray: HazardState get() = HazardState.InTray(tray)
}

sealed interface HazardEvent {
    data object DragStarted : HazardEvent
    data class Dragged(val dx: Float, val dy: Float, val dz: Float) : HazardEvent
    data object DragEnded : HazardEvent
    data object DragCancelled : HazardEvent
}

fun HazardState.reduce(event: HazardEvent, kind: TokenKind): HazardState = when (event) {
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
            kind.inTray
        }
    HazardEvent.DragCancelled -> if (this is HazardState.Dragging) origin else this
}
