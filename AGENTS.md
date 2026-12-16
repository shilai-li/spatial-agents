# AGENTS.md — Spatial Agents

## Project Overview

**Spatial Agents** is a native Android/Kotlin spatial application for **PICO OS 6.3 (PICO Space Pro)** built with **PICO Spatial SDK 6.3.x**. It turns the user's 3D Shared Space and physical room into a command center for AI coding agents running on a remote Linux host (Omarchy Linux / Hyprland).

- **Target event:** PICO Space Program 2026 (Spatial App track, Kotlin Compose + Spatial SDK; submission deadline: 2026-12-19 09:00).
- **Reference baseline:** `~/Projects/gliff-space` already has a working PICO Spatial SDK `6.3.4` Gradle setup, multi-window handling, and a pure-Rust `russh` JNI core (`arm64-v8a`). Reuse and adapt its build/SSH foundation instead of reinventing from scratch.

---

## Core Architecture (Two-Plane Hybrid)

### 1. Lightweight Agent Status & Control Plane (SSH-only)
- Routine agent monitoring **must never** rely on H.264 desktop video streaming.
- Communicate with the Linux host over SSH (pure-Rust `russh` JNI core; zero extra open ports, works over LAN or Tailscale).
- Keep backends behind a clean Kotlin `AgentBackend` interface:
  - **`DemoAgentBackend` (Required):** Offline simulated multi-agent swarm bundled inside the APK so judges and reviewers can test multi-window UI, 3D status pods, approvals, and wall-pinning without a Linux host.
  - **`HerdrCoreBackend` / `HerdrTuiBackend` (Live SSH):**
    - `herdr-core` (`hc`): `herdr-core connect` (bidirectional stdio API over SSH), `herdr-core ls --json`, `herdr-core events`, `herdr-core schema`, `herdr-core read/send/keys`.
    - `herdr` TUI (`herdr server`): `herdr api snapshot` (JSON), `herdr agent read/prompt/send-keys/focus`.

### 2. On-Demand Live Screen Plane (`gliff-server`)
- Screen streaming is **strictly on-demand**: only when the user explicitly requests to see or take over an agent's live screen does the app focus/attach that agent and open a `gliff-server` H.264 `WindowContainer`.

---

## PICO Spatial SDK 6.3 Rules & Constraints

- **SDK Baseline:** `com.pico.spatial:bom:6.3.4`, `compileSdk = 35`, `minSdk = 35`, `targetSdk = 35`, ABI `arm64-v8a`, JDK 17/21.
- **Dependencies:** `com.pico.spatial.core:core`, `com.pico.spatial.ui:platform|foundation|design`, and `com.pico.spatial.sense:sense` (for MR anchors/planes).
- **Multi-window is a baseline requirement:** Support multiple `WindowContainer`s (e.g., main hub + pop-out agent terminal/approval windows + 3D Volumetric status pod).
- **Respect the Shared Space vs. Full Space boundary:**
  - **Shared Space (Default — 3D Desktop):** Coexists with other PICO OS apps. Supports `Planar WindowContainer` and `Volumetric WindowContainer`. **Cannot** use `PlaneTrackingManager` or `WorldTrackingManager` here; window placement is system-managed or relative via `placement`.
  - **Full Space (`Stage` with `Mixed` VST — Wall-Pinned MR Mode):** Entering `Stage` hides other OS apps into the background while allowing this app to display a `Stage` plus multiple `WindowContainer`s over live passthrough (`Mixed`).
    - Requires runtime permission `com.picovr.permission.SPATIAL_DATA`.
    - Use `PlaneTrackingManager` (`WALL`, `TABLE`, `SCREEN`) + `WorldTrackingManager.createAnchor()` (persisted on disk, max 1024/app, relocalized within ~5 m) to pin agent dashboards to physical walls/desks.
    - Pair wall-pinned agents with directional Spatial Audio alerts for approvals/errors.

---

## UI & Interaction Rules (PICO OS 6.3 Cloud Crystal Day Theme)

Match native PICO OS 6.3 system Settings and `gliff-space` across all screens, dialogs, and floating controls:

- **Cloud Crystal Day Theme (not dark/black):**
  - Use PICO SpatialUI `PicoTheme` (`com.pico.spatial.ui.design.PicoTheme`) with light/daylight colors (`android:Theme.DeviceDefault.Light.NoActionBar` in `themes.xml`, keeping `windowBackground = @android:color/transparent` and `windowIsTranslucent = true` so Planar `materialbackground=1`, Volumetric 3D pods, and Mixed MR Stages refract cleanly).
  - Ink & accents: crisp dark ink `#1C1E21` primary, `#B31C1E21` secondary, `#801C1E21` muted, and PICO semantic interaction blue `#2563EB` / `#3377FF` for active states.
  - Never paint an opaque dark or heavy white fill over `materialbackground = 1` windows or `Augment` containers (`enableMaterialBackground = true`, `cornerRadius = 32.dp`) — keep their root background `Color.Transparent` so PICO OS 6.3 native frosted-glass Cloud Crystal refracts cleanly.
  - Anchor bottom floating control bars outside the window bottom edge via `Augment` (`anchor = NormalizedPoint3D.BottomFront`, `alignment = AugmentContentAlignment.TopCenter`, `offset = DpOffset3D(0.dp, 24.dp, 16.dp)`, `cornerRadius = 32.dp`, `enableMaterialBackground = true`, `focusable = false`) so they never overlap window content.
- **Eye-Focus-Only Button Capsule Interaction:**
  - At rest (not eye-focused), buttons, chips, and tabs show **only crisp text/icons directly on the translucent Cloud Crystal glass** — no permanent button box, border, or solid fill. Indicate active toggles with PICO blue text (`#2563EB`) rather than permanent opaque pill boxes (selected sidebar rows may use a clean frosted-white capsule like PICO Settings).
  - **Only** the currently eye-focused / hovered button reveals a frosted-white Cloud Crystal capsule (`Color(0xEBFFFFFF)`, `RoundedCornerShape(18.dp)`).
  - Always use compositor-level `Modifier.spatialHoverEffect` + `SpatialHoverEffectGroup` (`CrystalEyeButton`, `CrystalEyeItemContainer`, `CrystalEyeCloseButton` in `ui/CrystalControls.kt`) — do **not** rely on Compose `HoverInteraction` alone. Give each button its own `SpatialHoverEffectGroup.obtain()`, attach `Behavior.Trigger` on the outer clickable `Box`, and place a `matchParentSize()` background `Box` behind the content with `Behavior.TriggerAndResponder` + `spatialHoverEffect { ctx -> animation(tween(durationMillis = 120)) { alpha(if (ctx.isActive) 1f else 0f) } }` + `.background(Color(0xEBFFFFFF))`.
- **Window Placement & 3D Depth Rules:**
  - Pop-out **Terminal** (`AGENT_DETAIL_ID`) opens on the **right** side of the main board (`Placement.right`); **3D Pods** (`AGENT_POD_ID`) open on the **left** side (`Placement.left`).
  - When opening a 2D modal overlay over a Planar window containing an embedded 3D `SpatialView` (`SwarmOrbit3DView`), set `isOccluded = true` so 3D entities extruded in `+Z` never poke through the dialog.

---

## Linux Development Environment Notes

- Host OS is **Omarchy Linux** (Hyprland).
- `@picoxr/pico-cli` is managed by `mise` (update with `mise upgrade`, never `npm update -g`). `pico-cli setup` and `doctor` do not support Linux; `PICO_HOME` is configured manually in `~/.bashrc`.
- **No PICO Spatial Emulator or Spatial Editor on Linux:** All runtime verification happens on a physical **PICO Space Pro** headset via `adb` (`adb install -r app/build/outputs/apk/debug/app-debug.apk`).
- Keep `SpatialMesh` and `SpatialML` optional/gracefully degraded if unavailable.

---

## Coding Conventions & Verification

- **Naming:** `repos=kebab-case`; non-Android folders and scripts use `snake_case`; Kotlin/Android sources follow standard PascalCase/Gradle conventions.
- **Security & Privacy:** Never commit SSH private keys, host IPs, usernames, emails, account IDs, or real Tailscale hostnames. Store connection profiles only on-device.
- **Always keep Demo Mode working:** Every commit should leave `DemoAgentBackend` functional out of the box.
- **Verification before finishing any change:**
  1. Rust core (when present): `cd rust && cargo test --workspace` and `./scripts/build_rust.sh release` (or `debug`).
  2. Android unit tests: `./gradlew testDebugUnitTest`.
  3. APK build: `./gradlew assembleDebug`.
  4. On-device check (when headset is connected): `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
