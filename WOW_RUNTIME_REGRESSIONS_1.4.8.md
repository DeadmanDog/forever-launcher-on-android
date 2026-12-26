# Forever Launcher 1.4.8 · build 1130

The comparison starts from the archived 1.4.7 / build 1129 source. Tests exercise real production methods with local filesystem fixtures, synthetic frame timestamps and loopback HTTP. The 22 regression cases cover 20 WoW launch and runtime defects plus one defect in the launcher updater. The two file-type cases share one report entry.

| # | Production path | Reproduction and correction | Regression case |
| --- | --- | --- | --- |
| 1 | `VsyncPacingCore.learnPeriod` | One 5 ms callback reduced a steady 16.67 ms period estimate to 5.56 ms. A single isolated low sample no longer normalizes the entire window to that value. | `aSingleShortCallbackCannotPoisonTheNextSixteenRefreshes` |
| 2 | `VsyncPacingCore.snap` | At 119.88 Hz, a 24 FPS target sometimes released after four refreshes where the cadence should be one release every five. The snap rule now covers the higher whole divisors. | `twentyFourFpsStaysLockedToEveryFifthRefreshAt119Point88Hz` |
| 3 | `WowRuntimeTuning.surfaceTarget` | With a saved 60 FPS DX12 cap and a 30 FPS runtime cap, the first Android Surface rate request was 60. Surface creation now uses the same effective cap as live updates. | `surfaceStartsWithTheActualLowerFrameLimit` |
| 4 | `FrameTimeStats.reading` | A 480 ms gap with no reader made a steady 62.5 FPS trace report 2.02 FPS as its 0.1% low. Renewing a recording starts with a fresh timestamp. | `reopeningHudDoesNotCountTheUnobservedIntervalAsAFrame` |
| 5 | `HardwareClockSampler.counterMHz` | A repeated shared KGSL sample erased a valid 800 MHz reading. The prior measurement stays available until a new timestamp arrives. | `aSharedKgslSampleDoesNotClearTheMeasuredClock` |
| 6 | `WowGameConfig.renderScalePerApi` | Switching APIs restored a persisted `NaN` render scale into Config.wtf. The saved value is now checked against the same limits as the current value. | `rememberedScaleWithInvalidValueDoesNotReplaceCurrentRenderScale` |
| 7 | `WowGameConfig.prepare` | A tab-delimited beta configuration carried over the beta agent ID and quest cache metadata. The migration recognizes normal configuration whitespace and keeps unrelated settings. | `classicBetaConfigWithTabsDropsTheOldProductAndQuestCache` |
| 8 | `WowClientDownloader.activeBuild`, `region`, `upsertBuildInfo` | A UTF-8 BOM hid the Branch column of a Windows-authored file, so an EU installation could fall back to another region. The build metadata reader and writer recognize that header. | `bomInWindowsBuildInfoDoesNotHideTheInstalledEuRegion` |
| 9 | `WowGameStatus.scan` | Directories named `Wow-ARM64.exe` or `.build.info` counted as the corresponding launch inputs. Both checks now require files. | `directoryWithClientNameDoesNotCountAsAPlayableClient`, `directoryWithBuildInfoNameDoesNotCountAsBuildMetadata` |
| 10 | `WowLaunchProgress.reach` | A late milestone restored the active splash progress after the launch had ended. Only explicit launch start enables progress reporting. | `staleProgressFromAnEndedLaunchDoesNotReopenTheSplash` |
| 11 | `WowLaunchEnvironment.isBundledProton`, `isBundledVegas` | A component identifier with revision 2147483648 caused a launch-time numeric conversion exception. IDs outside the supported numeric range are treated as custom versions. | `longImportedComponentVersionDoesNotThrowDuringLaunch` |
| 12 | `WowCasc.Storage.readIndex` | An invalid 17-byte committed entry table was accepted as empty. A malformed table now stops the operation before another checkpoint can publish it. | `anInvalidCommittedIndexEntryLengthCannotBePublishedAsEmpty` |
| 13 | `WowCasc.Storage.readIndex` | Two copies of the first 50-byte journal write made a 100-byte allocation look complete. Replay now requires the writes to cover the full allocation, including checks for gaps. | `duplicateJournalWriteDoesNotFillAnUnwrittenPartOfARecord` |
| 14 | `WowClientDownloader.syncIndices` | A required archive index missing at the CDN was counted as synced. Installation now stops before marking the build installed if the required index is unavailable. | `requiredMissingArchiveIndexPreventsFinishedInstallation` |
| 15 | `WowClientDownloader.syncIndices`, `ArchiveLocator.read` | An empty local archive index prevented another download. The launcher fetches the index again when the cached file is empty. | `zeroByteCachedArchiveIndexIsFetchedAgain` |
| 16 | `WowClientDownloader.Cdn.head` | A mirror without Content-Length hid the valid 8,192-byte length another mirror returned. Other mirrors are checked before using the unknown-size path. | `aHeadWithoutContentLengthDoesNotHideTheSizeAtAnotherMirror` |
| 17 | `WowClientDownloader.blteDecode` | Decoded bytes reached the manifest parser even though their length differed from the chunk table. The decoder validates table bounds and the decoded length before passing along each chunk. | `aChunkWithTheWrongDecodedSizeCannotReachTheManifestParser` |
| 18 | `WowGameData.cachedTotal` | Two regions that shared a build key and locale also shared the cached size even though the download selection is region-specific. The cache key now includes the installed region. | `changingInstalledRegionDoesNotReuseAnotherRegionsDownloadSize` |
| 19 | `WowGameStorage.move` | A resumed move with all files already copied failed a 512 MiB free-space check. Moves that need no copy can finish with zero free bytes. | `aResumedMoveThatNeedsNoCopyFinishesWithNoFreeSpace` |
| 20 | `WowGameStorage.targetComplete` | After the source disappeared, a stale build marker was enough to consider the destination ready. Recovery now checks for the installed Forever product and either the client or game data, for installations that can fetch the client on demand. | `lostSourceCannotCompleteStorageMoveWithOnlyAnOldBuildMarkerAtTarget` |
| 21 | `WowAppUpdater.download` | A short update download left an apparent installable APK in cache. Downloads use temporary files and become installable after their expected size is verified. | `aShortAppUpdateLeavesNoInstallablePartialArchive` |

The first three fixes affect frame pacing or the requested Android refresh cadence. The next two affect measurement accuracy. The region-aware game-data size cache is filled again on the first size query for a build and locale. Proton, DXVK, VKD3D-Proton and TurnRIP packages are carried forward from 1.4.7. Device FPS and frame times have yet to be measured for this build.

## Local validation

Test classes are `WowPlay148RegressionTest`, `WowData148RegressionTest`, `WowHud148RegressionTest` and `WowCadence148RegressionTest`.

BUILD SUCCESSFUL · modernRelease · 1371 tests in 273 suites · 0 failures, 0 errors, 0 skipped. Signed APK, 16 KiB alignment, runtime assets and coroutine service entry verified.
