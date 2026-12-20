# Skydive for Android

Skydive 1.0 (build 6) is a voice assistant for one to three Android phones. The main phone can coordinate two others over a local network. The interaction design draws on [Freefall](https://github.com/walidboulanouar/freefall), [TrailNotes](https://github.com/bagumamartin/TrailNotes) and [Clover](https://thecloverproject.com/).

<p align="center"><img src="docs/home.png" width="260" alt="Skydive Home with interactive blue dots, a wake prompt, connection status and a request field"> <img src="docs/appearance.png" width="260" alt="Settings with the new assistant controls in the Gemini theme"> <img src="docs/listening.png" width="260" alt="Animated glow and dots on the Android launcher while listening"></p>

## Appearance

Choose **System**, **Light**, **Dark** or **Gemini** under Settings → Appearance. System follows Android. Light uses white and sage, Dark uses charcoal and mint, and Gemini uses black and sky blue. The dots, listening border and controls follow the same palette. The Gemini theme only changes the appearance.

## Set up voice

1. Choose a familiar English wake name and a unique name for this phone. Try “Skydive” or “Nova”.
2. For controls over other apps, review the disclosure and enable **Skydive screen assistance** in Android Accessibility settings. Some Android builds restrict accessibility services in sideloaded apps.
3. Choose **Enable hands-free voice** and allow microphone access and notifications. The first hands-free setup automatically downloads up to 168 MB of speech data. Allow roughly 300 MB of free space for installation. Wait for the wake prompt. You can now leave the app and say “Hey Skydive, open camera”. You can also type requests on Home.
4. Optionally choose **Settings → Default assistant** for the Android assistant gesture during a session. Add the Skydive tile from Quick Settings to invoke voice after a session ends. On Android 13 and up you can request the tile from Skydive Settings.

The microphone runs in a visible foreground service. When the screen locks, Skydive releases the microphone and blocks commands. Unlocking resumes an existing voice session. Android may stop a service for battery or resource reasons. After reboot, force stop or **End session**, invoke Skydive again. The app does not start a listener on boot.

## Hands-free listening

After upgrading, open Skydive once and wait for the wake prompt. With hands-free voice enabled, opening the app restores a lost session. **End session** keeps voice off until you enable it again. Wake detection works while the display is unlocked and the foreground microphone service is running. If Android reports a silenced microphone, check the system microphone toggle and any app using the mic.

Say “Skydive” or “Hey Skydive”. For the default name, a second offline recognizer listens for pronunciations such as “Sky dive”, “Skidive” and “Sky devie”. A wake-only match opens listening for a follow-up. A command comes from the general speech recognizer. A custom name replaces the default.

A thin edge glow appears while Skydive listens. The dotted wave follows your volume. For a wave over the launcher and other apps, enable **Screen assistance** or grant **Settings → Listening wave over apps** if you only want the visual indicator. Without either permission, Skydive shows the wave inside the app and gives brief wake feedback outside it. The app cycles through a rotating globe, square, circle, wave, solar system and running dog when idle. Tap to change the shape or drag across the dots to send a ripple through them. Android’s disabled animation setting stops the motion.

![Particle animation frames showing a rotating globe, square, circle, wave, solar system and running dog](docs/particles.png)

## Speech and answers

The APK contains the native recognition and synthesis runtimes. When hands-free voice is enabled, Skydive installs Vosk, Whisper Base English and the Piper voice into private storage. Existing completed build 4 packs are reused. Downloads use HTTPS and are checked against pinned SHA-256 digests. An interrupted transfer retries and can resume if the server supports byte ranges. Tap the mic to retry setup if it stops. Whisper rechecks activated requests locally. A short rolling audio buffer stays in memory during recognition. Skydive never uploads microphone audio.

Skydive requests an installed English Google voice and ranks local voices by locale, quality and latency. It can fall back to the downloaded Piper voice or device speech engine. Use **Settings → Test spoken replies** during a voice session. The first session needs extra time and storage to prepare the models.

Direct controls work without Gemini Nano. For public questions, “Ask online” sends the spoken question as text to the English Wikipedia API and reads a short attributed extract. If the lookup fails, Skydive tries local AI when available. “Ask Google” opens Google AI Mode in a browser, subject to Google’s regional and account availability. These routes do not include screen labels or images. Avoid putting private information into an online question.

## Try saying

Use your wake name before the first request. After the action or reply finishes, you have 45 seconds to ask for more. Turning off **Continue listening** in Settings shortens this to 12 seconds. Say “stop” to interrupt, or “end session” to turn off voice and disconnect. A touch or scroll event reported by Android can interrupt ongoing actions.

| Task | Example |
| --- | --- |
| Navigate | “Open Maps then tap search”, “Go back”, “Scroll down”, “Show recent apps” |
| Find | “Show me where to tap compose”, “Circle inbox”, “Spotlight share”, “Draw an arrow to search” |
| Draw | “Draw a happy face”, “Draw a cat”, “Write on screen hello”, “Clear” |
| Search | “Search for coffee shops”, “Open YouTube and search for piano lessons”, “Open YT and search for PW lecture and open this channel videos” |
| Read | “Read messages” with a conversation visible, or “Scan screen” for local OCR on Android 11 and up |
| Chat | “Open Telegram and find the Physics channel”, “Open WhatsApp and send a message to Family saying I’ll be home at six” |
| Camera | “Take a photo and share it via Quick Share” |
| Draft | Focus an editable field, say “Type see you at six”, review the text, then say “Tap send” and check the confirmation |
| Online | “Ask online what is a red dwarf”, “Ask Google why is the sky blue” |
| Ask | “What can I do here?” with Gemini Nano enabled |
| Share | “Share a photo”, “Share a file via Quick Share”, “Share meeting notes via Gmail” |
| Coordinate | “Who is connected?”, “Open camera on Second Phone”, “Copy meeting time to Second Phone”, “Send a photo to Second Phone” |

The assistant infers guidance or action from the request. Drawings are temporary, touch-through overlays. Say “clear” or wait for them to fade. Built-in shapes, commands and English speech recognition work offline. After setup, the app requests Gemini Nano automatically if Android reports that the model is downloadable. This can require additional storage and data. Check **Settings → Gemini Nano** for availability or tap to retry. Android decides device eligibility. Nano supports local questions, screen guidance, custom drawings and suggestions for the next step in an app.

## Device and app controls

| Try saying | What happens |
| --- | --- |
| “Turn on the flashlight” | Uses the rear flash after camera permission is granted. |
| “Set media volume to fifty percent” | Applies the nearest supported volume level. |
| “Set brightness to 45 percent” | Opens Android’s modify system settings permission when needed. Repeat the request after granting it. The change switches to manual brightness. |
| “Turn Wi-Fi off” or “Open Bluetooth settings” | Opens Android’s system controls. Use the system switch to finish. |
| “Show quick settings”, “Battery level”, “Set a timer for five minutes”, “Next song” | Uses Android or the active media session. |
| “Open Photos then tap Albums then scroll down” | Follows visible labels in the same app. |
| “Open Maps and go to saved places” | Checks visible labels and can request an on-device navigation suggestion if available. |
| “Take a photo on Second Phone and send it back” | Requests a visible capture and a reviewed local transfer from the paired phone. |
| “Take a picture from Second Phone and share it via Telegram to Family” | After review, opens Telegram on the capturing phone with the photo. Choose the correct chat and send in Telegram. |

### Working with unfamiliar apps

Enable screen assistance and try a goal in an app with accessible controls. Substitute labels from your own screen.

- “In Gallery go to Library then choose Landscapes”
- “Use Field Book to open Projects then fill Title with April then turn on Grid”
- “Sort the results by Date”

Skydive reads the active app after each step. It can navigate menus, scroll, search, enter supplied text in a unique empty field, and check whether a named switch needs to change. The model can suggest a numbered option from visible controls. It cannot invent text for a field. Inferred taps and text entry require review. If the same screen repeats, the app changes unexpectedly or a control becomes ambiguous, Skydive pauses. A request can contain up to eight steps, with a limit of fourteen navigation attempts across the goal. Protected screens and apps without accessible controls can require manual work.

**Review actions** starts on. Turn it off in Settings to skip prompts for routine exact matches and verified messages. Skydive still asks when transcripts disagree on a message, an action involves sensitive information or a suggested step needs checking. Check the recipient before enabling automatic sends. Say “stop” to interrupt.

## How actions work

- App lookup checks launcher labels, package names, abbreviations and close spellings. Ambiguous results stop the request. For sharing, Skydive requires a unique exact label or known alias.
- WhatsApp, WhatsApp Business and Telegram workflows require screen assistance and accessible English controls. Use a unique visible chat title. Skydive looks for a matching result and title and leaves existing drafts alone. In an open chat with a visible title, try “Type I’m on my way and send it”. To keep a draft, omit “and send it”. Say “send it” within 90 seconds to send the verified draft. By default a send request shows the recipient and draft for review. Check both, including numbers and group names. The app checks the title, window, draft and Send control again before tapping. Tapping Send does not verify delivery.
- YouTube searches go through the YouTube app or browser. For a request to open the PW channel, Skydive uses @PhysicsWallah. An explicit @handle can also open a channel directly. Other channel searches need a matching accessible channel result and, if requested, a Videos tab.
- “Take a photo” opens a visible preview with a three-second countdown. It uses the front camera if the device has no rear camera. Tap the preview to cancel. Photos go to Pictures/Skydive. “Share this file via Quick Share” opens the Android file picker. Review the selected file, then choose the receiving device. Some phones require choosing Quick Share from the Android share sheet.

## Link phones

Tap the connection status on Home. On the main phone choose **Show pairing code**. On each other phone select **Scan a code** on the same Wi-Fi or hotspot. Each invitation lasts two minutes and carries a certificate pin and a single-use token. Use the refreshed code for the third phone.

If Wi-Fi pairing fails, Skydive tries Nearby when permitted. Without Wi-Fi, select **Find nearby without Wi-Fi** while the main phone is advertising. Check the matching numbers on both phones before approving. This fallback requires Google Play services, Bluetooth, Wi-Fi and the applicable Android permissions.

Home and the notification show connected and offline names. **Local devices** shows the transport and disconnect controls. Wi-Fi links send a heartbeat every five seconds and time out after 16 seconds without data. The last two peer names are stored locally for status display. Pair again for a new session.

## Privacy and limits

- Commands between phones require local pairing. The receiving phone reviews requests. For paired capture, keep both phones unlocked and connected. The second phone needs Skydive open or screen assistance enabled to review the request. It shows a cancellable countdown and a photo preview before transfer. “Open camera” only opens the camera interface. There is no remote screen stream or internet control relay.
- Confirm incoming text or files in Skydive or through screen assistance while unlocked. Direct transfers support up to 8 MB. Larger files can use Android’s share sheet. External apps and web searches may use the internet.
- Screen assistance uses accessible labels on demand. OCR processes a screenshot in memory. Some apps, protected windows, password fields and custom controls are unavailable. Keep private information out of requests.
- Review all sensitive actions. Financial and destructive actions should be completed manually. Android may require physical confirmation. Detection of sensitive controls and touch takeover depends on the app and device.
- Screen actions depend on the controls and state exposed by each app. General questions and arbitrary sketches depend on the phone’s AI support. English wake recognition varies with pronunciation and the offline vocabulary.

## Build and test

Use JDK 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22 or newer, Ninja, Bash and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory. Minimum Android version is 10. The app verifies the downloaded [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15, Apache 2.0), [Whisper Base English Q5_1](https://huggingface.co/ggerganov/whisper.cpp) and the Piper archive. The build script verifies [whisper.cpp v1.9.6](https://github.com/ggml-org/whisper.cpp/releases/tag/v1.9.6) (MIT). Gradle builds the command recognizer for all three Android ABIs. Speech synthesis uses [sherpa-onnx 1.12.30](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.30) with [Piper en_US-ljspeech-medium](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), trained on the public-domain [LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/). The model card is included in the voice download. The runtime includes [eSpeak NG](https://github.com/espeak-ng/espeak-ng) for phonemes. Review its GPL terms and source distribution obligations before distributing this private build publicly.

```sh
./scripts/model.sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

For release builds set SKY_STORE to an external keystore and SKY_PASSWORD to its password. The key alias is skydive. Run `./gradlew assembleRelease`. Keep signing files outside Git.

Automated tests cover onboarding, wake and stop routing, connection labels, app searches, drawing, bounded workflows, local addresses, file requests, QR encoding and TLS trust. An Android 11 emulator was used to check installation, offline voice startup and foreground service persistence after leaving Home. A development replay used synthetic English speech and desktop Vosk with the app’s Kotlin decoder. Whisper was tested through the JNI bridge on the host. The emulator has no Google TTS engine. The downloaded voice produced audio in a separate host synthesis test.

During development, 27 synthetic recordings (nine phrases in three English voices) went through desktop Vosk, the native Whisper bridge and request parsing. All 27 selected the expected action or app. Two of the three message drafts misheard the final word “five”. This is a small tuning set and measures routing only. It does not measure successful app interactions or real-world speech accuracy.

In build 5, a host test fetched and installed all three speech packs from the live sources. The default tests skip the large integration download. To repeat it locally, run `SKY_PACK_LIVE=1 ./gradlew testDebugUnitTest --tests '*VoicePacksTest' --rerun-tasks`. A small synthetic tuning set for the new device and paired-camera commands routed 20 of 21 phrases. One missed the wake word.

In build 6, desktop Vosk and the native Whisper bridge routed 22 of 24 synthetic English samples to the intended command. Two wake phrases were missed. These are development examples, not a real-world accuracy estimate. An Android 11 emulator saved a JPEG from the virtual front camera using the typed request “click a picture”.

On the Android 11 emulator, build 6 also completed a typed request in a separate test app: “use field book to open projects then fill title with april then turn on grid”. The final screen showed `april` in the title field and Grid enabled. This tested navigation and form entry, not speech recognition or WhatsApp delivery.

Real-device testing is still needed for speech accuracy, gesture integration, Nearby, multi-phone transfers and third-party app behavior.
