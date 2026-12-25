# Blu Control

Blu Control includes code by Larry Wang. The [MIT license](LICENSE) is included in the APK as `assets/controller-LICENSE.txt`. Additional font, network and WebRTC notices are in the assets directories.

## Integration

The `control` variant combines the upstream main, assistant and control sources. The Android application and signing identity belong to Freefall. The library provides the floating assistant, provider selection, optional screen sharing, live sessions, drawing and answer cards, command catalog, personal phrases, text selection actions, shortcuts, widget, assistant service and Ask Blu tile.

- Android 12 is the minimum for the embedded controller. The host keeps Android 10 support using a manifest override, a versioned `blu_controls` boolean for each component, versioned launcher shortcuts and API checks at entry points. Pure calculation, conversion and clock functions can run on Android 10.
- `BluControl.kt` supplies private activity intents, speech profile selection, microphone handoff, stop and request submission. A connected Home model can handle unrecognized requests automatically under the chosen sharing settings. The bridge rejects locked devices, concurrent tasks and invalid requests.
- Freefall Home replaces the separate dashboard. Blu uses the same pose renderer on Home and the overlay. The launcher retains the earlier heart pose. Providers and **Agent mode** are in the Freefall settings. Phone commands run when you ask. Generated pen strokes have animated leading dots. The host also includes an independent offline dot canvas.
- The two accessibility services have separate consent. The Freefall service operates the local command workflows. The Blu Control service hosts the floating assistant. Provider requests follow **Agent mode**, which is on by default. Without accessibility, `HomeRequest` supports isolated model questions and reviewable destinations. For custom art, only a validated drawing on a 100 × 100 page is returned to the host.
- The Home session in `CloudVoice.kt` checks Google AI Studio or OpenAI API keys against the selected provider’s model catalogue. Circle to Search has a separate Identify button for sending the masked selection. Short microphone recordings, visible screen controls and annotated screenshots each require opt-in. The hands-free listener uses the local speech engine.
- The test suite combines the upstream host tests with Freefall integration tests. Explicit word boundaries preserve the expected Unicode behavior on JDK 21.

Run `./gradlew :controller:testControlDebugUnitTest :controller:lintControlDebug` from the repository root. The host UI tests are in `app/src/test`. See the [Freefall setup guide](../README.md) for the voice packs and build dependencies.
