package com.lumgoo.pulsecorridor.ui.mission

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.lumgoo.pulsecorridor.domain.TokenKind
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.delay

private const val TELEMETRY = "telemetry"
private const val MISSION = "mission"
private const val CARD = "card"
private const val TICK_MILLIS = 50L
private const val PANEL_SCALE = 1.5f

private class SceneOwner {
    var city: CityEntities? = null
    var card: Entity? = null
    var dragging: TokenKind? = null

    fun close() {
        city?.destroy()
        city = null
        card = null
    }
}

@Composable
fun MissionScreen(viewModel: MissionViewModel = viewModel()) {
    val model by viewModel.mission.collectAsStateWithLifecycle()
    val tokens by viewModel.tokens.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val owner = remember { SceneOwner() }
    DisposableEffect(owner) { onDispose { owner.close() } }

    // The simulation clock stops while the app is out of focus.
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(TICK_MILLIS)
                val now = SystemClock.elapsedRealtime()
                viewModel.tick(now - last)
                last = now
            }
        }
    }

    // Read during composition so the SpatialView update block runs on every change.
    val currentModel = model
    val currentTokens = tokens
    val currentSelected = selected

    val telemetrySize = panelSize(300.dp, 360.dp)
    val missionSize = panelSize(380.dp, 600.dp)
    val cardSize = panelSize(460.dp, 380.dp)

    SpatialView(
        modifier = Modifier.pointerInput(context, owner, density, converter) {
            fun metres(px: Float): Float =
                with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) }

            fun send(event: HazardEvent) {
                owner.dragging?.let { viewModel.drag(it, event) }
            }

            detectSpatialDragGesture(
                context = context,
                targetedToEntity = TargetEntity.any { hit ->
                    owner.city?.tokenFor(hit)?.let(viewModel::canDrag) == true
                },
                onDragStart = { _, value ->
                    owner.dragging = owner.city?.tokenFor(value.targetEntity)
                    send(HazardEvent.DragStarted)
                },
                onDragEnd = {
                    send(HazardEvent.DragEnded)
                    owner.dragging = null
                },
                onDragCancel = {
                    send(HazardEvent.DragCancelled)
                    owner.dragging = null
                },
            ) { value ->
                val d = value.dragAmount
                // View space has +Y pointing down; the scene has +Y pointing up.
                send(HazardEvent.Dragged(metres(d.x), -metres(d.y), metres(d.z)))
            }
        },
        update = { _, _ ->
            owner.city?.showMission(currentModel, currentSelected)
            owner.city?.showTokens(currentTokens, currentModel)
            owner.card?.enabled = hasCard(currentModel.phase)
        },
        attachments = {
            AttachmentPanel(TELEMETRY, telemetrySize, AttachmentPanelComponent.Alignment.CENTER) {
                TelemetryPanel(model, viewModel)
            }
            AttachmentPanel(MISSION, missionSize, AttachmentPanelComponent.Alignment.CENTER) {
                MissionPanel(model, tokens, viewModel)
            }
            AttachmentPanel(CARD, cardSize, AttachmentPanelComponent.Alignment.CENTER) {
                DecisionCard(model, selected, { selected = it }, viewModel)
            }
        },
        initial = { content, attachments ->
            val city = CityEntities(viewModel.advisor.map)
            owner.city = city
            content.addEntity(city.root)
            fun place(id: String, at: Vector3): Entity? = attachments.entity(id)?.also { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(at)
                    setScaleVector(Vector3(PANEL_SCALE, PANEL_SCALE, PANEL_SCALE))
                }
                content.addEntity(panel)
            }
            place(TELEMETRY, Vector3(-0.78f, 1.5f, -2.3f))
            place(MISSION, Vector3(0.88f, 1.45f, -2.3f))
            owner.card = place(CARD, Vector3(0f, 1.75f, -2.75f))?.apply { enabled = false }
            city.showMission(viewModel.mission.value, null)
            city.showTokens(viewModel.tokens.value, viewModel.mission.value)
        },
    )
}
