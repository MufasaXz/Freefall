# freefall_kit — Blood companion helper for Freefall

A small [Blood](https://github.com/anomalyco/blood) 0.0.28 package (native binary, modeled on `seo-ai/blood/seo_kit`) that provides fast, zero-GC helpers for Freefall's phone-control pipeline:

- `freefall_kit route "text"` — fast case-insensitive command router (`root`, `back`, `home`, `recents`, `swipe`, `scroll`, `tap`, `type`, `open`, `answer`)
- `freefall_kit policy "command"` — mirrors `RootPolicy.kt` destructive-command checks (`allow` or `refuse`)
- `freefall_kit escape "text"` — prepares safe Android `input text` arguments (spaces → `%s`, escapes single quotes)
- `freefall_kit brief "text"` — first two sentences for short spoken answers

Build and test with the Blood compiler:

    blood check .
    blood test .
    blood build . --release -o freefall_kit

Blood 0.0.28 compiles to native Linux/macOS/Windows and WebAssembly (no direct Android target yet), so the APK stays Kotlin/C++ while this helper runs as a companion CLI / WASM / CI verifier.
