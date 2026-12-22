# Blu Control and Phone tools

This Android library adapts [Freedive 0.6.2 at 5eb6c77](https://github.com/LarryWg/freedive/tree/5eb6c7730e2d2f37c747ce27b9c1dc9cf32da945) by Larry Wang. The [MIT license](LICENSE) is included in the APK as `assets/Freedive-LICENSE.txt`. Additional font, network and WebRTC notices are in the assets directories.

## Integration

The `control` variant combines the upstream main, assistant and control sources. The Android application and signing identity belong to Freefall. The library provides the floating assistant, provider selection, optional screen sharing, live sessions, drawing and answer cards, command catalog, personal phrases, text selection actions, shortcuts, widget, assistant service and Ask Blu tile.

- Android 12 is the minimum for the embedded controller. The host keeps Android 10 support using a manifest override, a versioned `blu_controls` boolean for each component, versioned launcher shortcuts and API checks at entry points. Pure calculation, conversion and clock functions can run on Android 10.
- `BluControl.kt` supplies private activity intents, speech profile selection, microphone handoff, stop and request submission. A connected Home model can handle unrecognized requests automatically under the chosen sharing settings. The bridge rejects locked devices, concurrent tasks and invalid requests.
- Freefall Home replaces the separate dashboard. Blu uses the same pose renderer on Home and the overlay. The launcher retains the earlier heart pose. Open **Models & access** and **Phone tools** from the Home **+** menu. Generated pen strokes have animated leading dots. The host also includes an independent offline dot canvas.
- The two accessibility services have separate consent. The Freefall service operates the local command workflows. The Blu Control service hosts the floating assistant. Provider requests follow the choices in **Models & access**. Without accessibility, `HomeRequest` supports isolated model questions and reviewable destinations. For custom art, only a validated drawing on a 100 × 100 page is returned to the host.
- The Home session in `CloudVoice.kt` checks Google AI Studio or OpenAI API keys against the selected provider’s model catalogue. Circle to Search has a separate Identify button for sending the masked selection. Short microphone recordings, visible screen controls and annotated screenshots each require opt-in. The hands-free listener uses the local speech engine.
- The test suite combines the upstream host tests with Freefall integration tests. Explicit word boundaries preserve the expected Unicode behavior on JDK 21.

Run `./gradlew :freedive:testControlDebugUnitTest :freedive:lintControlDebug` from the repository root. The host UI tests are in `app/src/test`. See the [Freefall setup guide](../README.md) for the voice packs and build dependencies.
