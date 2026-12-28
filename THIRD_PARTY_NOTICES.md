# Third-Party Notices

This repository contains clean-room runtime, launcher, build tooling, and AOT-compiler glue code licensed under the MIT License (see `LICENSE`). It is built on upstream MIT-licensed Android recompilation runtime work from `shadow-of-the-tomb-raider-android` and zwaetschge's `resident-evil-2-android` (Copyright (c) 2026 `shadow-of-the-tomb-raider-android` and `resident-evil-2-android` contributors) and adapted for *The Killing Antidote*. It contains **no** copyrighted game binaries or game assets.

Building the Android APK fetches and links the following open-source third-party projects:

## Cranelift (`cranelift-codegen`, `cranelift-frontend`)
- **Project**: Bytecode Alliance / Wasmtime - <https://github.com/bytecodealliance/wasmtime>
- **License**: Apache License 2.0 with LLVM Exception
- **Usage**: On-device precompiled AOT x86-64 to ARM64 code generation before guest entry.

## `iced-x86`
- **Project**: <https://github.com/icedland/iced>
- **License**: MIT License
- **Usage**: x86-64 instruction decoding for the on-device AOT compiler.

## DXVK 2.7.1
- **Project**: <https://github.com/doitsujin/dxvk> (pinned v2.7.1 commit `c3dd74be6baec53786d4e064a572185b70347a17`, fetched at build time with its pinned submodules)
- **License**: zlib/libpng License (Copyright (c) 2017 Philip Rebohle, 2019 Joshua Ashton, 2019 Robin Kertels, 2023 Jeffrey Ellison)
- **Usage**: Direct3D 11, D3D10, and DXGI translation layer over Vulkan, cross-compiled with Android WSI support.

## `libdisplay-info` (DXVK submodule)
- **License**: MIT License (Copyright (c) 2022 The libdisplay-info Contributors)
- **Usage**: EDID/display parsing linked into DXVK's WSI.

## Vulkan-Headers / SPIRV-Headers (DXVK submodules)
- **License**: Apache License 2.0 OR MIT (Khronos Group); SPIRV-Headers Khronos MIT-style license
- **Usage**: Build-time headers.

## MinGW-w64 DirectX Headers (DXVK native headers submodule)
- **License**: LGPL v2.1+ for the headers themselves (data-structure/macro headers; per LGPL v2.1 Section 5, using them does not make LGPL apply to this project)
- **Usage**: Direct3D/DXGI interface headers for the native build.

## SDL3 (3.2.12)
- **Project**: <https://github.com/libsdl-org/SDL>
- **License**: zlib License
- **Usage**: Android Activity/window lifecycle, touch/mouse/gamepad input, and audio playback.

## `libadrenotools`
- **Project**: <https://github.com/bylaws/libadrenotools>
- **License**: BSD-2-Clause License
- **Usage**: Custom Vulkan driver loading on Android (bundled and user-imported `.zip`/`.so` drivers).

## Mesa Turnip (Freedreno Vulkan Driver)
- **Project**: Mesa 3D (<https://gitlab.freedesktop.org/mesa/mesa>) / AdrenoToolsDrivers packaging
- **License**: MIT License
- **Usage**: Optional open-source Adreno Vulkan driver support.

## `stb_vorbis` / `stb`
- **Project**: <https://github.com/nothings/stb>
- **License**: MIT / Public Domain (Unlicense)
- **Usage**: Runtime utility headers.

## Upscaling & Frame Generation
- **Qualcomm Snapdragon Game Super Resolution (SGSR 1.0)**: BSD-3-Clause License (Qualcomm / SnapdragonGameStudios).
- **AMD FidelityFX FSR 1.0**: MIT License.
- **Win-FG**: MIT License (The412Banner, Adreno fixes credited to phforner0).
- **ZeroFG**: <https://github.com/hy300leosquizz-ctrl/ZeroFG> - Apache License 2.0 OR GPL-2.0-or-later (used under Apache-2.0).

## Noto Sans SemiBold
- **Project**: Google Noto Fonts
- **License**: SIL Open Font License 1.1 (`android/app/src/main/assets/fonts/NotoSans-OFL.txt`)
- **Usage**: Bundled font for launcher UI labels.

## Game Trademarks & Copyright
*The Killing Antidote* and its characters and assets are the property of MetalStar Studio. This is an independent, unofficial open-source compatibility project and is not affiliated with or endorsed by MetalStar Studio. You must own a legal PC copy of the game to supply the game files.

## Screenshots & Test Device
Screenshots in `docs/screenshots/` are the project author's own device captures showing the port running on Android (Poco F7 - Snapdragon 8s Gen 4 / Adreno 825, Android 16), included for documentation purposes only. No game assets are distributed in this repository.
