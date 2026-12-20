# Skydive for Android

Skydive 1.0 combines an offline English voice interface, guided screen controls and local sharing between up to three unlocked Android devices. Inspired by [Freefall](https://github.com/walidboulanouar/freefall). This is an independent Android implementation.

<p align="center"><img src="docs/home.png" width="38%" alt="Assistant home with Guide, Act and Ask"><img src="docs/studio.png" width="38%" alt="Drawing tools in the practice studio"></p>

## Start a session

1. Choose an English wake phrase and give each phone a different name. Familiar one- or two-word phrases work best with the offline vocabulary. The default responds to “Skydive” or “Sky dive”.
2. Grant microphone access for voice. Notifications give you a persistent stop control. You can type commands or open the practice studio without either.
3. For cross-app guides and controls, review the disclosure and enable **Skydive screen assistance** in Android Accessibility settings. Some Android builds restrict this for sideloaded apps.
4. Tap **Start listening**. Say “Skydive, guide mode” and speak your next request within 12 seconds, or say the name again. Say “stop” to interrupt. End the session in the notification or lock the phone to stop listening and disconnect all peers.

## Commands to try

| Use | Example |
| --- | --- |
| Guide | “Highlight search”, “Circle inbox”, “Box the menu”, “Spotlight compose”, “Draw an arrow to share” |
| Draw | “Drawing mode”, “Arrow tool”, “Change color”, “Undo”, “Close drawing” |
| Annotate | “Draw Hello”, “Clear” |
| Navigate | “Act mode”, “Open camera”, “Open Maps then tap search”, “Scroll down”, “Back”, “Home” |
| Read | “Read screen” or “Read messages” in a visible conversation. “Scan screen” uses one local OCR capture on Android 11 or newer. |
| Draft | Focus an editable field, say “Type see you at six”, review the text, then say “Tap send” and check the confirmation. |
| Ask | “Ask what can I do here?” uses Gemini Nano on compatible phones. **Set up on-device AI** can download model files with your approval. |
| Coordinate | “Open camera on Second Phone”, “Send text hello to Second Phone”, “Copy meeting time to Second Phone” |

Guide highlights matching labels. Act uses explicit commands. A supported two-step command checks the destination app before proceeding. Gemini Nano offers answers and suggestions only. Direct commands work without a model download. The studio provides a pen, arrows, ovals, boxes, spotlights, six colors and undo. Hold Undo to clear the layer. The two-arrow button moves the toolbar out of the way.

## Connect phones

Open **Devices** on both phones. On the main device choose **Show pairing code**. Scan the code from a phone on the same Wi-Fi or hotspot. Each invitation lasts two minutes and carries a certificate pin and one-use token. Use the refreshed code for the third phone. The host can communicate with each peer.

When the local IP connection fails, the app tries Nearby if authorized. Without Wi-Fi, select **Find nearby without Wi-Fi** while the main phone is advertising. Compare both authentication numbers before accepting. This fallback needs Google Play services, Bluetooth, Wi-Fi and the applicable Android permissions. Pair again for each new session.

Keep Skydive open to receive text and files. Confirm the transfer to copy text or save to Downloads/Skydive. Direct files are limited to 8 MB. Choose **Quick Share or another app** for Android’s share sheet. Web searches and external apps can use the internet. Skydive has no internet relay for device control.

## Boundaries

- No boot-time listener, unattended control, background camera capture or remote screen stream. Opening a camera launches the camera UI. Remote requests require review on the receiving phone.
- Private screen contents stay local unless you explicitly send selected text. Screen images used for OCR are processed in memory. Password fields and protected system surfaces are excluded where detectable. Avoid using assistance around secrets.
- Some actions require physical confirmation. Review the app and destination before proceeding. Never rely on automatic detection of every financial or destructive operation. Some apps, protected windows and custom controls are inaccessible. Takeover detection depends on Android accessibility events.
- This version supports a bounded command vocabulary. It cannot autonomously operate every app, handle arbitrary long tasks, or recognize every invented wake name. Speech output requires a local English Android TTS voice.

## Build

Use JDK 21, Android SDK 36, and the included Gradle wrapper. The minimum Android version is 10. Run the model script before the first build. It downloads and verifies the offline [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15, Apache 2.0).

```sh
./scripts/model.sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

For release signing, set SKY_STORE to an external keystore path and SKY_PASSWORD to its password. The key alias is skydive. Run ./gradlew assembleRelease. Keep the signing key outside Git.

## Test coverage

Tests cover wake and stop routing, bounded commands, local address checks, transfers, QR certificate encoding, successful and rejected TLS handshakes, onboarding, mode changes and drawing. The Android 11 server emulator ran the setup flow, loaded the offline recognizer, displayed a QR code and opened Sketch Studio. Physical microphone performance, Google Play services discovery, actual two- and three-phone transfers, and behavior across third-party apps need device testing.
