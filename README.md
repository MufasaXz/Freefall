# Freefall for Android

Freefall 1.0 (build 9) is a voice and screen assistant for one to three Android phones. It updates existing Skydive installations in place using the same application ID and signing key. The minimum Android version is 10. The floating controller and Google AI Studio integration require Android 12 or later.

<p align="center"><img src="docs/meet-blu.png" width="235" alt="Meet Blu on a violet halo"> <img src="docs/home.png" width="235" alt="Freefall Home in Night mode"> <img src="docs/day.png" width="235" alt="Home in Day mode"></p>

## Start here

1. Tap **Continue**, choose a wake name and give each phone a unique name. Keep **Freefall** for “Hey Freefall” and “Hey Blu”. Custom wake names carry over. The default also recognizes the former wake name.
2. Select **English (India)** for Indian English and Hinglish. Freefall defaults to this profile in the Indian region or time zone. Change it under **Settings → Speech recognition**.
3. For actions inside other apps, read the disclosure and turn on **Freefall screen assistance** in Android Accessibility. Android may restrict accessibility services in sideloaded apps. Enable **Blu Control** separately for the movable assistant and model-guided tasks.
4. Type a request on Home or tap the microphone. Tap **Drive** to switch to **Guide** for instructions and highlights without performing the requested actions. Switch back to Drive to act. Say “stop” during a voice session or tap **Stop** on the task overlay to take over.

The intro plays once with the new Blu artwork. Tap Blu on Home to interact. Choose **Day** or **Night** under **Settings → Appearance**. Light installs migrate to Day. The other themes migrate to Night.

<img src="docs/blu-icons.png" width="315" alt="Adaptive launcher icons in round, rounded square and monochrome masks">

## Speech and Gemini

**Local voice** works independently of a Google account. When available, the Android on-device recognizer shows partial results, allows a pause between words and retries a timeout or empty result once. Android 13 and later may offer a missing language pack. Tap a transcript on Home to correct it.

**Hands-free voice** needs microphone access and a visible foreground service. Allow notifications for session controls. The first setup downloads up to 168 MB for Vosk, Whisper Base English and Piper. Allow about 300 MB of free space during installation. The app checks download digests and reuses completed packs. On-device Whisper checks activated requests. The rolling audio buffer stays on the phone. Local speech output uses the system voice or Piper.

Wait for the wake prompt. Say “Hey Freefall, open camera” or say the name, wait for the wave and give your request. Follow-up listening lasts 45 seconds, or 12 seconds with **Continue listening** off. Locking suspends listening and cancels active commands. Use **End session** to stop voice and disconnect phones. Open Freefall again after reboot or a force stop. The Android assistant gesture and Quick Settings tile are optional.

**Gemini voice** is optional. Tap **Connect Gemini** on Home, sign into [Google AI Studio](https://aistudio.google.com/apikey) in your browser and paste your API key into Freefall. Your Google account controls access, quotas and charges. A verified key stays in memory until disconnect or process exit. Turn on **Use Gemini for voice** to send one recording of up to 16 seconds to Google per Home microphone tap. Check the editable transcript and press Send. If the service fails, Freefall tries the installed local Whisper pack. Hands-free wake audio stays local.

**App control with a model** has a separate sharing choice. Start with **Request only**. Enable **Visible controls**, or **Controls and screenshots** on Android 14 and later, only when comfortable sharing the active app. The image includes numbered targets matched to the accessible controls. Use **Float Blu** to open the controller, or try “Use Blu to find the sort menu in Files”. Check each handoff. Protected screens and ambiguous controls may require you to finish manually.

<p align="center"><img src="docs/gemini.png" width="225" alt="Google AI Studio key and microphone opt-in"> <img src="docs/appearance.png" width="225" alt="Appearance and voice settings"> <img src="docs/listening.png" width="225" alt="Listening wave on Home"></p>

Home integrates [Freedive](freedive/README.md). Open **+ → Phone tools** for timers, conversions, places, shortcuts and custom phrases. **+ → Models & access** offers other providers, compatible servers and optional live sessions. Live audio or screen sharing has its own permissions. End a live session from its controls or notification. Keep private information off screen while sharing.

Freefall requests Gemini Nano when Android reports a download is available. Google determines device eligibility. Check **Settings → Gemini Nano** to retry. For public questions, “Ask online” sends a text query to English Wikipedia and “Ask Google” opens Google AI Mode in a browser, subject to availability.

## Try a task

| Example | What to check |
| --- | --- |
| “Telegram pe Study Club group kholo aur latest post padho” | Matches a unique result, checks the chat header and asks before reading the newest identifiable post on screen. |
| “Open Telegram then open the Study Club group then type Meet at six and send it” | Checks the title, draft and Send button. Existing drafts stay untouched. |
| “Open Instagram, find @rahul and send them a message saying Hi” | Uses the visible username and the profile’s Message action. Check the conversation before sending. |
| “Open Google and search for Lonavala then open the first result” | Review the matching link. Browser choice or the page layout can require a manual tap. |
| “Camera se ek photo lo aur WhatsApp pe Rahul ko bhejo” | Frame the shot, review the photo and check the intended recipient. |
| “Send a photo from my gallery to Rahul on WhatsApp” | Choose an image in Android’s picker. Review the target app and recipient. |
| “Open Files then tap Downloads then switch to Photos then tap Albums” | Explicit switch requests can span up to four apps. Use the labels on your phone. |
| “Find contact Rahul” | With Contacts permission, one exact match with an international number can open WhatsApp after review. |
| “Draw a heart on my home screen” | With overlay permission, the drawing stays visible after leaving Freefall. |
| “Highlight Search” | Shows a target in the current app. Try “Guide mode” for instructions. |
| “Open YouTube and search for piano lessons” | Opens YouTube or the browser. An explicit channel handle can open a channel directly. |

**Review actions** starts on. Turning it off skips some routine confirmations. Check message drafts, names and group titles carefully. An attachment can proceed through the share picker only when Freefall can identify the selection. Sending a photo requires a separate confirmation on a verified preview. If Freefall cannot establish the recipient or attachment, finish in the app. A Send tap cannot prove delivery.

CameraX opens a live preview and focuses near the centre. Tap the preview to cancel the three-second countdown. “Take a selfie” uses the front camera. “Open camera” opens the system camera. Captures and saved drawings go to Pictures/Freefall. “Share a file via Quick Share” lets you select the file and receiving device.

### Drawing

Tap **Draw** to sketch on a blank page or start from a built-in shape. **Replay** retraces the dots, **Undo** removes a stroke and **Save PNG** exports a 1536 × 1536 image. “Draw a whale”, “Sketch Blu” and “Draw a sun and a tree” work offline. Other drawings can use an available model.

“Draw a cat on my screen”, “Write hello on my screen” and “Draw a smiley on Telegram” create temporary drawings. They let touches pass through. Say “clear” or wait 14 seconds. For external drawings, enable **Settings → Drawings and wave over apps** or an accessibility service. The drawing permission alone does not grant control of other apps. “Circle inbox” and “Draw an arrow to search” need screen assistance.

<p align="center"><img src="docs/canvas.png" width="235" alt="Whale sketch in the dot editor"> <img src="docs/control.png" width="235" alt="Model and screen sharing settings"></p>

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

For unfamiliar apps, use visible labels. Try “In Gallery go to Library then choose Landscapes” or “Use Field Book to open Projects then fill Title with April then turn on Grid”. A local goal supports up to eight steps and fourteen navigation attempts. Freefall can scroll up to five times for a result. It pauses on repeated screens, missing controls or ambiguous recipients. Voice gestures such as “double tap at 210 450” use display pixels and require review.

## Link phones

Tap **Phones** on Home. On the main phone choose **Show pairing code**. On each other phone select **Scan a code** on the same Wi-Fi or hotspot. Each invitation lasts two minutes and carries a certificate pin and a single-use token. Use the refreshed code for the third phone.

If Wi-Fi pairing fails, Freefall tries Nearby when permitted. Without Wi-Fi, select **Find nearby without Wi-Fi** while the main phone is advertising. Check the matching numbers on both phones before approving. This fallback requires Google Play services, Bluetooth, Wi-Fi and the applicable Android permissions.

With exactly one peer connected, use “my other phone” in a request. When two peers are connected, say the paired name. The Phones screen and session notification show connected and offline names. **Local devices** shows the transport and disconnect controls. Wi-Fi links send a heartbeat every five seconds and time out after 16 seconds without data. The last two peer names are stored locally for status display. Pair again for a new session.

To move a short note, keep Freefall open on the source phone and say “Copy text from Phone 2 and paste it into Chrome on Phone 1” on the destination. The source chooses and reviews the text. The request expires after 90 seconds. The destination reviews the text and the empty field before pasting. The form stays unsubmitted. Passwords, one-time codes and authentication prompts belong on the original phone.

Both phones must be unlocked and connected for paired actions. The receiving phone reviews incoming requests. A paired capture uses a visible countdown and preview before transfer. Direct transfers support up to 8 MB. Use Android’s share sheet for larger files. Local pairing does not stream screens or relay commands over the internet.

## Permissions and limits

Freefall uses installed-app visibility to resolve launchers and share targets. Camera, microphone, Contacts, Nearby, display and accessibility access serve separate features. Only enable the features you need. Local OCR runs in memory. Model-assisted tasks can share selected screen data with your chosen provider. Avoid private information in prompts and review permissions before sharing.

App layouts, language, permissions and Android background restrictions affect reliability. Some apps offer few accessible targets. Complete payments, authentication and destructive steps yourself. Check the final result in the destination app.

## Source map

| Area | Main files |
| --- | --- |
| Home, onboarding and appearance | `Main.kt`, `BluIntro.kt`, `Visuals.kt`, `Palette.kt` |
| Local planning and execution | `Engine.kt`, `TaskState.kt`, `Requests.kt`, `Routes.kt`, `Goal.kt`, `Workflows.kt` |
| Screen, matching, gestures and overlays | `Screen.kt`, `Navigation.kt`, `Touch.kt`, `WakeBorder.kt` |
| Camera, sharing and paired phones | `Photo.kt`, `Contact.kt`, `Main.kt`, `Mesh.kt` |
| Voice | `Sky.kt`, `VoiceInput.kt`, `VoiceTap.kt`, `Commands.kt`, `CommandModel.kt`, `LocalVoice.kt`, `GeminiVoice.kt` |
| Model controller | `BluControl.kt`, `AgentRun.kt`, `AgentJournal.kt`, `AgentAction.kt`, `AgentVision.kt` |

Use the Logcat tags `FreefallAgent`, `FreefallVoice`, `FreefallAction` and `FreefallMesh` to follow progress. Logs contain action types, lengths, counts and change flags. Avoid recording transcripts, account details, screen text or key material.

## Build and test

Use JDK 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22 or newer, Ninja, Bash and the included Gradle wrapper. Set ANDROID_HOME to the SDK directory. Minimum Android version is 10. The app verifies the selected [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15 or vosk-model-small-en-in-0.4), [Whisper Base English Q5_1](https://huggingface.co/ggerganov/whisper.cpp) and the Piper archive. The build script verifies [whisper.cpp v1.9.6](https://github.com/ggml-org/whisper.cpp/releases/tag/v1.9.6) (MIT). Gradle builds the command recognizer for all three Android ABIs. Speech synthesis uses [sherpa-onnx 1.12.30](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.30) with [Piper en_US-ljspeech-medium](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), trained on the public-domain [LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/). The model card is included in the voice download. The runtime includes [eSpeak NG](https://github.com/espeak-ng/espeak-ng) for phonemes. Review its GPL terms and source distribution obligations before distributing this private build publicly.

```sh
./scripts/model.sh
./gradlew :app:testDebugUnitTest :freedive:testControlDebugUnitTest :app:lintDebug :freedive:lintControlDebug :app:assembleDebug
```

For release builds set SKY_STORE to an external keystore and SKY_PASSWORD to its password. The key alias is skydive. Run `./gradlew :app:assembleRelease`. Keep signing files outside Git.

### Build 9 checks

The host suites cover setup, Day and Night rendering, gesture parsing, recipient checks, drawing overlays, app switching, model handoff, speech, local pairing and TLS trust. The release run used local speech pack fixtures. To test live downloads, run `SKY_PACK_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*VoicePacksTest' --rerun-tasks`.

Set `SKY_RENDER_DIR` to an existing directory to export PNG screenshots from `BluRenderTest`. Set `FREEFALL_MOTION_DIR` for the 472-frame fixed-clock intro. Use `--rerun-tasks` if the tests are up to date. Playback at 60 fps illustrates timing. Measure device rendering separately.

Desktop replays used synthetic speech with both English profiles. Of 24 Freefall and Blu command runs, 21 yielded a usable request. The India profile missed requests about battery level, photos and a selfie. Both profiles ignored all three unrelated clips. These samples do not establish real-world accuracy. Test a live microphone, camera hardware, signed-in apps, Google API access and paired devices before relying on a specific workflow.

Interaction references include [Freefall](https://github.com/walidboulanouar/freefall), [TrailNotes](https://github.com/bagumamartin/TrailNotes) and [Clover](https://thecloverproject.com/). See [library integration and licensing](freedive/README.md) for the upstream Freedive attribution.
