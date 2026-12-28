<p align="center">
  <img src="android/app/src/main/res/drawable-nodpi/tka_logo.png" width="420" alt="The Killing Antidote" />
</p>

<h1 align="center">The Killing Antidote - Android ARM64</h1>

<p align="center">
  Native ARM64 Android port of <strong>The Killing Antidote</strong> (PC Steam, DirectX 11).
</p>

> **Notice:** This repository and its releases contain no game assets or copyrighted files. You must provide your own legally owned PC copy of *The Killing Antidote*.

## Architecture
- **Execution:** x86-64 to ARM64 Cranelift JIT/AOT engine (`SE64_JIT_TSO=2`) with a clean-room Win64 runtime.
- **Graphics:** DXVK-Native 2.7.1 (DirectX 11 to Vulkan) with Qualcomm SGSR spatial upscaling and Android ADPF / GameMode integration.
- **Compatibility:** Full Win64 IAT coverage for `TheKillingAntidote-Win64-Shipping.exe`, PhysX3 / APEX / NvCloth, and `tbb12.dll`.
- **Android 16 Ready:** 16 KB ELF page alignment (`-Wl,-z,max-page-size=16384`).

## Features
- **Graphics Configuration:** In-launcher UE4 `Engine.ini` tuning for resolution scale, 30/45/60 FPS caps, cloth physics, ambient occlusion, volumetric fog, reflections, shadows, and draw distance.
- **Touch Controls:** Custom HUD mapped to PC keyboard and mouse controls with mobile-tuned camera sensitivity and multi-touch aim/fire.
- **Mod Manager:** Built-in Unreal `.pak` manager supporting `.pak`, `.zip`, and `.7z` imports with instant enable/disable toggling.

## Usage
1. Place your PC copy of *The Killing Antidote* in `/sdcard/Download/The Killing Antidote` or `/sdcard/TheKillingAntidote/Game`.
2. Download and install the APK from **Actions -> Artifacts**.
3. Grant storage access, configure graphics options in the launcher, and launch the game.

## Build Status
- **Target Device:** Poco F7 (Snapdragon 8s Gen 4 / Adreno 825, Turnip Gen8, Android 16).
- **Current Stage:** Initial bring-up (Build #1).

## Credits & License
Licensed under the [MIT License](LICENSE). Built with Cranelift, DXVK, Qualcomm SGSR1, and upstream Win64 Android runtime work (`zwaetschge` / `shadow-of-the-tomb-raider-android` contributors). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party licenses.
