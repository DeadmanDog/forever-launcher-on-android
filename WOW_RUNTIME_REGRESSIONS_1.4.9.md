# Forever Launcher 1.4.9 · build 1131

The control run uses the 1.4.8 application source and new regression tests. Fixtures drive the real X server, HUD samplers, cache cleaner and downloader. The CDN tests use a local HTTP server and synthetic encoding data.

| # | Production path | Failure on 1.4.8 and correction | Regression case |
| --- | --- | --- | --- |
| 1 | `Keyboard.setKeyRelease` | Releasing either of two pressed Shift keys cleared Shift. The modifier stays active while another key for it is down. | `releasingRightShiftKeepsLeftShiftActive` |
| 2 | `Keyboard.setKeyRelease`, X11 `KeyRelease` | The single Shift release packet reported state 0. Wine now receives the state just before release, with its Shift bit set. | `shiftReleasePacketReportsTheStateBeforeRelease` |
| 3 | `Keyboard.onVirtualKeyEvent` | Releasing an ordinary on-screen key also released a physical Shift. A virtual keystroke releases only its own synthetic Shift when it is finished. | `anUnshiftedVirtualKeyUpDoesNotReleaseThePhysicalShift` |
| 4 | `Keyboard` lock modifiers | Num Lock cleared the moment the key was released. It now toggles on a fresh press and stays set through release. | `numLockPersistsAfterReleaseAndTogglesOnTheNextPress` |
| 5 | `GameTextPaste.pasteBlocking`, `XServer.injectPasteShortcut` | Quick Menu paste released a Ctrl key that the player was still holding. Paste now preserves pre-existing key state. | `quickMenuPasteDoesNotReleaseControlHeldByThePlayer` |
| 6 | `XServer.injectPointerMove` | Absolute touch moved outside Wine's active pointer confinement. Absolute motion now respects the same grab boundaries. | `absoluteTouchMoveHonorsWinePointerConfinement` |
| 7 | `XServer.injectPointerButtonPress`, `injectPointerButtonRelease` | Two calls for each transition emitted two XI2 raw presses and two releases. Only actual state transitions now emit raw events. | `duplicateMouseTransitionsSendOnlyOneRawPressAndRelease` |
| 8 | `InputDeviceManager.onPointerMove` | Motion disappeared during an owner-events grab when the window under the pointer had a different subscriber. Matching motion falls back to the grab window and grabbing client. | `aGrabberGetsMotionWhenOnlyAnotherClientSelectedThePointerWindow` |
| 9 | `InputDeviceManager.pointerChildOf` | A propagated motion packet named the deepest window instead of the direct child of the event window. Motion, buttons and keys now use the direct child. | `propagatedMotionNamesTheImmediateChildOfItsEventWindow` |
| 10 | `PresentPhase.setSource`, `VsyncFramePacer` | An old 6 ms phase delay remained after its renderer was retired. Changing the measurement source clears the old delay and the old sampler cannot re-publish it. | `retiringTheRendererClearsItsPhaseDelay` |
| 11 | `PresentExtension.setBackgroundListener` | A driver listener attached while the game was already in the background missed that state. Registration now replays the background state when the game is already in the background. | `lateDriverListenerReceivesTheCurrentBackgroundState` |
| 12 | `PresentIdleHolds.releaseAll` | A failing Idle callback stopped the shutdown drain with two holds still pending. All holds now get a release attempt before the error is reported. | `aFailingIdleCallbackDoesNotStrandOtherBuffersOnRendererShutdown` |
| 13 | `GpuBusyDelta.update` | Two repeated cumulative samples made the HUD permanently interpret that source as per-read counters. Identical samples no longer change counter mode. | `repeatedGpuBusySamplesDoNotSwitchCumulativeCountersToPerRead` |
| 14 | `GameGpuMemory.mappedBytes` | A mapping of the KGSL helper library was counted as GPU memory. The fixture read 20 KiB instead of the real 4 KiB of KGSL device mappings. | `mappedVramCountsTheKgslDeviceAndNotTheNamesakeJniLibrary` |
| 15 | `GameGpuMemory.bytes` | A readable zero total for one process stopped fallback to another process's mapped GPU memory. The sampler now proceeds to that fallback. | `emptyReadableKgslTotalsDoNotHideMappingsOfAnotherProcess` |
| 16 | `EnvVars.unescape` | A legacy Windows shader-cache path lost its backslashes when loaded. The parser now preserves literal Windows path separators and still accepts the canonical escaped format. | `aLegacySavedWindowsCachePathKeepsItsBackslashes` |
| 17 | `WowCacheCleaner.resolve` | Clearing the DXVK cache silently missed a Windows path with different letter case from the Android folder. The cleaner now follows Wine's case-insensitive lookup under the mapped drive. | `clearingTheDxvkCacheFollowsWinesCaseInsensitiveWindowsPath` |
| 18 | `WowClientDownloader.EncodingLookup.read` | Reading two ranges from one encoding chunk fetched the chunk mode twice. The mode is now fetched once per chunk during lookup. | `repeatedReadsInOneEncodingChunkDoNotMakeAnotherModeRequest` |
| 19 | `WowClientDownloader.EncodingLookup.read` | A read extending beyond the encoded data returned zero-filled bytes. An incomplete interval now fails explicitly. | `encodingLookupDoesNotInventZeroBytesPastTheDeclaredChunks` |
| 20 | `WowClientDownloader.parseConfig` | The encoding keys were treated as one string when separated by a tab. Build config fields now accept spaces and tabs. | `aTabBetweenBuildConfigKeysDoesNotMakeThemOneKey` |
| 21 | `WowClientDownloader.DownloadManifestCounter` | An empty download manifest was stuck in the tag-read state and failed as incomplete. A complete empty manifest reports zero files and zero bytes. | `anEmptyDownloadManifestHasZeroBytes` |

The pacing cases concern renderer retirement, a background transition and a failed buffer-release callback. The HUD cases correct the readings. Device frame times and FPS have yet to be measured with this APK.

## Local evidence

The four test classes are `WowInput149RegressionTest`, `WowPacing149RegressionTest`, `WowMetrics149RegressionTest` and `WowData149RegressionTest`.

BUILD SUCCESSFUL · modernRelease · 1392 tests in 277 suites · 0 failures, 0 errors, 0 skipped. Signed APK, 16 KiB alignment, runtime assets and coroutine service entry verified.
