# Sources of the bundled runtime components

## Bundled versions in 1.5.0

Proton 11 ARM64EC r35, VKD3D-Proton ARM64 r15, DXVK Vegas 3.1.1 r67, TurnRIP A840 1.1.50 and TurnRIP A850 test14. Exact package names and hashes are pinned in [tools/components.sha256](tools/components.sha256). The A850 package includes its compatibility and test14 source patches. The earlier component descriptions below record the project's upstream bases and include historical versions.

The app itself is fully in this repository (GPL-3.0). The runtime packages it bundles are large binaries, so they are not in git:
`tools/fetch_components.sh <folder>` copies them from a folder and checks them against `tools/components.sha256`.

For every component that we build or modify, the corresponding source is kept as a `*-source.tar.xz` package and is provided
on request: open an issue in this repository. Each source package has a `SOURCE-README.md` with the upstream
base, our changes and the build steps. `tools/package_runtime_sources.py` makes these packages from the work trees.

## Proton 11 ARM64EC r31
- **License:** LGPL-2.1-or-later (Wine); `ntsync-android` LGPL-3.0.
- **Base:** the community Proton 11 ARM64EC build of the WoW Forever RP6 bundle, from
  [The412Banner/proton-wine@e5fa703](https://github.com/The412Banner/proton-wine/tree/e5fa703ed7f7329e20d7ede481ab185cf8b1a8b2)
  plus an ARM64 copied-syscall fix and an NLS fallback allocation patch, built for Android (bionic).
- **Our changes:**
  - Unix side (`ntdll.so`, `wineserver`) rebuilt with:
    - CPU identity variables;
    - an ntsync fast path backed by `ntsync-android` (a userspace ntsync for Android);
    - wineserver request statistics.
  - `mf.dll` rebuilt without the `evr` delay import.
  - Windows modules that WoW never loads removed, with their registry entries:
    - OpenGL and media chains;
    - Direct3D 9/10, DirectWrite, XAudio 2.8/2.9, DXVA2 and more.
- **Source:** `proton-11.0-arm64ec-r31-source.tar.xz`. The other Windows modules are the unmodified binaries of the base build.
- **ntsync-android:** our modified copy of [joshuatam/ntsync-android](https://github.com/joshuatam/ntsync-android)
  (LGPL-3.0-only) is in this repository, [`third_party/ntsync-android`](third_party/ntsync-android/MODIFIED-BY-WOW-FOREVER.md).

## VKD3D-Proton r10
- **License:** LGPL-2.1-or-later.
- **Base:** [HansKristian-Work/vkd3d-proton](https://github.com/HansKristian-Work/vkd3d-proton) 3.0.1, built for Windows ARM64.
- **Our changes (r3–r10):**
  - pipeline fallback compiles;
  - fence, query and out-of-memory fixes;
  - disk-cache recovery;
  - the upstream WoW MSAA workaround extended to the ARM64 client names;
  - five upstream fixes ported (Turnip queue waits, fence order, depth/stencil barriers, copy regions, a sparse leak).
- **Source:** `vkd3d-proton-arm64-r10-source.tar.xz`.

## TurnRIP 1.1.20
- **License:** MIT (Mesa).
- **Base:** Mesa Turnip `turnip/gen8` for Adreno 8xx, as built by [arusiasotto](https://github.com/arusiasotto/wow-forever-a840)
  from [whitebelyash/mesa-unified](https://github.com/whitebelyash/mesa-unified).
- **Our changes:**
  - KGSL GPU power modes and frequency floor;
  - adaptive wait boost and an ADPF session;
  - frame statistics;
  - A8xx community fixes and later bug fixes.
- **Source:** `turnrip-a840-1.1.20-source.tar.xz`.

## DXVK Vegas r63 (DXVK 3.1.1)
- **License:** zlib/libpng (DXVK).
- **Base:** [VEGAS](https://github.com/isygold/Vegas-Private) by isygold, an Adreno-tuned DXVK fork (via GPLAsync) of
  [doitsujin/dxvk](https://github.com/doitsujin/dxvk).
- **Our changes:**
  - hybrid GPL/async pipeline work;
  - a GPU identity persona and a VRAM cap;
  - pacing hooks and fixes;
  - for r63, the same layer ported onto DXVK 3.1.1.
- **Source:** not published; the zlib license does not require it. VEGAS itself is released under zlib/libpng by its author
  (LICENSE: "Copyright (c) 2026 Israel Agboola"), so its use and redistribution need no separate permission; our builds are
  altered versions and are marked as such (Vegas r63, "wow-arm64-hybrid-gamenative").

## Vulkan wrapper
- **License:** MIT.
- [leegao/mesa-wrapper-CI](https://github.com/leegao/mesa-wrapper-CI) commit `e03c3486fcda`, unmodified apart from removed
  debug information.

## Other assets
- `pulseaudio-gamenative-20260919.tzst` and the PulseAudio libraries in `jniLibs` are GameNative's builds, used unmodified.
- `imagefs_bionic.txz` is GameNative's bionic image, slimmed by us (without command-line
  programs; what is left is listed in `THIRD_PARTY_NOTICES`). `container_pattern_common.txz` is only an empty folder skeleton (no
  Microsoft fonts, no Winlator helpers).
- `libwowexec.so`, the exec/W^X shim of the Wine processes, is built from `app/src/main/cpp/wowexec/wow_exec.c` in this
  repository (GPL-3.0). GameNative's closed `libredirect.so` is not shipped.
- The DX12 driver probe `wow-driver-probe.exe` is built from `tools/diagnostics/wow-driver-probe.c` in this repository.

### Optional Gamescope Android display backend

GameNative app snapshot: `44e92bc98aa66d3ce29abf4b6f22c69029c1cccb` at https://github.com/utkarshdalal/GameNative . Android Gamescope port: `0cb97886e9ab4b0aea8255f9a07ba92fafdaa44b` at https://github.com/GameNative/gamescope . Native bridge and runtime archive origins/pins are recorded in THIRD_PARTY_NOTICES and tools/verify_gamescope_payload.py. Native payloads are upstream prebuilt binaries; Java/Kotlin bindings, startup/input/session integration and regression tests are in this source tree.

## Gamescope XRandR client library (2026-11-06)

`app/src/main/assets/gamescope-libs/libXrandr.so`: unmodified Termux aarch64 libxrandr1.5.5, SHA25686384babd4bbd1276949025b86b77d3ee44e4553d635995540db49563b0301c8. Local provenance: WoW-Proton-build/bionic-unix-api28/termux-reference-20260218 (dpkg status and copyright retained in diagnostics evidence). Upstream sources: https://gitlab.freedesktop.org/xorg/lib/libxrandr and Termux packaging https://github.com/termux/termux-packages/tree/master/x11-packages/libxrandr . Its unsuffixed X11 dependencies match the Gamescope payload. Copied by the existing staged Gamescope installer; no Wine/DXVK/driver component replacement. License included at assets/licenses/gamescope-libXrandr.txt.
