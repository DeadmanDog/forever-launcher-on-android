# Forever Launcher 1.4.7 regression report

All ten cases below failed on 1.4.6 and passed on 1.4.7. The checks exercise the launcher, display and download code used at runtime.

| # | Source | Reproduction and fix |
| --- | --- | --- |
| 1 | `WowRuntimeTuning.kt`, `appPacing` | On DX11, a saved `VKD3D_FRAME_RATE=45` handed pacing control to the API limiter. Only settings for the active graphics API now affect the decision. |
| 2 | `WowRuntimeTuning.kt`, `apply` | With a 30 FPS runtime cap and a 60 FPS DX12 cap, the driver got a 60 FPS target. The driver now receives the effective frame target. |
| 3 | `PresentPhaseAlign.java`, `update` | After renderer recreation and a switch from 60 Hz to 120 Hz, a reused sample ID kept the 8,833,334 ns delay, which exceeded the new 8,333,333 ns period. A change in the period now triggers a new alignment calculation. |
| 4 | `InputTransform.java`, `ViewTransformation.java`, `VulkanRenderer.java` | When fitting 1280×720 into 2688×1216, guest x=320 mapped back to 320.0658. Input now follows the compositor's fractional rectangle or the scanout's rounded rectangle. |
| 5 | `WowCasc.kt`, `readIndex` | Repair treated a missing committed index as empty. It now stops before writing and preserves the active index state. |
| 6 | `WowCasc.kt`, `addExisting` | An entry that extended 12 bytes past the end of a truncated archive was counted as downloaded. Each stored entry is now checked against the archive's actual size. |
| 7 | `WowGameDataDownloader.kt`, `verify` | A damaged BLTE chunk passed validation when its header was intact. The downloader now checks each chunk's size and checksum before writing to CASC. |
| 8 | `WowClientDownloader.kt`, `Cdn.fetch` | The first CDN mirror ignored a byte-range request and sent a full archive with HTTP 200. The downloader now checks for the requested 206 response and tries another mirror when needed. |
| 9 | `WowGameDataDownloader.kt`, `download` | A download cancelled before preparation still tried to read build metadata. Cancellation is now checked before preparatory work and between its stages. |
| 10 | `WowGameConfig.kt`, `prepare` | A fresh `Config.wtf` omitted the selected second WoW account. The selected account is now applied whether the config is being created or updated. |

The checks are in `WowRuntimeRoundRegressionTest`, `WowPointerRoundRegressionTest` and `WowPacingRoundRegressionTest`. The signed `modernRelease` APK passed 1,349 unit tests across 269 suites. Device FPS and frame times have yet to be measured for this build.
