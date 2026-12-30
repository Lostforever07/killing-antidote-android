<p align="center">
  <img src="android/app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png" width="160" alt="The Killing Antidote Android Icon" />
</p>

<h1 align="center">The Killing Antidote Android</h1>

<p align="center">
  Native ARM64 Android port of <strong>The Killing Antidote</strong> (PC / Unreal Engine 4.27, DirectX 11).<br />
  On-device AOT compilation, DXVK 2.7.1, Turnip/PanVK driver support, and native touch + gamepad controls.
</p>

<p align="center">
  <a href="https://github.com/Lostforever07/killing-antidote-android/releases"><img src="https://img.shields.io/github/v/release/Lostforever07/killing-antidote-android?style=flat-square&color=dc383a" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Platform-Android%20ARM64-3ddc84?style=flat-square" alt="Android ARM64" />
  <img src="https://img.shields.io/badge/Graphics-Vulkan%20%2F%20DXVK%202.7.1-blue?style=flat-square" alt="DXVK 2.7.1" />
  <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="MIT License" />
</p>

> **No game files are included.** You need your own legal PC copy of *The Killing Antidote* from [Steam](https://store.steampowered.com/app/2254890/The_Killing_Antidote/). The app compiles your local Windows executable into an ARM64 cache directly on your phone.

## Screenshots

| | |
| :---: | :---: |
| <img src="docs/screenshots/tka_01.png" width="420" alt="Character Detail 60 FPS" /> | <img src="docs/screenshots/tka_02.png" width="420" alt="Lab Doorway 59 FPS" /> |
| <img src="docs/screenshots/tka_03.png" width="420" alt="Red Corridor 60 FPS" /> | <img src="docs/screenshots/tka_04.jpg" width="420" alt="Gameplay Vault 60 FPS" /> |

## How It Works

Instead of running inside a Wine or Box64/FEX container, this APK translates and runs the PC build natively on Android:

- **On-device ARM64 AOT**: Your local `TheKillingAntidote-Win64-Shipping.exe` is compiled ahead-of-time on first launch using Cranelift and cached on storage, eliminating JIT stutter during gameplay.
- **DXVK 2.7.1 + Custom Vulkan Drivers**: Translates DX11 directly to Vulkan with a built-in driver manager for Turnip and PanVK, paired with SGSR1/FSR1 upscaling, TAA/FXAA, and Android ADPF frame pacing.
- **Touch, Gamepad & Mods**: Includes 1:1 touch-look controls with a layout editor, automatic switch to Bluetooth/USB controllers when connected, and zero-copy `.pak` mod loading from your `Mods/` folder.

## Tested Devices

| Device | SoC / GPU | Driver | Settings | Performance |
| :--- | :--- | :--- | :--- | :--- |
| **Poco F7** (12 GB) | Snapdragon 8s Gen 4 / Adreno 825 | Turnip Gen8 (Patched V41) | 540p + SGSR1, Performance (Low), TAA | **57-59 FPS** normal areas, **46-53 FPS** heavy rooms (0 crashes across 14,400+ frames) |
| **Infinix X6870** (8 GB) | Dimensity 7300 / Mali-G615 MC2 | PanVK (`FristOneRR v4.0.1`, Mesa 27.0.0) | 540p + SGSR1, Performance (Low), Frame Gen Off | **Experimental**: boots & plays at **22-23 FPS** (slow initial shader compile; occasional loading crash on 8 GB Mali) |

## Requirements

- **Recommended**: Snapdragon (Adreno 6xx / 7xx / 8xx) with a Turnip driver, 8 GB+ RAM (12 GB ideal), Android 11+ ARM64.
- **Mali / MediaTek (Experimental)**: Requires a custom PanVK driver (tested with `FristOneRR v4.0.1`). Stock Mali system drivers do not expose the Vulkan 1.3 and BCn texture features required by DXVK 2.7.1.
- **Game Version**: Tested and tuned on **v0.6.3e** (Steam build `22848365`, DX11 PC version). Other DX11 builds may also boot, though `v0.6.3e` is recommended.

## Setup

1. Grab the latest APK from [Releases](https://github.com/Lostforever07/killing-antidote-android/releases).
2. Copy your PC installation folder of *The Killing Antidote* to your phone's internal storage (for example `/sdcard/TheKillingAntidote/`).
3. Open the app, tap **STORAGE**, and select the folder containing `TheKillingAntidote-Win64-Shipping.exe`.
4. Open **PERFORMANCE** and pick your driver:
   - **Snapdragon**: Import a Turnip driver, set preset to **Performance (Low)**, **TAA**, and **540p + SGSR1**.
   - **Mali (Experimental)**: Import a PanVK driver (`FristOneRR v4.0.1`), use **Performance (Low)**, and keep **Frame Gen: Off**.
5. Tap **PLAY**. First launch takes a couple of minutes to build the local ARM64 AOT cache; later launches boot much faster.

## Credits & Legal

- *The Killing Antidote* is developed and published by **MetalStar Studio**. This is an independent, non-commercial compatibility port and is not affiliated with MetalStar Studio.
- Built on clean-room open-source components (Cranelift, DXVK 2.7.1, SDL3, libadrenotools, and upstream Android porting work). See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`LICENSE`](LICENSE) for full attributions and licensing.
