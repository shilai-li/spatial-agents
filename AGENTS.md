# AGENTS.md — Spatial Agents

## Project Overview

**Spatial Agents** is a native Android/Kotlin spatial application for **PICO OS 6.3 (PICO Space Pro)** built with **PICO Spatial SDK 6.3.x**. It turns the user's 3D Shared Space Mixed Reality workspace into a command center for AI coding agents running on a remote Linux host (Omarchy Linux / Hyprland).

- **Platform:** PICO OS 6.3 (Kotlin Jetpack Compose + PICO Spatial SDK `6.3.4`).
- **Reference baseline:** `~/Projects/gliff-space` provides the PICO Spatial SDK `6.3.4` Gradle setup, multi-window handling, and pure-Rust `russh` JNI core (`arm64-v8a`).

---

## Core Architecture (Two-Plane Hybrid)

### 1. Lightweight Agent Status & Control Plane (SSH-only)
- Routine agent monitoring **must never** rely on H.264 desktop video streaming.
- Communicate with the Linux host over SSH (pure-Rust `russh` JNI core; zero extra open ports, works over LAN or Tailscale).
- Keep backends behind a clean Kotlin `AgentBackend` interface:
  - **`DemoAgentBackend` (Required):** Offline simulated multi-agent swarm bundled inside the APK so anyone can test the 3D Auto-Link Agent Graph, approvals, diffs, and 3D Quota window without a Linux host.
  - **`HerdrCoreBackend` (Live SSH):**
    - `herdr-core` (`hc`): `herdr-core connect` (bidirectional stdio API over SSH), `herdr-core ls --json`, `herdr-core events`, `herdr-core schema`, `herdr-core read/send/keys`.

### 2. On-Demand Live Screen Plane (`gliff-server`)
- Screen streaming is **strictly on-demand**: only when the user explicitly requests to see or take over an agent's live screen does the app focus/attach that agent and open a `gliff-server` H.264 `WindowContainer`.

---

## PICO Spatial SDK 6.3 Rules & Constraints

- **SDK Baseline:** `com.pico.spatial:bom:6.3.4`, `compileSdk = 35`, `minSdk = 35`, `targetSdk = 35`, ABI `arm64-v8a`, JDK 17 (use `JAVA_HOME="$HOME/.local/share/mise/installs/java/17"` when building on this machine).
- **Dependencies:** `com.pico.spatial.core:core`, `com.pico.spatial.ui:platform|foundation|design`.
- **Pure Shared Space Mixed Reality (No Room Mode):**
  - The app runs strictly in **Shared Space Mixed Reality** (coexists alongside other PICO OS apps, using `Planar WindowContainer`, `Volumetric WindowContainer`, and attached curved `Augment` wings). Do **not** re-introduce a Full Space / Room Mode `Stage`.
- **Multi-window is a baseline requirement:**
  - **Main Hub (`agent_hub`):** **3D Orchestrator Auto-Link Agent Graph** (`AgentGraph3DView` + `AgentGraphCanvasOverlay`) where the user chooses 1–4 specialists in Step 1 and supplies a goal in Step 2 so `OrchestratorAutoLinker` decides and wires the 3D topology.
  - **Curved Left Wing (`+14°` `HubLeftDockAugment`):** **Workspaces only** (no Quota section in the left wing; toggles to Demo Showcase presets in Demo Mode).
  - **Curved Right Wing (`-16°` `HubRightDockAugments`):** Stacked **Changes (Git Diff) / Timeline / Live Terminal** inspector.
  - **Pop-out Windows:** 3D Agent Status Pods (`AGENT_POD_ID`) and 3D Quota Capsules (`ACCOUNT_QUOTA_ID`).

---

## UI & Interaction Rules (PICO OS 6.3 Cloud Crystal Day Theme)

Match native PICO OS 6.3 system Settings and `gliff-space` across all screens, dialogs, and floating controls:

- **Cloud Crystal Day Theme (not dark/black):**
  - Use PICO SpatialUI `PicoTheme` (`com.pico.spatial.ui.design.PicoTheme`) with light/daylight colors (`android:Theme.DeviceDefault.Light.NoActionBar` in `themes.xml`, keeping `windowBackground = @android:color/transparent` and `windowIsTranslucent = true` so Planar `materialbackground=1` and Volumetric 3D windows refract cleanly).
  - Ink & accents: crisp dark ink `#1C1E21` primary, `#B31C1E21` secondary, `#801C1E21` muted, and PICO semantic interaction blue `#2563EB` / `#3377FF` for active states.
  - Never paint an opaque dark or heavy white fill over `materialbackground = 1` windows or `Augment` containers (`enableMaterialBackground = true`, `cornerRadius = 32.dp`) — keep their root background `Color.Transparent` so PICO OS 6.3 native frosted-glass Cloud Crystal refracts cleanly.
  - Anchor bottom floating control bars outside the window bottom edge via `Augment` (`anchor = NormalizedPoint3D.BottomFront`, `alignment = AugmentContentAlignment.TopCenter`, `offset = DpOffset3D(0.dp, 24.dp, 16.dp)`, `cornerRadius = 32.dp`, `enableMaterialBackground = true`, `focusable = false`) so they never overlap window content.
- **Eye-Focus-Only Button Capsule Interaction:**
  - At rest (not eye-focused), buttons, chips, and tabs show **only crisp text/icons directly on the translucent Cloud Crystal glass** — no permanent button box, border, or solid fill. Indicate active toggles with PICO blue text (`#2563EB`) rather than permanent opaque pill boxes (selected sidebar rows may use a clean frosted-white capsule like PICO Settings).
  - **Only** the currently eye-focused / hovered button reveals a frosted-white Cloud Crystal capsule (`Color(0xEBFFFFFF)`, `RoundedCornerShape(18.dp)`).
  - Always use compositor-level `Modifier.spatialHoverEffect` + `SpatialHoverEffectGroup` (`CrystalEyeButton`, `CrystalEyeItemContainer`, `CrystalEyeCloseButton` in `ui/CrystalControls.kt`) — do **not** rely on Compose `HoverInteraction` alone. Give each button its own `SpatialHoverEffectGroup.obtain()`, attach `Behavior.Trigger` on the outer clickable `Box`, and place a `matchParentSize()` background `Box` behind the content with `Behavior.TriggerAndResponder` + `spatialHoverEffect { ctx -> animation(tween(durationMillis = 120)) { alpha(if (ctx.isActive) 1f else 0f) } }` + `.background(Color(0xEBFFFFFF))`.
- **3D Graph Depth, Card Effects & Zero Text Occlusion Rules:**
  - Keep `AgentGraph3DView` inside `Box3D(requiredDepth = 120.dp)` with strict back-to-front Z layering:
    - `z = 0.dp`: projected soft ground shadows on the frosted glass canvas.
    - `z = +4.dp..+6.dp`: 3D optical-fiber edges & travelling photon beads routed port-to-port **behind** all cards.
    - `z = cardZ - 2.4mm .. cardZ - 7.6mm`: thin procedural rounded 3D crystal backing slabs (`MeshResource.createBox`).
    - `z = +14dp..+40dp`: Compose Cloud Crystal cards (`DONE +14dp`, `STANDBY +16dp`, `RUNNING +26dp`, `Orchestrator +28dp`, `REVIEW +40dp`) with subtle inward `rotate3D` cockpit yaw (`±5.5°`), compositor hover spring pop, staggered 2-column diamond fan-out for 3+ parallel branches, adaptive `186.dp` card width for 5-column pipelines, and compact `+40dp` gate footers so `Approve` / `Retry` / `Diff` never truncate.
    - `z = cardZ + 4dp` strictly **above** each card's top border: roof-perched 3D GLB bots so no 3D bot or photon dot can ever hide card text.
  - Pop-out **Terminal** (`AGENT_DETAIL_ID`) opens on the **right** side of the main board (`Placement.right`); **3D Pods** (`AGENT_POD_ID`) open on the **left** side (`Placement.left`).
  - When opening any 2D modal overlay over a Planar window containing `AgentGraph3DView` + `AgentGraphCanvasOverlay`, set `isOccluded = true` on **both**: `AgentGraph3DView` hides its 3D `SpatialView` root, and `AgentGraphCanvasOverlay` flattens all `+Z` / `rotate3D` Compose cards back to `z = 0.dp` so neither 3D meshes nor elevated cards poke through the modal scrim or dialog.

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
  2. Android unit tests: `JAVA_HOME="$HOME/.local/share/mise/installs/java/17" ./gradlew testDebugUnitTest`.
  3. APK build: `JAVA_HOME="$HOME/.local/share/mise/installs/java/17" ./gradlew assembleDebug`.
  4. On-device check (when headset is connected): `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
