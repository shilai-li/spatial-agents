# Spatial Agents

> **PICO Space Program 2026 Entry** — Native spatial command center for AI coding agents on **PICO OS 6.3 (PICO Space Pro)**, built with **PICO Spatial SDK 6.3.4**, Jetpack Compose, and **`herdr-core`** over lightweight pure-Rust SSH.

Spatial Agents turns your 3D Shared Space and physical room into a tactile, multi-window mission control for CLI coding agents (`agy`, `claude`, `codex`, `hermes`, etc.) running on a remote Linux workstation—without relying on high-bandwidth desktop video streaming.

---

## Highlights

- **3D Swarm Collaboration Orbit**
  - 25 custom 3D bot avatars and abstract core sculptures rendered directly inside the PICO Spatial canvas (`SwarmOrbit3DView`).
  - Assign agents across roles (Orchestrator + Architect, Developer, Tester, Reviewer, Researcher), switch models/providers, manage multiple workspaces, and watch live neural wire pulses when agents exchange messages.
- **Curved 3-Panel Spatial Cockpit**
  - Left-attached **Demo Showcase** (`+16°`) and right-attached **Stacked Terminal Deck** (`-16°`) anchored rigidly to the main Hub via PICO `Augment` containers so side windows follow the main board 1:1 and angle naturally toward you.
- **Multi-Terminal Task Stack**
  - Popped-out agent terminals consolidate cleanly into a single right-hand window with peeking card ledges, a horizontal 3D card carousel switcher, swipe-up-to-close gestures, and live ANSI terminal I/O.
- **Human-in-the-Loop Approvals & Spatial Modes**
  - Agents blocked on approval step forward along `+Z` for immediate attention.
  - Pop out a freestanding **3D Desk Orbit** (`SwarmOrbitDeskScreen`) or enter **Full Space Mixed Reality Mode** (`RoomModeStageScreen`) to pin agent dashboards onto physical walls and desks using `PlaneTrackingManager`, persistent `WorldTrackingManager` anchors, and directional spatial audio alerts.
- **Lightweight SSH Control Plane (`russh` + `herdr-core`)**
  - Pure-Rust `russh` JNI core (`arm64-v8a`) connects directly to `herdr-core` on your remote Linux host over LAN or Tailscale—zero extra open ports and minimal bandwidth.
- **Built-In Offline Demo Mode & Bilingual UI (`中文 / EN`)**
  - Runs out of the box without any remote host, featuring a guided showcase director, simulated multi-agent tasks, approval gates, and failure-retry flows, with instant Simplified Chinese / English switching.
- **PICO OS 6.3 Cloud Crystal Design System**
  - Follows native PICO OS 6.3 daylight frosted glass (`materialbackground = 1`), compositor-level eye-focus button capsules (`Modifier.spatialHoverEffect` + `SpatialHoverEffectGroup`), and a 2-layer 3D SDF launcher icon (*Gyro Crystal Core*).

---

## Architecture

```text
┌────────────────────────────────────────────────────────────────────┐
│                    PICO Space Pro (PICO OS 6.3)                    │
│                                                                    │
│  Shared Space (3D Desktop)          Full Space (Mixed VST Stage)   │
│  ├─ Main Hub + 3D Swarm Orbit       ├─ Plane & World Anchors       │
│  ├─ Left Showcase Augment (+16°)    └─ Wall/Desk-Pinned Agents     │
│  ├─ Right Terminal Stack (-16°)        + Spatial Audio Alerts      │
│  └─ Freestanding 3D Desk Orbit                                     │
│                         │                                          │
│                  AgentBackend API                                  │
│            ┌────────────┴────────────┐                             │
│            ▼                         ▼                             │
│    DemoAgentBackend          HerdrCoreBackend                      │
│   (Offline Simulation)    (Pure-Rust russh JNI Core)               │
└──────────────────────────────────────┼─────────────────────────────┘
                                       │ SSH (LAN / Tailscale)
                                       ▼
                     ┌─────────────────────────────────┐
                     │     Remote Linux Host           │
                     │  herdr-core (bidirectional API) │
                     │  ├─ agy / claude / codex / ...  │
                     │  └─ Multi-workspace PTY panes   │
                     └─────────────────────────────────┘
```

---

## Project Structure

```text
spatial-agents/
├── app/
│   └── src/main/
│       ├── java/com/spatialagents/app/
│       │   ├── backend/        # AgentBackend, DemoAgentBackend, HerdrCoreBackend, parsers, models
│       │   ├── spatial/        # Spatial audio, MR anchors, 3D scene helpers
│       │   ├── ssh/            # JNI bridge to Rust russh core & on-device host profiles
│       │   ├── terminal/       # ANSI terminal parser & buffer
│       │   └── ui/             # Hub, 3D Orbit, Terminal Stack, Demo Showcase, Room Mode, i18n
│       ├── jniLibs/arm64-v8a/  # Prebuilt libspatial_agents_core.so
│       └── res/                # 3D SDF launcher icon layers, drawables, themes
├── rust/
│   └── spatial_agents_core/    # Pure-Rust russh SSH client & JNI exports
├── blender_assets/             # Source .blend files for 25 bots, pod, and core sculptures
├── scripts/                    # Rust Android NDK build script & Blender asset generators
├── design/                     # Standalone interactive HTML mockups & presentation deck
└── vibelab.yaml                # PICO Vibe Lab release manifest
```

---

## Building & Running

### Prerequisites

- **JDK 17**
- **Android SDK** with `compileSdk = 35`, `minSdk = 35`, `targetSdk = 35`
- **PICO Spatial SDK `6.3.4`** (resolved automatically from Maven via `settings.gradle.kts`)
- **PICO Space Pro** headset connected over USB or wireless ADB for runtime testing

> A prebuilt `app/src/main/jniLibs/arm64-v8a/libspatial_agents_core.so` is included in the repository so Android Gradle builds work out of the box without needing the Rust toolchain or Android NDK.

### Run Unit Tests & Build APK

```bash
# Run Android unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease
```

### Install on PICO Space Pro

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Rebuild the Rust SSH Core (Optional)

If you modify `rust/spatial_agents_core/`, run tests and rebuild the `arm64-v8a` shared library (requires Rust + `aarch64-linux-android` target + Android NDK):

```bash
cd rust && cargo test --workspace
cd .. && ./scripts/build_rust.sh release
```

---

## Usage

### 1. Offline Demo Mode (No Host Required)
Launch **Spatial Agents** on PICO Space Pro and explore the built-in Demo Mode immediately—use the left **Demo Showcase** panel to trigger guided scenarios (multi-agent collaboration, approval gates, failure & retry, terminal card stack, and 3D desk orbit).

### 2. Live SSH Mode (`herdr-core`)
1. Install and run `herdr-core` on your remote Linux workstation (accessible over LAN or Tailscale via SSH).
2. Open the host connection dialog from the bottom bar in **Spatial Agents** and add your SSH profile (host, port, username, and key/password).
3. Switch from **Demo** to your live host to monitor workspaces, spawn/attach agents, inspect live terminals, and approve tasks directly in 3D space.

> All SSH connection profiles and private keys are stored strictly on-device and are never committed to the repository.

---

## Interactive Design Mockups

You can preview the Cloud Crystal UI architecture and interactions directly in a desktop browser:
- `design/spatial_agents_design.html` — Interactive spatial cockpit & multi-window design spec
- `design/presentation.html` — Project overview and interactive showcase

---

## Branches

- `main` — Primary development branch (full history + latest code)
- `vibelab-v0.0.1` — Snapshot branch corresponding to the published **PICO Vibe Lab `v0.0.1`** release
