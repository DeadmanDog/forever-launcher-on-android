# Changelog

## Forever Launcher 1.4.7 TEST · build 1129

### Magyar

- **Framepacing.** Csak az aktív DX11 vagy DX12 API mentett limitje vezérli a hozzá tartozó limitert. A GPU-driver a ténylegesen érvényes képkockacélt kapja. Renderelő- és képfrissítésváltásnál a fáziskorrekció új periódussal számol.
- **Érintés.** A középre igazított kép és az érintési koordináta ugyanazt a renderelési célterületet használja.
- **Játékadatok.** A javítás megáll, ha egy aktív CASC-index hiányzik. A letöltő újra letöltheti a csonka fájlban lévő adatokat, ellenőrzi a BLTE-adatblokkokat, és másik CDN-tükröt próbál, ha az első a kért tartomány helyett az egész fájlt küldi. A leállított háttérletöltés hamarabb átadja a helyet a Play-nek.
- **Első indítás.** Az új WoW-konfigurációban is érvényesül a kiválasztott játékfiók.
- **Az előző nyilvános, 1.4.0-s verzió óta** a fájlellenőrzés és a javítás a tényleges buildet és régiót használja, a CASC-javítás megtartja az érvényes indexeket, és a kijelzőütemező, az X11-kimenet és a HUD mintavételezése is kapott javításokat. Adreno 850-en a csomagolt driver TurnRIP A850 test14.

### English

- **Frame pacing.** Only the selected DX11 or DX12 API's cap takes ownership of that API's limiter. The GPU driver receives the frame target in force. Phase alignment updates when the refresh period changes.
- **Touch input.** Pointer coordinates follow the same destination rectangle as the displayed picture.
- **Game data.** Repair stops if a committed CASC index is missing. Downloads detect truncated data and corrupt BLTE chunks, retry another CDN mirror when a range request gets a full file, and stop promptly when Play cancels preparation.
- **First launch.** A fresh WoW config honors the selected game account.
- **Since the previous public 1.4.0 release**, client integrity checks and repair use the installed build and region. CASC repair preserves valid indexes, and the display pacer, X11 output and HUD sampling received fixes. Adreno 850 bundles TurnRIP A850 test14.

Ten targeted regressions failed on 1.4.6 and passed on 1.4.7. This APK is a prerelease and has no device FPS or frame-time results. See [the regression report](WOW_RUNTIME_REGRESSIONS_1.4.7.md) for all ten reproductions.
