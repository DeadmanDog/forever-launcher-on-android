# Changelog

## Forever Launcher 1.5.0

**Verified bug fixes since 1.4.7: 42.** Forty-one affect WoW launch or runtime, and one affects the launcher updater.

- **Frame pacing and presentation:** corrected refresh-period estimation and 24 FPS cadence around 120 Hz, applied the active frame target before creating the Android Surface, and cleared stale pacing state on renderer changes.
- **Input:** fixed overlapping modifier keys, Num Lock, clipboard paste, Wine pointer confinement, and duplicate or misrouted X11 pointer events.
- **HUD:** corrected low-FPS reporting after sampling gaps and retained valid KGSL clock, usage and memory readings.
- **Launch and game data:** fixed region and build metadata handling, preserved valid CASC state during recovery, validated manifest reads and downloads, and resolved Windows shader-cache paths.
- **Launcher updates:** incomplete update downloads no longer appear ready to install.

**New feature.** Gamepad input hides the WoW cursor. Mouse, touch and mouse-mapped analog input show it again. Pointer warps requested by the game preserve the current visibility state.

**Device support.** RedMagic 12 Pro (Adreno 850) uses its own bundled TurnRIP A850 Compatibility driver. RedMagic 11 Pro (Adreno 840) uses its bundled TurnRIP A840 driver. The runtime packages are carried forward from 1.4.7.

**Validation.** The signed `modernRelease` build passed 1,396 JVM tests. The 42 fixes are documented in the [1.4.8 regression report](WOW_RUNTIME_REGRESSIONS_1.4.8.md) and [1.4.9 regression report](WOW_RUNTIME_REGRESSIONS_1.4.9.md), with 43 regression cases that failed before the fixes and passed afterward. Device validation for 1.5.0 is pending.

## Forever Launcher 1.4.7

### Frame pacing and input

- DX11 and DX12 use their own saved frame caps. A cap saved for the inactive API no longer changes which limiter controls pacing.
- The GPU driver receives the frame target actually in force when the app and graphics API caps differ.
- Phase alignment recalculates its delay when the display refresh period changes.
- Touch and pointer coordinates follow the destination rectangle used by the compositor or direct scanout.

### Game data and launch

- Repair stops when CASC reports a committed index that is missing, preserving the existing index state.
- The launcher detects truncated CASC entries and validates BLTE chunks before writing them to disk.
- Range downloads retry another mirror when a CDN sends a complete archive instead of the requested bytes.
- A cancelled background download stops before reading build information or starting more network work.
- The initial game configuration uses the selected WoW account.

### Since 1.4.0

- Client file verification and repair use the installed build and region. Repair preserves valid CASC indexes.
- The display pacer, X11 output and HUD sampling received additional fixes.
- Adreno 850 bundles TurnRIP A850 Compatibility test14. This is the driver's revision name.

All ten targeted regression checks passed. The signed `modernRelease` build passed 1,349 unit tests. See [the regression report](WOW_RUNTIME_REGRESSIONS_1.4.7.md) for the individual checks.
