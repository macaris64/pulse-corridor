<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:start -->
@./PICO-SPATIAL-AGENTIC-TOOLS.AGENTS.md
<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:end -->

<!-- spatial-onboarding -->
## PulseCorridor project notes

- Mixed Stage app, Spatial SDK 6.3.4. Build with JDK 21: `./gradlew testDebugUnitTest assembleDebug`.
- All 2D UI uses SpatialUI inside `PicoTheme`. No Material or Material3.
- `domain/`: pure Kotlin (table geometry, hazard drag reducer), unit tested.
- `ui/tabletop/`: `TabletopEntities` (3D scene), `TabletopScreen` (SpatialView, drag gesture), `ControlPanel` (button fallback).
- Current milestone: drag-and-drop prototype. No AI or backend code yet.
<!-- /spatial-onboarding -->
