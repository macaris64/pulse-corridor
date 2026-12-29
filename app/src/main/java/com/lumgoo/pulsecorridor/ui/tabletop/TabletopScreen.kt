package com.lumgoo.pulsecorridor.ui.tabletop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter

private const val PANEL_ID = "controls"

private class SceneOwner {
    var scene: TabletopEntities? = null

    fun close() {
        scene?.destroy()
        scene = null
    }
}

@Composable
fun TabletopScreen(viewModel: TabletopViewModel = viewModel()) {
    val hazard by viewModel.hazard.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    val owner = remember { SceneOwner() }
    DisposableEffect(owner) { onDispose { owner.close() } }
    val size = panelSize(420.dp, 400.dp)
    // Read during composition so the SpatialView update block runs on every change.
    val current = hazard

    SpatialView(
        modifier = Modifier.pointerInput(context, owner, density, converter) {
            fun metres(px: Float): Float =
                with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) }

            detectSpatialDragGesture(
                context = context,
                targetedToEntity = TargetEntity.any { owner.scene?.isToken(it) == true },
                onDragStart = { _, _ -> viewModel.onEvent(HazardEvent.DragStarted) },
                onDragEnd = { viewModel.onEvent(HazardEvent.DragEnded) },
                onDragCancel = { viewModel.onEvent(HazardEvent.DragCancelled) },
            ) { value ->
                val d = value.dragAmount
                // View space has +Y pointing down; the scene has +Y pointing up.
                viewModel.onEvent(HazardEvent.Dragged(metres(d.x), -metres(d.y), metres(d.z)))
            }
        },
        update = { _, _ -> owner.scene?.show(current) },
        attachments = {
            AttachmentPanel(id = PANEL_ID, size = size, alignment = AttachmentPanelComponent.Alignment.CENTER) {
                ControlPanel(state = hazard, onEvent = viewModel::onEvent)
            }
        },
        initial = { content, attachments ->
            val scene = TabletopEntities()
            owner.scene = scene
            content.addEntity(scene.root)
            attachments.entity(PANEL_ID)?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0.5f, 1.45f, -2.4f))
                    setScaleVector(Vector3(1.5f, 1.5f, 1.5f))
                }
                content.addEntity(panel)
            }
            scene.show(viewModel.hazard.value)
        },
    )
}
