<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:start -->
@./PICO-SPATIAL-AGENTIC-TOOLS.AGENTS.md
<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:end -->

<!-- spatial-onboarding -->
## PulseCorridor project notes

- Mixed Stage app, Spatial SDK 6.3.4. Build with JDK 21: `./gradlew testDebugUnitTest assembleDebug`.
- All 2D UI uses SpatialUI inside `PicoTheme`. No Material or Material3.
- `domain/`: pure Kotlin. `mission/` state machine and `MissionStore`; `route/` A* planner, city map, collision checks. All unit tested.
- `ui/mission/`: `MissionViewModel` (tokens, button fallbacks), `CityEntities` (3D scene), `MissionScreen` (SpatialView, drag, clock), `Panels`.
- No AI or backend code yet.
<!-- /spatial-onboarding -->
