# WoW Forever 1.4.7 TEST / build 1129

## Magyar

Az 1.4.6-on mind a tíz alábbi regressziós próba elbukott. Az 1.4.7 célzott futásában mind a tíz átment. A tesztek a tényleges launcher-, megjelenítő- és játékletöltő kódot hívják.

| # | Forrás | Reprodukció és javítás |
| --- | --- | --- |
| 1 | `WowRuntimeTuning.kt`, `appPacing` | DX11 mellett a mentett `VKD3D_FRAME_RATE=45` átadta a vezérlést az API-limiternek. Most az aktív grafikus API beállításai döntenek. |
| 2 | `WowRuntimeTuning.kt`, `apply` | A 30-as futási limithez és 60-as DX12-limithez a driver 60-as célt kapott. A driver és a futás közbeni limiter ugyanazt a tényleges értéket használja. |
| 3 | `PresentPhaseAlign.java`, `update` | A renderelő újraindítása után, ismételt mintavételi azonosítónál a 60 Hz-es 8 833 334 ns késleltetés bennmaradt, holott az új 120 Hz-es periódus 8 333 333 ns. A periódus változása új mintaként számít. |
| 4 | `InputTransform.java`, `ViewTransformation.java`, `VulkanRenderer.java` | 1280×720-as kép 2688×1216-os felületre igazításakor a vendég x=320 képpontból 320,0658 lett. A visszaszámítás a kompozitor tört, illetve a scanout egész pixeles célterületét követi. |
| 5 | `WowCasc.kt`, `readIndex` | A CASC által aktívnak jelölt, hiányzó index üresnek látszott. Most a művelet a további írások előtt hibával megáll, és megőrzi az aktív jegyzéket. |
| 6 | `WowCasc.kt`, `addExisting` | Egy 12 bájttal rövidebb adatfájl csonka bejegyzése letöltöttként szerepelt. A tároló az archívum tényleges hosszához ellenőrzi a teljes bejegyzést. |
| 7 | `WowGameDataDownloader.kt`, `verify` | Ép BLTE-fejléc mellett a tesztben sérült adatblokk átment. A letöltő a blokk hosszát és mentett ellenőrző összegét is ellenőrzi a CASC-írás előtt. |
| 8 | `WowClientDownloader.kt`, `Cdn.fetch` | A bájttartományt kérő letöltő az első tükör HTTP 200 válaszából a teljes objektumot fogadta el. Most csak a kért 206-os tartományt olvassa be, és szükség esetén a következő tükröt próbálja. |
| 9 | `WowGameDataDownloader.kt`, `download` | A leállítás után is kiolvasta a buildadatot és elkezdte az előkészítést. Az indítás előtt leállított letöltés rögtön visszatér, az előkészítési lépések között pedig újra ellenőrzi a megszakítást. |
| 10 | `WowGameConfig.kt`, `prepare` | Üres WTF mappánál az új konfigurációból kimaradt a kiválasztott második WoW-fiók. A fiókválasztás a fájl létrehozásakor és frissítésekor is érvényesül. |

Az 1–3. pont közvetlenül érinti az ütemezést, a 4. az érintés és a kép egyezését. Az 5–10. pont a letöltést, a javítást és az első indítást érinti. A Proton, a Vegas DXVK, a VKD3D-Proton és a TurnRIP csomagja megegyezik az 1.4.6 kiadáséval. Telefonos képkockaidő vagy FPS eredmény ehhez a buildhez még nincs.

## English

All ten regression cases failed on 1.4.6 and passed in the targeted run on 1.4.7. The tests exercise the production launcher, display and download paths.

1. DX11 ignores saved DX12-only frame caps when choosing the pacing owner.
2. The GPU driver receives the frame target actually in force, including a lower in-game/app cap.
3. Phase alignment accepts a reused sample ID after the renderer switches refresh periods.
4. Pointer mapping follows the compositor's fractional destination and the scanout's rounded rectangle.
5. Repair stops before writing when a committed CASC index is missing.
6. Game-data download recognizes and re-fetches entries that extend past a truncated archive.
7. Chunked BLTE data is checked for corruption before it is written into CASC.
8. Range downloads accept the requested partial response and try another mirror when a CDN sends a full archive.
9. A cancelled game-data download leaves preparation promptly, reducing avoidable work before Play.
10. A newly created WoW config honors the selected game account on first launch.

The bundled runtime packages are the same as in 1.4.6. This test build has no device FPS or frame-time result yet.

## Evidence

- `WowRuntimeRoundRegressionTest` covers eight cases. `WowPointerRoundRegressionTest` and `WowPacingRoundRegressionTest` cover one case each.
- Local logs and paired JUnit XML are in `docs/performance-audits/wow-runtime-round-1.4.7/`.

BUILD SUCCESSFUL · modernRelease · 1349 unit tests in 269 suites, 0 failures, 0 errors, 0 skipped. Signed APK, 16 KiB zip alignment, runtime assets and coroutine service entry verified.
