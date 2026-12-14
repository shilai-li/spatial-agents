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
