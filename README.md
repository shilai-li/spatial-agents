# Spatial Agents

> Native spatial command center for AI coding agents on **PICO OS 6.3 (PICO Space Pro)**, built with **PICO Spatial SDK 6.3.4**, Jetpack Compose, and **`herdr-core`** over lightweight pure-Rust SSH.

Spatial Agents turns your 3D Shared Space Mixed Reality workspace into a tactile, multi-window mission control for CLI coding agents (`agy`, `claude`, `codex`, `hermes`, etc.) running on a remote Linux workstation—without relying on high-bandwidth desktop video streaming.

---

## Highlights

- **3D Orchestrator Auto-Link Agent Graph (`AgentGraph3DView`)**
  - **Step 1 — Choose Your Agents:** Tap or drag 1–4 specialist agents (Researcher, Architect, Builder, QA Tester, Reviewer) onto the open spatial graph canvas beside the root **Orchestrator**. Long-press any chip to switch runtimes or models.
  - **Step 2 — Give Any Goal:** Type, pick a scenario, or dictate a goal via Voice—the **Orchestrator** (`OrchestratorAutoLinker`) inspects only the agents you chose and dynamically grows **3D optical-fiber Bezier links** (parallel fan-outs, sequential handoffs, automatic `fail -> retry` self-heal loops when Builder + QA coexist, and `+40dp Z` Human Approval Gates).
- **Physical 3D Cards & Roof-Perched 3D Bots**
  - Cards float in stepped stereo depth (`+14dp` Done, `+16dp` Standby, `+26dp` Active, `+28dp` Root Orchestrator, `+40dp` Review Gate) with projected soft ground shadows on the `z = 0` glass plane, subtle inward `rotate3D` cockpit angling (`±5.5°`), compositor-level 90 Hz eye-gaze hover pop, and thin procedural rounded 3D crystal backing slabs (`MeshResource.createBox`).
  - 25 swappable 3D GLB bot avatars perch strictly above each card's top border—preventing text occlusion while staying tappable in 3D with parabolic leaps and spinning approval beacons.
  - 3D optical-fiber links and travelling photon beads route port-to-port at `+4dp` strictly behind all cards.
- **Curved 3-Panel Spatial Cockpit (Pure Shared Space MR)**
  - **Left Curved Wing (`+14°` `HubLeftDockAugment`):** Clean **Workspaces-only** switcher (add remote folders or long-press to close; switches to Demo Showcase presets when toggled in Demo Mode).
  - **Right Curved Wing (`-16°` `HubRightDockAugments`):** Stacked multi-agent inspector with **Changes (Git Diff)**, **Timeline**, and **Live ANSI Terminal** tabs, swipe gestures, and 1-tap slash commands.
  - **Bottom Floating Bar (`HubControlAugment`):** Anchored outside the bottom window edge (`Demo / Live SSH`, `Host`, `Bot Studio`, `Quota`, `3D Sound`, `中文 / EN`).
- **3D Quota Capsules & Directional Spatial Audio**
  - Pop out the **3D Quota Window** (`AccountQuotaScreen`) in Shared Space Mixed Reality with live usage guardrails and directional 3D spatial audio alerts for approval gates and errors.
- **Lightweight SSH Control Plane (`russh` + `herdr-core`)**
  - Pure-Rust `russh` JNI core (`arm64-v8a`) connects directly to `herdr-core` on your remote Linux host over LAN or Tailscale—zero extra open ports and minimal bandwidth.
- **Built-In Offline Demo Mode & Bilingual UI (`中文 / EN`)**
  - Runs out of the box without any remote host, featuring a guided showcase director, simulated multi-agent auto-linking, approval gates, and failure-retry flows, with instant Simplified Chinese / English switching.
- **PICO OS 6.3 Cloud Crystal Design System**
  - Follows native PICO OS 6.3 daylight frosted glass (`materialbackground = 1`), compositor-level eye-focus button capsules (`Modifier.spatialHoverEffect` + `SpatialHoverEffectGroup`), and a 2-layer 3D SDF launcher icon (*Gyro Crystal Core*).

---

## Architecture

```text
┌────────────────────────────────────────────────────────────────────┐
│                    PICO Space Pro (PICO OS 6.3)                    │
│                                                                    │
│  Shared Space Mixed Reality (3D Desktop)                           │
│  ├─ Main Hub: 3D Auto-Link Agent Graph + Voice Control             │
│  ├─ Left Curved Wing (+14°): Workspaces Switcher (or Demo Presets) │
│  ├─ Right Curved Wing (-16°): Changes Diff, Timeline & Live PTY    │
│  └─ 3D Quota Window + Directional Spatial Audio                    │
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
│       │   ├── backend/        # AgentBackend, OrchestratorAutoLinker, Demo/HerdrCore, diffs
│       │   ├── spatial/        # AgentGraph3DScene, 3D bots, optical fibers, crystal slabs, audio
│       │   ├── ssh/            # JNI bridge to Rust russh core & on-device host profiles
│       │   ├── terminal/       # ANSI terminal parser & buffer
│       │   ├── voice/          # Bilingual EN/ZH voice command router & SpeechRecognizer driver
│       │   └── ui/             # AgentHubScreen, 3D Graph Canvas, Left/Right Wings, Quota, i18n
│       ├── jniLibs/arm64-v8a/  # Prebuilt libspatial_agents_core.so
│       └── res/                # 3D SDF launcher icon layers, drawables, themes
├── rust/
│   └── spatial_agents_core/    # Pure-Rust russh SSH client & JNI exports
├── blender_assets/             # Source .blend files for 25 bots, pod, and core sculptures
├── scripts/                    # Rust Android NDK build script & Blender asset generators
└── design/                     # Standalone interactive HTML design showcase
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
Launch **Spatial Agents** on PICO Space Pro in Demo Mode:
1. Tap or drag specialist agents in **Step 1 · Agents** onto the open 3D canvas beside the root **Orchestrator**.
2. Tap a quick scenario, use **Voice**, or type any goal in **Step 2 · Goal**, then tap **Link & Run** to watch the Orchestrator grow 3D optical-fiber edges and lift any approval gate to `+40dp`.
3. Tap any card or 3D bot to inspect **Changes (Diff)**, **Timeline**, and **Live Terminal** in the curved right wing, or open **Demo** in the header to trigger guided showcase presets.

### 2. Live SSH Mode (`herdr-core`)
1. Install and run `herdr-core` on your remote Linux workstation (accessible over LAN or Tailscale via SSH).
2. Open the host connection dialog from the bottom bar in **Spatial Agents** and add your SSH profile (host, port, username, and key/password).
3. Switch from **Demo** to **Live SSH** to manage workspaces, spawn/attach agents, inspect live terminals, and approve tasks directly in 3D space.

> All SSH connection profiles and private keys are stored strictly on-device and are never committed to the repository.

---

## Interactive Design Showcase

You can preview the Cloud Crystal UI architecture, 3D Auto-Link Agent Graph, and 3D card depth effects directly in a desktop browser:
- `design/spatial_agents_graph_view_showcase.html` — Interactive 3D Auto-Link Agent Graph & 3D Card Effects showcase

---

## License

Licensed under the [MIT License](LICENSE).
