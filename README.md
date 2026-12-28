cd ~/killing-antidote-android
cat << 'EOF' > README.md
# The Killing Antidote - Android ARM64

Native Android ARM64 port of **The Killing Antidote** (PC Steam, AppID `2254890`, Unreal Engine 4 DirectX 11) powered by an x86-64 -> ARM64 Cranelift JIT/AOT engine, clean-room Win64 runtime, DXVK-Native 2.7.1, and SGSR upscaling.

> **Legal Notice:** This repository and its APKs contain **zero copyrighted game files**. You must supply your own legally owned PC copy of *The Killing Antidote*.

## Features
- **Zero-Copy External Storage:** Auto-detects `/sdcard/Download/The Killing Antidote` and `/sdcard/TheKillingAntidote/Game` directly with no copying to `Android/data`.
- **1-to-1 Audited Win64 Compatibility:** Full IAT coverage across `TheKillingAntidote-Win64-Shipping.exe`, PhysX3/APEX/NvCloth DLLs, and `tbb12.dll`.
- **Custom Mobile Touch Controls:** Dedicated translucent metallic-glass HUD mapped 1-to-1 to PC KB&M controls with mobile-tuned camera look sensitivity and multi-touch aim/fire.
- **Unreal `.pak` Mod Manager:** In-place `.pak` <-> `.pak.disabled` toggling in `/sdcard/TheKillingAntidote/Mods/` (mapped to `Content/Paks/~mods`), supporting direct `.pak` and `.zip`/`.7z` archives.
- **Custom UE4 `Engine.ini` Graphics Panel:** Resolution scale, 30/45/60 FPS caps, Cloth Physics, AO, Volumetric Fog, Reflections, Shadows, Draw Distance, DLSS disabled, plus ADPF + Android GameMode integration.
- **Android 16 / 16 KB Page-Size Ready:** Built with `-Wl,-z,max-page-size=16384` and `SE64_JIT_TSO=2`.

## Setup
1. Place your legally owned PC copy of *The Killing Antidote* in `/sdcard/Download/The Killing Antidote` (or `/sdcard/TheKillingAntidote/Game`).
2. Install the APK from **GitHub Actions -> Artifacts** (`killing-antidote-android-aot-apk`).
3. Grant All Files Access when prompted, adjust graphics settings in the launcher, and tap **Play**.
4. Optional mods: drop `.pak` files into `/sdcard/TheKillingAntidote/Mods/` or import them via the in-app Mod Manager.

## Status
- **Build #1 (In Progress):** Initial bring-up and first-boot testing on Poco F7 (Snapdragon 8s Gen 4 / Adreno 825, Turnip Gen8, Android 16).

## Credits & License
Built on open-source runtime and translation components including Cranelift, DXVK, Qualcomm SGSR1, and upstream Win64 Android runtime work (`zwaetschge` / `shadow-of-the-tomb-raider-android` contributors). See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for full notices.
EOF

sed -i '3i Copyright (c) 2026 Lostforever07 (killing-antidote-android)' LICENSE
git rm -f README.de.md
git add README.md LICENSE
git commit -m "Docs: replace README for The Killing Antidote Android [skip ci]"
git push
