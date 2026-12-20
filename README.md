# Skydive for Android

Skydive 1.0 is a voice assistant for one to three Android phones. The main phone can coordinate two others over a local network. The interaction design draws on [Freefall](https://github.com/walidboulanouar/freefall), [TrailNotes](https://github.com/bagumamartin/TrailNotes) and [Clover](https://thecloverproject.com/).

<p align="center"><img src="docs/home.png" width="330" alt="Skydive Home with a sphere of dots, a wake prompt, connection status and a request field"></p>

## Set up voice

1. Choose a familiar English wake name and a unique name for this phone. Try “Skydive” or “Nova”.
2. For controls over other apps, review the disclosure and enable **Skydive screen assistance** in Android Accessibility settings. Some Android builds restrict accessibility services in sideloaded apps.
3. Choose **Enable hands-free voice** and allow microphone access and notifications. Wait for the wake prompt. You can now leave the app and say “Hey Skydive, open camera”. You can also type requests on Home.
4. Optionally choose **Settings → Default assistant** for the Android assistant gesture during a session. Add the Skydive tile from Quick Settings to invoke voice after a session ends. On Android 13 and up you can request the tile from Skydive Settings.

The microphone runs in a visible foreground service. When the screen locks, Skydive releases the microphone and blocks commands. Unlocking resumes an existing voice session. Android may stop a service for battery or resource reasons. After reboot, force stop or **End session**, invoke Skydive again. The app does not start a listener on boot.

## Try saying

Use your wake name before the first request. You have 12 seconds to follow up. Say “stop” to interrupt, or “end session” to turn off voice and disconnect. A touch or scroll event reported by Android can interrupt ongoing actions.

| Task | Example |
| --- | --- |
| Navigate | “Open Maps then tap search”, “Go back”, “Scroll down”, “Show recent apps” |
| Find | “Show me where to tap compose”, “Circle inbox”, “Spotlight share”, “Draw an arrow to search” |
| Draw | “Draw a happy face”, “Draw a cat”, “Write on screen hello”, “Clear” |
| Search | “Search for coffee shops”, “Open YouTube and search for piano lessons” in apps that support Android search |
| Read | “Read messages” with a conversation visible, or “Scan screen” for local OCR on Android 11 and up |
| Draft | Focus an editable field, say “Type see you at six”, review the text, then say “Tap send” and check the confirmation |
| Ask | “What can I do here?” with Gemini Nano enabled |
| Share | “Share a photo”, “Share a file via Quick Share”, “Share meeting notes via Gmail” |
| Coordinate | “Who is connected?”, “Open camera on Second Phone”, “Copy meeting time to Second Phone”, “Send a photo to Second Phone” |

The assistant infers guidance or action from the request. Drawings are temporary, touch-through overlays. Say “clear” or wait for them to fade. Built-in shapes, commands and English speech recognition work offline. **Settings → On-device AI** can download Gemini Nano on supported devices for questions, screen guidance and custom line drawings. Model output cannot execute actions. Speech output requires a local English Android TTS voice.

## Link phones

Tap the connection status on Home. On the main phone choose **Show pairing code**. On each other phone select **Scan a code** on the same Wi-Fi or hotspot. Each invitation lasts two minutes and carries a certificate pin and a single-use token. Use the refreshed code for the third phone.

If Wi-Fi pairing fails, Skydive tries Nearby when permitted. Without Wi-Fi, select **Find nearby without Wi-Fi** while the main phone is advertising. Check the matching numbers on both phones before approving. This fallback requires Google Play services, Bluetooth, Wi-Fi and the applicable Android permissions.

Home and the notification show connected and offline names. **Local devices** shows the transport and disconnect controls. Wi-Fi links send a heartbeat every five seconds and time out after 16 seconds without data. The last two peer names are stored locally for status display. Pair again for a new session.

## Privacy and limits

- Commands between phones require local pairing. The receiving phone reviews requests. The camera command opens the camera interface. There is no remote screen stream or internet control relay.
- Confirm incoming text or files in Skydive or through screen assistance while unlocked. Direct transfers support up to 8 MB. Larger files can use Android’s share sheet. External apps and web searches may use the internet.
- Screen assistance uses accessible labels on demand. OCR processes a screenshot in memory. Some apps, protected windows, password fields and custom controls are unavailable. Keep private information out of requests.
- Review all sensitive actions. Financial and destructive actions should be completed manually. Android may require physical confirmation. Detection of sensitive controls and touch takeover depends on the app and device.
- The assistant supports specific workflows. General questions and arbitrary sketches depend on the phone’s AI support. English wake recognition varies with pronunciation and the offline vocabulary.

## Build and test

Use JDK 21, Android SDK 36 and the included Gradle wrapper. Minimum Android version is 10. The setup script verifies the offline [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15, Apache 2.0).

```sh
./scripts/model.sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

For release builds set SKY_STORE to an external keystore and SKY_PASSWORD to its password. The key alias is skydive. Run `./gradlew assembleRelease`. Keep signing files outside Git.

Automated tests cover onboarding, wake and stop routing, connection labels, app searches, drawing, bounded workflows, local addresses, file requests, QR encoding and TLS trust. An Android 11 emulator was used to check installation, offline voice startup and foreground service persistence after leaving Home. Real-device testing is still needed for speech accuracy, gesture integration, Nearby, multi-phone transfers and third-party app behavior.
