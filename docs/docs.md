# PulseCorridor documents

## PulseCorridor

- [Revised project draft (v2)](https://docs.google.com/document/d/1vLwSFoe3D0hbXV8LkRVLpwtm3yhN4dblJ9CDHuwEEvE): the current plan and locked decisions
- [Original draft](https://docs.google.com/document/d/1sxY2IMTJtcOUBx7cDOoAWHuQWNuzpRwSyOGEhO0s96E) (Turkish)

## PICO Space Program

- [PICO Space Program introduction](https://docs.google.com/document/d/1WX7NyocuNDqWxaLa95An_qU9jjkVUimAeWwaNtCGKfQ)

## Where did we leave off?

_Last updated: December 30, 2026. Submission deadline: February 1, 2027, 12:00 pm Pacific (23:00 in Türkiye)._

**Done**

- Drag-and-drop prototype in a Mixed Stage
- Mission state machine, 3D A* route planner, collision checks and unit tests
- Tabletop city with pads, drone, route corridor, hazard tray, decision card, telemetry and mission panels
- A full mission with a reroute runs without AI

**To check by hand in the emulator**

- Dragging the GPS jammer (purple) and battery drain (yellow) onto the table
- Releasing just short of the table edge (it should snap on)

**Next**

- Proxy server (holds the API key) and the two Claude Haiku 5.5 calls
- Local command parser as the offline fallback, and the typed command field
- Decide where to host the proxy; it must stay up until around February 25

**Later**

- Onboarding, including a scroll-wheel hint for moving objects nearer or farther in the emulator
- Sounds, tapping the drone or a pad for details, moving the whole table
- Visual polish, feature freeze on January 27, demo video and submission by January 31

**Run it**

Build with JDK 21: `./gradlew testDebugUnitTest assembleDebug`
