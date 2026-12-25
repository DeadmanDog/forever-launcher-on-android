# Changelog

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
