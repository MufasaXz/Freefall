# Skydive for Android

Skydive 1.0 (build 8) is a voice assistant for one to three Android phones. The main phone can coordinate two others over a local network. The interaction design draws on [Freefall](https://github.com/walidboulanouar/freefall), [TrailNotes](https://github.com/bagumamartin/TrailNotes) and [Clover](https://thecloverproject.com/).

<p align="center"><img src="docs/meet-blu.png" width="245" alt="Blu gliding into a starry sky"> <img src="docs/home.png" width="245" alt="Skydive Home with Blu, drawing, phones and the microphone"> <img src="docs/canvas.png" width="245" alt="Drawing a whale with dots"></p>

## Meet Blu

Blu is a small sky bunny with a star pin and an orange scarf. Tap for a hop and wink. Blu looks towards your touch and moves with the microphone while listening. The introduction plays once on first use or after upgrading to build 8. The launcher icon and floating handle use the same artwork.

<img src="docs/blu-icons.png" width="315" alt="Round, rounded square and monochrome Skydive launcher icons">

New installs start in **Sky**. Choose **System**, **Light**, **Dark** or **Sky** under **Settings → Appearance**. Existing installs keep their selection. Sky is the midnight blue theme previously called Gemini. The theme is independent of the model you use.

Tap **Draw** for the dot canvas. Choose a shape or a blank canvas, then drag to add a line. **Replay** retraces the dots, **Undo** removes a stroke and **Save PNG** exports a 1536 × 1536 image to Pictures/Skydive. “Draw a whale”, “Sketch Blu” and “Draw a sun and a tree” work offline. On the canvas you can also say “Undo last stroke”, “Replay drawing” or “Save drawing” during a voice session.

“Draw something on my screen” shows a temporary landscape. “Draw on screen” draws Blu. “Write hello on my screen” displays text. Tap **Clear**, say “Clear” or wait 14 seconds. Home requires no extra display permission. Over other apps, enable **Drawings and wave over apps** in Settings, **Skydive screen assistance** or **Blu Control**. The drawing does not intercept taps or change the underlying app. “Circle inbox” and “Draw an arrow to search” require screen assistance to locate the target.

## Set up voice

1. Choose a familiar English wake name and a unique name for this phone. Keep “Skydive” for both “Hey Skydive” and “Hey Blu”, or choose a custom name.
2. For controls over other apps, review the disclosure and enable **Skydive screen assistance** in Android Accessibility settings. Some Android builds restrict accessibility services in sideloaded apps.
3. Pick **English (India)** or **English (US)**. Skydive defaults to India for the Indian region or time zone. An explicit selection wins. Change the pack later under **Settings → Speech recognition**. Choose **Enable hands-free voice** and allow microphone access and notifications. The first hands-free setup automatically downloads up to 168 MB of speech data. Allow roughly 300 MB of free space for installation. Wait for the wake prompt. You can now leave the app and say “Hey Skydive, open camera”. You can also type requests on Home.
4. Optionally choose **Settings → Default assistant** to register Skydive for the Android assistant gesture. On Android 12 and up the gesture can also open Blu Control. Add the Skydive tile from Quick Settings to invoke voice after a session ends. On Android 13 and up you can request the tile from Skydive Settings.

Tap the Home microphone to speak once. On Android 12 or newer, Blu can use the on-device recognizer even without a hands-free session. On Android 13 and up it can request a missing English speech pack when the system offers it. The **+** menu also opens hands-free setup. Tap the recognized words on Home to edit and resubmit. The editable transcript clears when you leave the app.

The hands-free microphone runs in a visible foreground service. When the screen locks, Skydive releases the microphone and blocks commands. Unlocking resumes an existing voice session. Android may stop a service for battery or resource reasons. After reboot, force stop or **End session**, invoke Skydive again. The app does not start a listener on boot.

## Hands-free listening

After upgrading, open Skydive once and wait for the wake prompt. With hands-free voice enabled, opening the app restores a lost session. **End session** keeps voice off until you enable it again. Wake detection works while the display is unlocked and the foreground microphone service is running. If Android reports a silenced microphone, check the system microphone toggle and any app using the mic.

Say “Skydive” or “Hey Skydive”. For the default name, a second offline recognizer listens for pronunciations such as “Sky dive”, “Skidive” and “Sky devie”. A wake-only match opens listening for a follow-up. A command comes from the general speech recognizer. With the default name, you can also say “Hey Blu”. A custom name replaces both defaults. For the name “Blu”, “Blue” is also recognized. When a wake phrase is missed, try saying just the name, wait for the wave and then give the command.

A dotted wave responds to your volume while listening. To see it over other apps, enable **Skydive screen assistance** or **Settings → Drawings and wave over apps**. Without either, the wave appears inside Skydive. The idle dot sequence has been retired. Android’s disabled animation setting stops the movement.

<img src="docs/listening.png" width="245" alt="Blu listening on Home with a light wave around the edges">

## Speech and answers

The APK contains the native recognition and synthesis runtimes. When hands-free voice is enabled, Skydive installs Vosk, Whisper Base English and the Piper voice into private storage. Existing completed build 4 packs are reused. Downloads use HTTPS and are checked against pinned SHA-256 digests. An interrupted transfer retries and can resume if the server supports byte ranges. Tap the mic to retry setup if it stops. Whisper rechecks activated requests locally. A microphone tap resets the utterance. Quiet clips get bounded gain and long silences are trimmed. If the first pass heard no words during a listening window, Blu asks for review before acting on recovered speech, except for drawings and stop commands. A short rolling audio buffer stays in memory during recognition. The hands-free recognizer processes the audio on this phone. The optional live session in Blu Control has separate microphone and screen sharing permissions.

Skydive requests an installed English Google voice and ranks local voices by locale, quality and latency. It can fall back to the downloaded Piper voice or device speech engine. Use **Settings → Test spoken replies** during a voice session. The first session needs extra time and storage to prepare the models.

Direct controls work without Gemini Nano. For public questions, “Ask online” sends the spoken question as text to the English Wikipedia API and reads a short attributed extract. If the lookup fails, Skydive tries local AI when available. “Ask Google” opens Google AI Mode in a browser, subject to Google’s regional and account availability. These routes do not include screen labels or images. Avoid putting private information into an online question.

## Home and floating Blu on Android 12 and later

<img src="docs/control.png" width="240" alt="Model and screen sharing controls in the dark blue theme">

Home incorporates the controller from [Freedive](freedive/README.md). Tap **+ → Phone tools** for the command catalog, timers, places, conversions and personal phrases. Simple calculations, conversions and world clocks work on Home on Android 10 and 11 as well.

1. Tap **Float Blu** on Home and enable **Blu Control** in Android Accessibility for the movable assistant. Tap **Hide Blu** to put it away. **Skydive screen assistance** handles the local workflows that navigate inside other apps, such as messaging a named group. Each service has separate consent.
2. In **+ → Models & access**, choose a supported provider, compatible server or Gemini Nano on an eligible device. A remote provider receives the requests you submit to it. Availability and charges depend on your account.
3. **Agent mode** can share visible text and controls with your model. Screenshots require Android 14 or later. Both choices start off. Review what is visible before sharing.
4. Say “Use Blu to help me plan a day in Mumbai” or choose your model from **+**. Confirm the handoff before continuing. Without screen access you can ask a question on Home. A named destination or supported web search requires review. Use the stop button to interrupt.
5. For a sketch outside the built-in gallery, Blu first checks for Gemini Nano. With a model configured, Home can offer to share the drawing request for a custom sketch. This path accepts only bounded strokes, without sending screen content or executing app actions.

Blu uses Android’s on-device recognizer in the floating panel. Skydive pauses its wake microphone while another Blu voice capture or live call is active. Optional realtime features may share partial transcripts and screen updates. A live video session sends microphone audio and screen video to the configured service after you grant access. End it from its controls or notification. Keep private information off screen when sharing.

## Try saying

Use your wake name before the first request. After the action or reply finishes, you have 45 seconds to ask for more. Turning off **Continue listening** in Settings shortens this to 12 seconds. Say “stop” to interrupt, or “end session” to turn off voice and disconnect. A touch or scroll event reported by Android can interrupt ongoing actions.

| Task | Example |
| --- | --- |
| Navigate | “Open Maps then tap search”, “Go back”, “Scroll down”, “Show recent apps” |
| Find | “Show me where to tap compose”, “Circle inbox”, “Spotlight share”, “Draw an arrow to search” |
| Draw | “Draw a happy face”, “Draw a cat on my screen”, “Draw a rainbow”, “Clear” |
| Search | “Search for coffee shops”, “Open YouTube and search for piano lessons”, “Open YT and search for PW lecture and open this channel videos” |
| Read | “Read messages” with a conversation visible, or “Scan screen” for local OCR on Android 11 and up |
| Chat | “Open Telegram then open the Study Club group then type Meet at six and send it”, “Open WhatsApp and send a message to Family saying I’ll be home at six” |
| Camera | “Open camera and click a picture”, “Take a selfie”, “Take a photo and share it via Quick Share” |
| Draft | Focus an editable field, say “Type see you at six”, review the text, then say “Tap send” and check the confirmation |
| Online | “Ask online what is a red dwarf”, “Ask Google why is the sky blue” |
| Ask | “What can I do here?” with Gemini Nano enabled |
| Share | “Share a photo”, “Share a file via Quick Share”, “Share meeting notes via Gmail” |
| Coordinate | “Who is connected?”, “Ask Studio to open Telegram”, “Open camera on my other phone”, “Copy meeting time to Second Phone”, “Send a photo to Second Phone” |

The assistant infers guidance or action from the request. With Skydive visible, drawings open in the dot canvas unless you ask to draw on screen. Over other apps they appear as temporary, touch-through overlays. Say “clear” or wait for them to fade. Built-in shapes, commands and English speech recognition work offline. After setup, the app requests Gemini Nano automatically if Android reports that the model is downloadable. This can require additional storage and data. Check **Settings → Gemini Nano** for availability or tap to retry. Android decides device eligibility. Nano supports local questions, screen guidance, custom drawings and suggestions for the next step in an app.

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
- WhatsApp, WhatsApp Business and Telegram workflows require screen assistance and accessible English controls. Use a unique visible chat title. You can also say “Open Telegram”, then “Open the Study Club group”, then “Type Meet at six and send it”. Wait for each screen to appear. Skydive looks for a matching result and title and leaves existing drafts alone. In an open chat with a visible title, try “Type I’m on my way and send it”. To keep a draft, omit “and send it”. Say “send it” within 90 seconds to send the verified draft. By default a send request shows the recipient and draft for review. Check both, including numbers and group names. The app checks the title, window, draft and Send control again before tapping. Tapping Send does not verify delivery.
- YouTube searches go through the YouTube app or browser. For a request to open the PW channel, Skydive uses @PhysicsWallah. An explicit @handle can also open a channel directly. Other channel searches need a matching accessible channel result and, if requested, a Videos tab.
- “Take a photo” opens a visible preview with a three-second countdown. It uses the front camera if the device has no rear camera. “Take a selfie” requires the front camera. Tap the preview to cancel. Photos go to Pictures/Skydive. “Share this file via Quick Share” opens the Android file picker. Review the selected file, then choose the receiving device. Some phones require choosing Quick Share from the Android share sheet.

## Link phones

Tap **Phones** on Home. On the main phone choose **Show pairing code**. On each other phone select **Scan a code** on the same Wi-Fi or hotspot. Each invitation lasts two minutes and carries a certificate pin and a single-use token. Use the refreshed code for the third phone.

If Wi-Fi pairing fails, Skydive tries Nearby when permitted. Without Wi-Fi, select **Find nearby without Wi-Fi** while the main phone is advertising. Check the matching numbers on both phones before approving. This fallback requires Google Play services, Bluetooth, Wi-Fi and the applicable Android permissions.

With exactly one peer connected, use “my other phone” in a request. When two peers are connected, say the paired name. The Phones screen and session notification show connected and offline names. **Local devices** shows the transport and disconnect controls. Wi-Fi links send a heartbeat every five seconds and time out after 16 seconds without data. The last two peer names are stored locally for status display. Pair again for a new session.

## Privacy and limits

- Commands between phones require local pairing. The receiving phone reviews requests. For paired capture, keep both phones unlocked and connected. The second phone needs Skydive open or screen assistance enabled to review the request. It shows a cancellable countdown and a photo preview before transfer. “Open camera” only opens the camera interface. Local pairing does not stream screens or relay commands over the internet. Blu Control live sessions are a separate opt-in feature.
- Confirm incoming text or files in Skydive or through screen assistance while unlocked. Direct transfers support up to 8 MB. Larger files can use Android’s share sheet. External apps and web searches may use the internet.
- Screen assistance uses accessible labels on demand. OCR processes a screenshot in memory. Some apps, protected windows, password fields and custom controls are unavailable. Keep private information out of requests.
- Review all sensitive actions. Financial and destructive actions should be completed manually. Android may require physical confirmation. Detection of sensitive controls and touch takeover depends on the app and device.
- Screen actions depend on the controls and state exposed by each app. General questions and custom sketches depend on the available model. English wake recognition varies with pronunciation and the offline vocabulary.

## Build and test

Use JDK 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22 or newer, Ninja, Bash and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory. Minimum Android version is 10. The app verifies the selected [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15 or vosk-model-small-en-in-0.4), [Whisper Base English Q5_1](https://huggingface.co/ggerganov/whisper.cpp) and the Piper archive. The build script verifies [whisper.cpp v1.9.6](https://github.com/ggml-org/whisper.cpp/releases/tag/v1.9.6) (MIT). Gradle builds the command recognizer for all three Android ABIs. Speech synthesis uses [sherpa-onnx 1.12.30](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.30) with [Piper en_US-ljspeech-medium](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), trained on the public-domain [LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/). The model card is included in the voice download. The runtime includes [eSpeak NG](https://github.com/espeak-ng/espeak-ng) for phonemes. Review its GPL terms and source distribution obligations before distributing this private build publicly.

```sh
./scripts/model.sh
./gradlew :app:testDebugUnitTest :freedive:testControlDebugUnitTest :app:lintDebug :freedive:lintControlDebug :app:assembleDebug
```

For release builds set SKY_STORE to an external keystore and SKY_PASSWORD to its password. The key alias is skydive. Run `./gradlew :app:assembleRelease`. Keep signing files outside Git.

### Build 8 checks

The host suites cover onboarding, native rendering, launcher masks, access to Blu Control and Phone tools, voice handoff, wake verification, group message checks, drawing, paired requests, local addresses and TLS trust. Set `SKY_RENDER_DIR` to an existing directory to export the frames from `BluRenderTest`. Use `--rerun-tasks` if the tests are already up to date.

The release check installed both English packs, Whisper and Piper from local fixtures. The regular test suite skips the large downloads. To test from live sources, run `SKY_PACK_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*VoicePacksTest' --rerun-tasks`.

Desktop replays used two synthetic English voices with both Vosk profiles, the native Whisper bridge and Kotlin command parsing. The samples include drawing, Telegram group messages, the camera, YouTube and unrelated speech. Across 36 command clips replayed on both profiles, seven of the 72 passes returned no usable command, and one transcribed “photos” as “thirties”. All seven unrelated clips were ignored by both profiles. These are tuning samples. They cannot establish accuracy for a particular speaker, accent or room.

Check microphone quality, Android assistant gestures, paired phones, camera hardware, provider connections and messaging on the intended devices. A successful parser test cannot establish message delivery or whether a particular third-party app version exposes its controls.
