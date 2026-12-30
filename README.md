<p align="center">
  <img src="android/app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png" width="160" alt="The Killing Antidote Android Icon" />
</p>

<h1 align="center">The Killing Antidote Android</h1>

<p align="center">
  Native ARM64 Android port of <strong>The Killing Antidote</strong> (PC / DirectX 11, Unreal Engine 4) with on-device AOT compilation, DXVK 2.7.1, custom touch controls, and controller support.
</p>

<p align="center">
  <a href="https://github.com/Lostforever07/killing-antidote-android/releases"><img src="https://img.shields.io/github/v/release/Lostforever07/killing-antidote-android?style=flat-square&color=dc383a" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Platform-Android%20ARM64-3ddc84?style=flat-square" alt="Android ARM64" />
  <img src="https://img.shields.io/badge/Graphics-Vulkan%20%2F%20DXVK%202.7.1-blue?style=flat-square" alt="DXVK 2.7.1" />
  <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="MIT License" />
</p>

> **No game files are included.** You must supply your own legal PC copy of *The Killing Antidote* (available on [Steam](https://store.steampowered.com/app/2254890/The_Killing_Antidote/) by MetalStar Studio). On first launch, the app compiles your local PC executable directly on your phone into an ARM64 cache.

## Screenshots

| | |
| :---: | :---: |
| <img src="docs/screenshots/tka_01.png" width="420" alt="Character Detail 60 FPS" /> | <img src="docs/screenshots/tka_02.png" width="420" alt="Lab Doorway 59 FPS" /> |
| <img src="docs/screenshots/tka_03.png" width="420" alt="Red Corridor 60 FPS" /> | <img src="docs/screenshots/tka_04.jpg" width="420" alt="Gameplay Vault 60 FPS" /> |

## Key Features

- **Native ARM64 Performance**: Full on-device ahead-of-time (AOT) compilation with zero JIT stutter during gameplay and no Wine/Box64 container setup.
- **Modern Vulkan Graphics**: Powered by DXVK 2.7.1 with a built-in custom Vulkan driver manager (Turnip / PanVK / System driver), SGSR1 & FSR1 upscaling, TAA / FXAA anti-aliasing, and optional frame generation.
- **Mobile-First Controls**: Custom translucent touch HUD with 1:1 touch-look camera, hybrid menu navigation, draggable/collapsible layout editor, and automatic hiding when a Bluetooth/USB controller is connected.
- **In-Game Quick Sidebar**: Press the Android Back button in-game to adjust touch controls, camera sensitivity, performance HUD, or send ESC without leaving your session.
- **Mod & Save Support**: Zero-copy `.pak` mod loader (`Mods/` folder) and automatic local save management.

## Requirements & Compatibility

- **Recommended (Primary Target)**: Snapdragon (Adreno 6xx / 7xx / 8xx) with a Turnip driver, 8 GB+ RAM (12 GB recommended), Android 11+ ARM64.
- **Experimental (MediaTek / Mali)**: Requires a custom PanVK driver (tested with `FristOneRR v4.0.1`, Mesa 27.0.0). Stock Mali system drivers do not expose required Vulkan 1.3 / BCn features for DXVK 2.7.1.
- **Supported Game Version**: *The Killing Antidote* **v0.6.3e** (Steam build `22848365`, DirectX 11 PC version). Other DX11 PC builds may also compile and boot, though `v0.6.3e` is the tested baseline.

## Tested Devices

| Device | SoC / GPU | Driver | Settings | Performance |
| :--- | :--- | :--- | :--- | :--- |
| **Poco F7** (12 GB) | Snapdragon 8s Gen 4 / Adreno 825 | Turnip Gen8 (Patched V41) | 540p + SGSR1, Performance (Low), TAA | **57-59 FPS** normal areas, **46-53 FPS** heavy rooms (0 crashes across 14,400+ frames) |
| **Infinix X6870** (8 GB) | Dimensity 7300 / Mali-G615 MC2 | PanVK (`FristOneRR v4.0.1`, Mesa 27.0.0) | 540p + SGSR1, Performance (Low), Frame Gen Off | **Experimental**: boots & plays at **22-23 FPS** (long first shader compile; occasional loading crash on 8 GB Mali) |

## Quick Setup

1. Install the latest APK from [Releases](https://github.com/Lostforever07/killing-antidote-android/releases).
2. Copy your legal PC installation folder of *The Killing Antidote* onto your phone's internal storage (e.g. `/sdcard/TheKillingAntidote/`).
3. Open the app, tap **PLAY** (or **STORAGE**), and select your game folder containing `TheKillingAntidote-Win64-Shipping.exe`.
4. *(Recommended)* In **PERFORMANCE**:
   - **Snapdragon / Adreno**: Import a Turnip driver, use the **Performance (Low)** preset, **TAA**, and **540p + SGSR1** for near-60 FPS gameplay.
   - **MediaTek / Mali (Experimental)**: Import a PanVK driver (`FristOneRR v4.0.1`), use **Performance (Low)**, and keep **Frame Gen: Off**.
5. Tap **PLAY**. First launch takes a couple of minutes to build the local ARM64 AOT cache; subsequent launches load much faster.

## Credits & Legal

- *The Killing Antidote* is developed and published by **MetalStar Studio**. This is an independent, non-commercial compatibility port and is not affiliated with MetalStar Studio.
- Built on clean-room open-source components (Cranelift, DXVK 2.7.1, SDL3, libadrenotools, and upstream Android porting work). See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`LICENSE`](LICENSE) for full attributions and licensing.
