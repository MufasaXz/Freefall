# Freefall for Android

Freefall 1.0 is a voice and screen assistant for one to three Android phones. It updates earlier installations in place using the same application ID and signing key. The minimum Android version is 10. The floating controller and ChatGPT sign-in require Android 12 or later.

<p align="center"><img src="meet-blu.png" width="235" alt="Meet Blu on a violet halo"> <img src="home.png" width="235" alt="Freefall Home in Night mode"> <img src="day.png" width="235" alt="Home in Day mode"></p>

## Start here

Tap **Continue** after meeting Blu. Setup has four steps.

1. Pick your country from the searchable list. It sets local stores, currency and your English accent. You can change the language in **Settings → Voice & listening → Language**, where **हिन्दी** gives replies in Hindi, or just say “Speak in Hindi”. After setup you can change assistant at the top of **Settings**, or say “Switch to Ultron” or “Switch to Blu”. The figure, colours and voice change together, and both can do the same things. The wake names stay “Hey Blu” and “Hey Freefall” for both. You can also say “Test your voice”, and “Take the tour” to watch the introduction again.
2. Choose **Enable hands-free voice** to use a wake name, or **Continue without hands-free** to type and use the microphone on demand.
3. For actions inside other apps, watch the short setup video, review the steps and turn on **Freefall screen assistance** in Android Accessibility. Android may restrict accessibility services for sideloaded apps. You can choose drawing access alone or skip these permissions.
4. Tap a card to connect **Gemini**, **Muse**, **AgentRouter**, **ChatGPT** or **NVIDIA**. New installations require one verified connection. Existing installations keep their setup.

<p align="center"><img src="step1.png" width="215" alt="Choose your country"> <img src="step2.png" width="215" alt="Choose hands-free listening"> <img src="step3.png" width="215" alt="Choose screen assistance or drawing"> <img src="step4.png" width="215" alt="Choose one of four providers"></p>

After setup, Blu gives a short tour: asking, clicking, finding files, the blackboard, linking phones and using them together. It moves on when Blu finishes speaking. Tap **Next** to go faster, **Skip** to leave or **Mute** to read instead. If you skip it, **Guide** stays on Home so you can watch it later. Once you have watched it all, say or type “Take the tour” to replay it.

If Blu can’t hear you clearly or can’t find an app, chat, contact, file or button, it asks. Answer with the name, “try again”, “skip” or “stop”, by voice or in the small box. Blu puts your answer into the same request and continues from that step. When a page is slow or changes, Blu starts that part again once by itself. It never presses Send a second time.

**Home** has one request box with **Phones** above it. Type a request or tap the microphone. While Blu listens, your words appear as you say them. Tap the arrow to finish without waiting for a pause, the keyboard to type instead, or **Stop listening** to cancel. Use **+** to attach a photo. The picker gives Freefall access to the item you choose. Say “Guide mode” for instructions while you tap, or “Drive mode” to let Blu tap. Say “stop” during a voice session or tap **Stop** on the overlay to take over. Open **Settings → Float Blu** and enable **Blu Control** to use the floating controller and model-guided actions.

Drag floating Blu down to the × to hide it. Tap Blu for eight gestures or tickle with repeated taps for a giggle, a protest, a pout and another laugh. Blu also listens, thinks and follows a touch. First launch uses a longer entrance than the chat screen. Existing installations keep their setup and launcher icon. Choose **Day** or **Night** under **Settings → Appearance**. Change names under **Settings → Voice & listening → Wake name & phone name**. The default responds to “Hey Freefall” and “Hey Blu”.

<img src="blu-icons.png" width="315" alt="Adaptive launcher icons in round, rounded square and monochrome masks">

## Chat with Blu

Say “Hey Blu, what is a mitochondrion?” or type a greeting to start a conversation. Gemini and OpenAI can use the last four turns. A paired Muse uses its own conversation. A request to act, such as “Open Camera”, leaves chat. Ask Blu to draft an email or post, then say “Send this to Maya on WhatsApp” or “Send this letter to maya@example.org using Gmail”. Gmail opens an addressed draft for review. The last shareable result stays in memory for up to five minutes and clears on lock. Try “Share this sketch with my other phone” or “Do the same on Second Phone” after an eligible task.

<p align="center"><img src="chat.png" width="225" alt="A conversation with Blu"> <img src="settings.png" width="225" alt="Day and Night with five settings groups"> <img src="models.png" width="225" alt="AI and model connections"></p>

## Speech and AI

**Online speech** is optional. Turn on **Listen with Gemini** or **Listen with OpenAI** under **Settings → AI model** to let that provider help when your languages aren’t on the phone yet, when nothing was understood, and to check the words of a message. A paired Muse goes first when enabled. Blu sends a voice note and uses the transcript tied to that note. A connected Gemini or OpenAI key with listening on can handle recognition if Muse is unavailable. Without a speech provider, mic taps use Android’s speech service, which may process audio online. Turn off **Settings → Voice & listening → Online English speech** to never use that service. Without a provider connected for voice, mic taps then stay on the phone. Select **English (India)** for Indian English. A supported service can also understand Hindi or mixed Hindi and English. Availability varies by account, Android version and speech service. The meter in **Voice & listening** shows the input level.

**Hindi and Hinglish** work in either script. Common requests, such as a route, a song, volume, brightness, the torch or opening an app, are understood on the phone and start at once. Try “मुझे जयपुर जाना है”, “gaana chala do” or “आवाज़ कम करो”. Songs play on YouTube unless you name another app, and playing the first result needs screen assistance. Other spoken Hindi is translated by your connected model first. In English, “Start navigation to the airport” begins guidance and “Directions to the airport by train” shows the route.

**Blu’s words** come from your connected model when **Speak with Gemini** or **Speak with OpenAI** is on. Blu sends it the short status line, such as “Sent the file to Sam”, and speaks the model’s version in your language. Text read aloud from your screen, clipboard or messages is never sent for this, and lines with codes, links or long numbers stay on the phone. Without a connection Blu uses its own short lines.

**Spoken replies** use Gemini 3.8 speech in the voice you chose when a Gemini key is connected and **Speak with Gemini** is on. Google gives free keys a small number of spoken replies a day for each speech model. Blu moves to the lighter speech models when one runs out, then to your phone’s own voice. The tour and a few common lines are recorded, so they sound the same without a key.

**Muse** accepts a Muse Pair QR or a pairing file. For Bluetooth setup, get a Muse SDK token from [Muse Gadgets](https://gadgets.muse.ai/settings/sdk-tokens), then add Freefall from Devices in Muse on the other phone. Freefall protects pairing details using Android Keystore. Pair separately in **Phones** to transfer files or request actions on another phone. Muse gets the first try at voice, chat and supported tasks. Sharing visible controls is optional. Muse receives no screenshots from this integration.

**AgentRouter** checks your key against the [AgentRouter](https://agentrouter.org/) catalogue and selects a free chat model. For a new key, use Freefall as the name and select No expiration. **NVIDIA** takes a free key from [build.nvidia.com](https://build.nvidia.com/settings/api-keys). Freefall sends one short test request, then uses a light model for tasks and a larger one for drawings. NVIDIA limits how many requests a free key can make each minute. Freefall saves provider keys encrypted on your phone, so you stay connected after a restart or an update. Disconnect a provider to remove its key. **ChatGPT** supports account sign-in or an OpenAI API key. Use a Gemini or OpenAI key for photo analysis, image generation and web price comparisons. Availability, billing and quotas vary by service.

You can connect more than one provider. The newest one is used first and the others wait behind it. If the first one runs out, hits a limit, times out or rejects its key, Blu moves the request to the next one and tells you. A provider only receives screen contents if you allowed it to read screens.

<p align="center"><img src="providers-day.png" width="225" alt="Provider choices in Day mode"> <img src="muse-setup.png" width="225" alt="QR, file and Bluetooth setup for Muse"> <img src="agentrouter-setup.png" width="225" alt="AgentRouter setup"></p>

**Speech on your phone** turns what you say into words without internet. It knows more than 70 languages and mixed Hindi and English. Setup downloads the languages of your phone with the other dependencies, about 32 to 40 MB for each. Change them under **Settings → Voice & listening → Languages you speak**. Choose up to four. With several languages, Freefall tells them apart in every sentence. The app itself contains no models. Every file is checked against a fixed digest and deleted when you remove its language. After an update the download waits for Wi-Fi. No connected AI hears you unless you turn that on.

Your phone also understands everyday Hindi and Hinglish requests by itself, such as “Calculator खोलो”, “Amazon पे earphones search करो”, “कल सुबह साढ़े छह बजे का alarm लगाओ” or “Omar को WhatsApp पर मैसेज भेजो कि मैं रास्ते में हूँ”. Requests in other languages are translated by the connected model.

**Local voice** works independently of a Google account. Until your languages are downloaded, the Android on-device recognizer shows partial results, allows a pause between words and tries the phone’s other recognizer once if a language pack is missing or nothing was heard. The other recognizer is only used while **Online English speech** is on. Android 13 and later may offer a missing language pack. Tap a transcript on Home to correct it.

**Hands-free voice** needs microphone access and a visible foreground service. Allow notifications for session controls. The first setup downloads up to 180 MB of dependencies, including Vosk for the wake name, the recognizer for your languages and, when needed, Piper. Allow about 300 MB of free space during installation. The app checks download digests and reuses completed packs. After the wake name, the recognizer on your phone writes down your request. Wake detection and the rolling audio buffer stay on the phone. Offline spoken replies prefer an installed offline Google voice with the selected accent, then another local Android voice or Piper.

Wait for the wake prompt. Say “Hey Freefall, open camera” or say the name, wait for the wave and give your request. Follow-up listening lasts 45 seconds, or 12 seconds with **Keep listening after a task** off. Locking suspends listening and cancels active commands. When you return, Freefall checks the recorder and recovers after interruptions if hands-free voice is enabled. Use **End session** to stop voice and disconnect phones. Open Freefall again after reboot or a force stop. The Android assistant gesture and Quick Settings tile are optional.

**Connect AI** on Home opens the provider picker. The Gemini and ChatGPT cards accept an API key from [Google AI Studio](https://aistudio.google.com/apikey) or the [OpenAI API platform](https://platform.openai.com/api-keys). Gemini offers a limited free tier. OpenAI API usage is billed separately from ChatGPT. Model availability and quotas depend on the account. Freefall checks the provider’s model catalogue, preferring Gemini 4 Hydrogen when available or a compatible OpenAI model. If Google reports that a model is unavailable, Blu can retry with another supported model from the same key. With a Gemini key, a lighter Gemini model picks each step of a task. The stronger model takes over when a step goes wrong. For a second connection, go to **Settings → AI model**, open the connected provider and tap **Add backup key**. Connect another Gemini or OpenAI key. If the provider reports exhausted quota, Blu announces the change once. A rejected request can be retried with the backup, including a selected photo, or a voice clip if listening is on for both connections. Previous chat history does not carry over. Agent mode applies to both connections. A phone action already in progress is never replayed. Temporary rate limits, bad credentials and network failures leave your connection unchanged. Both keys stay in memory for the current session. Reconnect after Android ends the process.

The connected model handles AI requests, image questions, sketches and searches for this session. Fast phone shortcuts can still run locally. Your phone turns your speech into words by itself, so **Listen with Gemini** and **Listen with OpenAI** are off until you turn them on. With listening on, the provider can receive up to 16 seconds of command audio after a microphone tap or a verified wake phrase, only when nothing was understood on the phone or to check the words of a message. A Gemini key then also hears live conversations directly. When you say the name separately, one command can follow within 12 seconds. Wake detection, uncertain audio and extended follow-ups stay local. **Speak with Gemini** and **Speak with OpenAI** give Blu and Ultron their full voices and are on by default. Guidance and replies can use cloud speech, with local speech as a fallback.

Select **+** and ask “What plant is this?” or “Remove the background”. A photo stays on the phone until you send a request. Tap the cross to remove it. Try “Generate an image of a lakeside cabin” without an attachment. Image creation and editing use the provider’s image model and may require paid access. Tap **Save to Pictures** to keep the result.

**Agent mode** is on by default. During a task in another app, your connected model can receive the visible text and controls of that app, which can include private information. Turn it off under **Settings → Agent mode**, or pause single apps with **Excluded apps**. **Share screenshots** under **Android controls** is a separate choice and starts off. It needs Android 14 and a model that accepts images. Muse has its own choice when you pair it. Use **Float Blu** to open the controller, or try “Use Blu to find the sort menu in Files”. Protected screens and ambiguous controls may require you to finish manually.

<p align="center"><img src="gemini.png" width="225" alt="Google AI Studio key and microphone preference"> <img src="openai.png" width="225" alt="OpenAI session key and optional voice"> <img src="listening.png" width="225" alt="Blu listening on Home"></p>

Home includes [Blu Control](../controller/README.md). Ask Blu directly for timers, conversions, storage, the time anywhere, a place on Maps, a calendar date or a settings page. **Phones** on Home lists your connected phones. **Settings → AI model** connects every provider, including Anthropic, DeepSeek and your own server. These models can handle individual chat questions and drawing prompts. Speech, photo and web features depend on the provider. With an OpenAI key, the OpenAI page there can offer optional live sessions. Live audio or screen sharing has its own permissions. End a live session from its controls or notification. Keep private information off screen while sharing.

Freefall requests Gemini Nano when Android reports a download is available. Google determines device eligibility. It appears as a model to choose only on phones that support it. For public questions, “Ask online” sends a text query to English Wikipedia and “Ask Google” opens Google AI Mode in a browser, subject to availability.

## Try a task

| Example | What to check |
| --- | --- |
| “Open settings” | In Telegram or WhatsApp, Blu looks for that app’s settings. Say “Open phone settings” for Android. |
| “Open Rakesh’s status” | From WhatsApp, opens Updates and looks for one matching visible status. |
| “Send this through WhatsApp to Maya” | Uses the recent draft or attachment. Say “through Messages” for the default SMS app. |
| “Send hello to Maya via SMS” | Uses one exact contact or a spoken phone number. Review in Messages. Carrier fees may apply. |
| “Open YouTube and GitHub in separate tabs on Phone 3” | Requests two Chrome tabs on the named Android phone. “Minimize Chrome” hides Chrome. “Restore Chrome tabs” reopens the retained session. Deleted tabs cannot be recovered. |
| “Telegram pe Study Club group kholo aur latest post padho” | Matches a unique result, checks the chat header and asks before reading the newest identifiable post on screen. |
| “Open Telegram then open the Study Club group then type Meet at six and send it” | Checks the title, draft and Send button. Existing drafts stay untouched. |
| “Follow @rahul on Instagram” | Checks the profile name and Follow button. Following or Requested means Blu can stop. |
| “Play Kesariya on Spotify” | Requests playback directly or checks the first matching song. Try Apple Music, YouTube Music, Amazon Music, JioSaavn or SoundCloud. Account access and player controls vary. |
| “Find unread emails from Maya about tickets in the past week” | Searches the signed-in Gmail mailbox. Filter by sender, recipient, subject, keywords, attachments or time. Add “on the Gmail website” to use a browser. |
| “Open WhatsApp, find Mira then video call her” | Checks the chat title and the video call control. Say “Hang up” while the call controls are visible. Android may give the call exclusive mic access. |
| “Open Instagram, find @rahul and send them a message saying Hi” | Uses the visible username and the profile’s Message action. Check the conversation before sending. |
| “Open Google and search for Lonavala then open the first result” | Checks the matching link. Browser choice or the page layout can require a manual tap. |
| “Camera se ek photo lo aur WhatsApp pe Rahul ko bhejo” | Frame the shot, review the photo and check the intended recipient. |
| “Send a photo from my gallery to Rahul on WhatsApp” | Choose an image in Android’s picker. Review the target app and recipient. |
| “Open Files then tap Downloads then switch to Photos then tap Albums” | Explicit switch requests can span up to four apps. Use the labels on your phone. |
| “Find contact Rahul” | With Contacts permission, one exact match with an international number can open WhatsApp after review. |
| “Draw a heart on my home screen” | With overlay permission, the drawing stays visible after leaving Freefall. |
| “Highlight Search” | Shows a target in the current app. Try “Guide mode” for instructions. |
| “Type wireless earbuds and press Enter” | Checks the focused field, enters the words and submits once when the editor supports Enter. |
| “Do the previous task” | Retries a recent task on this unlocked phone. Blu forgets an unsent message after five minutes or when it taps Send. |
| “Open Dolby Atmos” | Blu checks for an app or audio panel, then looks in Settings. Availability depends on the phone. |
| “Open YouTube and search for piano lessons” | Opens YouTube or the browser. An explicit channel handle can open a channel directly. |

**Settings → Preview before acting** defaults to off. While it is off, Blu sends, types and taps what you asked without a preview. It still asks when it isn’t sure who or what you mean, before your model first reads app screens, and for controls about money, passwords or deleting. Requests from another phone follow that link’s own settings. Turn the preview on to approve each step first. Check message drafts, names and group titles carefully. An attachment can proceed through the share picker only when Freefall can identify the selection. With previews enabled, Blu asks before tapping Send on an attachment. If Freefall cannot establish the recipient or attachment, finish in the app. Blu checks whether “Message” or “Broadcast” is an empty prompt. If the message box already contains the exact text you requested, Blu checks the recipient and uses that draft. A different draft stays intact. A Send tap cannot prove delivery.

CameraX opens a live preview and focuses near the centre. Tap the preview to cancel the three-second countdown. “Take a selfie” uses the front camera. Try “Open camera and zoom to 2x”, “Open the picture” after capture or “Record a video for ten seconds”. Zoom is limited by the camera. Captures and saved drawings go to Pictures/Freefall. “Share a file via Quick Share” lets you select the file and receiving device.

## Circle to Search and shopping

1. Tap **+** on Home and choose a photo or screenshot. Say or type “CTS”, “Circle this” or “Circle to Search” to select an area manually. An explicit request like “compare prices for this shirt” starts the comparison immediately. While viewing an item in another app, say “Hey Blu, circle to search the shirt in this image”. This second option uses a temporary capture on Android 11+ with Freefall screen assistance. Android 14+ supports capturing the app window directly. Locked and protected content is unavailable.
2. Tap the item or draw a loop. **Identify** sends the selected image area and item hint to your connected provider. Pixels outside the oval are masked. Without a connection, read a printed label on the phone or type a search.
3. Check the search terms. Choose **All stores** for your region or choose an individual store, then tap **Compare prices**. The shop or browser receives the search terms. Screen assistance can compare visible, readable prices in a single currency and show up to three matches. The card below uses example prices.
4. Tap a row or say “Open the second item”. Try another shop using the buttons or “Search this on Myntra”. In a supported store app, choose **Review for bag** or say “Add the 750 rupee one to my bag”. Blu checks the product and price again before a single reviewed Add tap. Select sizes, check shipping and complete checkout yourself.

<p align="center"><img src="circle.png" width="215" alt="Circle an item and edit the search"> <img src="prices.png" width="340" alt="Sample results ranked by visible price"></p>

For a price check, Blu can read public retailer listings in your region. Only the product search terms go to the shops. Results show the lowest price found among matching listings. Stores may limit access.

For an automatic comparison, attach a photo on Home and ask “Find a similar shirt and compare prices”. Blu sends a resized photo to your connected provider and uses the identified product name for web search. Blu stays on Home during the search and shows results in chat, with prices and links where available. Prices, variants and stock can change. Try “Best laptop under ₹60,000 for college” and “Check Reddit reviews too” for buying advice.

Try “Flipkart pe shirt search karo aur sabse sasta dikhao” or “Open Amazon and search for linen shirt and add the cheapest one to my cart”. In-app comparisons cover readable results on the current screen. The filter skips ambiguous prices, EMI amounts and identified ads. Store layouts, product variants and app links vary. Some stores may open in the browser or require a manual step.

### Drawing

Type or say “Draw a kitten” or “Draw a blank canvas”. **Ink** traces the lines and **Color** reveals the fills. Tap the selected mode again to replay the animation. **Save PNG** exports a 1536 × 1536 image. “Draw a whale” and “Draw a sleeping kitten” work offline. Attach a photo and ask “Sketch this photo” to trace its shapes and colors on your phone. A connected drawing model can also create original sketches with different pen widths and fills.

Try “Draw Mona Lisa” in Freefall. Blu traces [three public domain paintings](artwork.md) locally, including The Starry Night and Girl with a Pearl Earring. For other subjects like “Taj Mahal” or a variation like “Mona Lisa in space”, Blu tries image generation when your connected Gemini or OpenAI account supports it. Generation can use your provider’s quota. If a model only returns a few marks, try attaching a reference photo.

For detailed drawings in the app, Blu may look up the subject on Wikipedia while the model works, so a picture is ready if the model is slow or fails. It then traces the picture at the top of that article and says which article it used. Only the subject you named is sent to Wikipedia.

For a worked example, try “Solve 2x + 3 = 11” or “Draw a water molecule”. Both work offline. You can also attach a photo of a question and ask “Solve this”. Blu writes the question on the blackboard, thinks it over, then works through it in chalk and explains it aloud. Use **Ask a doubt** below the board to type or speak a question about the solution. The answer is added to the same board. Other questions and doubts need a connected AI. Tap the writing to skip ahead, or use **Replay**, **Mute** and the save button. Check the result, especially for small symbols or handwritten input.

<p align="center"><img src="solution.png" width="230" alt="A solved equation on the blackboard with a doubt answered below it"> <img src="molecule.png" width="230" alt="Water bonding and a balanced equation"></p>

“Draw a cat on my screen”, “Write hello on my screen” and “Draw a smiley on Telegram” create temporary drawings. They let touches pass through. Say “clear” to remove them. Over other apps they stay for a minute, and inside Freefall for 14 seconds. For external drawings, enable **Settings → Android controls → Drawings and wave over apps** or an accessibility service. The drawing permission alone does not grant control of other apps. “Circle inbox” and “Draw an arrow to search” need screen assistance.

<p align="center"><img src="canvas.png" width="235" alt="Kitten sketch in the editor"> <img src="control.png" width="235" alt="Model and screen sharing settings"></p>

## Device and app controls

Try “Set a weekday alarm for 7:30 AM”. Android Clock handles the alarm. On supported Android 16 phones, an active app task can appear in a Live Update with a Stop action. The system decides where to display it.


| Try saying | What happens |
| --- | --- |
| “Turn on the flashlight” | Uses the rear flash after camera permission is granted. |
| “Open the dialer” or “Dial 555 0108” | Opens Phone. You choose when to place the call. |
| “Call Riya on speaker” | Uses one exact saved contact and one number. Without call permission, Blu prepares the number in Phone. |
| “Decline the call” or “Hang up” | Declines a ringing call or ends an active call, respectively. |
| “Put it on speaker”, “Mute me”, “Hold the call” | Uses available in-call controls. Say “Turn off speaker”, “Unmute” or “Resume the call” to reverse a change. |
| “Increase volume” or “Turn the volume down” | Changes call volume during a call and media volume otherwise. |
| “Set media volume to fifty percent” | Applies the nearest supported media volume level. |
| “Lower brightness by 20 percent” or “Set brightness to 45 percent” | Switches to manual brightness. If Android asks, allow **Modify system settings** and return to Freefall. |
| “Turn Wi-Fi off” or “Open Bluetooth settings” | Opens Android’s system controls. Use the system switch to finish. |
| “Show quick settings”, “Battery level”, “Set a timer for five minutes”, “Next song” | Uses Android or the active media session. |
| “Open Photos then tap Albums then scroll down” | Follows visible labels in the same app. |
| “Open Maps and go to saved places” | Checks visible labels and can request an on-device navigation suggestion if available. |
| “Take a photo on Phone 2 and send it back” | Requests a visible capture and a local transfer from the paired phone. |

Ask for phone calls on the device you are using. Android may request Contacts or Phone access. Speaker, microphone and hold commands need screen assistance and a supported call screen. If the call app has exclusive use of the microphone, type your command. Some carriers and dialers do not offer hold.

During a supported video call, try “Draw a joker face on their face” or “Play rock paper scissors”. Freefall processes the visible call window on the device and adds a temporary overlay for you. Other callers see their usual video. Say “clear” to stop.

For Wi-Fi, try “Connect to Wi-Fi named Home with password capital C one two three four five six R small”. In spelling mode, Blu understands “capital C” or “C capital”, digit names, “space”, “dash”, “dot” and “at sign”. Quoted typed passwords keep their spaces. Android 11 or newer can present a WPA2 network for approval. Otherwise enter the details in Android Wi-Fi settings. For privacy, type credentials or use Android settings directly. An online speech provider receives the audio before Blu can recognize a password. Freefall keeps recognized credentials out of recent actions and paired requests.

Try “Pair with Wave via Bluetooth”. A single matching discoverable device can start Android pairing after Bluetooth access is granted. Already paired accessories, ambiguous names and disconnect requests use the system panel. Approve any Android pairing prompts yourself.

Say “Show numbers” and “Tap three”. “Hide numbers” dismisses the labels. Under **Settings → Android controls**, **Excluded apps** pauses screen control for chosen apps. **Recent actions** shows up to twenty action types, outcomes and durations and clears on lock.

Say “Click on Library, then click on Albums” in any app or website. You can start with “Open Clock and click on Timer”. Blu doesn’t click in Android Settings, payment or password apps. Floating Blu turns into a pointer, flies to each control, presses it and turns back. Add “scroll down”, “go back” or “type weekend plans” to the same request, or put “on Phone 2” at the end to do it on a linked phone. Steps can also type, search, follow and send: “Type lo-fi beats and click Search”, “Search Nova Lane on Instagram and follow this user”, “Open message, type are you free and send”. “Search” alone runs what is already typed. Blu scrolls to find a name and asks which one when several match. Payments, deletions, permissions and passwords always need your confirmation. If you only say “Click on this”, Blu numbers the controls so you can pick one.

For unfamiliar apps, use visible labels. In a single ordered list, try “Highlight the second item” or “Dusra result kholo”. Try “In Gallery go to Library then choose Landscapes” or “Use Field Book to open Projects then fill Title with April then turn on Grid”. A local goal supports up to eight steps and fourteen navigation attempts. Freefall can scroll up to five times for a result. It pauses on repeated screens, missing controls or ambiguous recipients. Voice gestures such as “double tap at 210 450” use display pixels and require review.

## Link phones

Open **Phones** on Home and keep both devices unlocked. Choose the same tab on both.

- **Local Wi-Fi** works on the same Wi-Fi or hotspot. Tap **Show pairing code** on one phone and **Scan a code** on the other. Each code lasts two minutes and contains a fresh TLS certificate pin and a one-use token. Tap **Add Phone 3** and show a fresh code to connect a third phone. Guest Wi-Fi may block device-to-device connections.
- **Nearby** uses Google Play services. Keep Bluetooth and Wi-Fi on. Choose **Make visible** on one phone, then **Scan for phones** on the other. Choose a discovered phone and verify the same digits on both before accepting. Radar markers represent discoveries and do not estimate distance.

On the main phone the two live connections have stable slots, **Phone 2** and **Phone 3**. Tap a connected name and choose **Rename on this phone** to use a nickname for this link. A rename keeps its number. On a joined phone, say “Main Phone”. To end a link, say “Disconnect Phone 3” on the main phone or “Disconnect from the main phone” on the other device. Switching tabs keeps established connections.

<p align="center"><img src="phones.png" width="215" alt="Pair over local Wi-Fi"> <img src="nearby.png" width="215" alt="Discover a nearby phone"></p>

With exactly one peer connected, use “my other phone” in a request. When two peers are connected, say the paired name. The Phones screen and session notification show connected and offline names. **Local devices** shows the transport and disconnect controls. Wi-Fi links send a heartbeat every five seconds and time out after 16 seconds without data. The last two peer names are stored locally for status display. If a Wi-Fi link drops, the phones try to reconnect by themselves for up to ten minutes. Nearby links need pairing again.

To move a short note, keep Freefall open on the source phone and say “Copy text from Phone 2 and paste it into Chrome on Phone 1” on the destination. The source chooses and reviews the text. The request expires after 90 seconds. The destination reviews the text and the empty field before pasting. The form stays unsubmitted. Passwords, one-time codes and authentication prompts belong on the original phone.

Keep all phones unlocked during a request. You can keep every phone busy with one sentence: “Open Maps on Phone 2 and draw a boat on Phone 3”, “Open Clock on all phones” or “Write good evening on both phones”. Drawings and writing appear over whatever app is open there, once that phone allows drawing over apps. Say “On Phone 2, play Kesariya on Spotify” or “Find unread emails from Maya in Gmail on Phone 3”. Turning off **Preview before acting** on the receiving phone lets it start supported commands directly. The owner can set a link to review each request. Transfers, video and some private actions can still require approval. Check the result in the destination app.

Try “Click a picture on Phone 2”, then “Send that picture back”. Blu remembers that capture for up to five minutes on the same unlocked link. “Open Gallery on Phone 2 and send the latest three photos back” uses the newest photos Android lets Freefall read. The limit is ten. If you allow selected photos only, Blu stays within that selection.

Part of a file’s name is enough. Say “Find field notes and share it with Maya on Signal”, “Find this file: budget” or “Search downloads for my resume”. Blu checks Downloads, Documents, Pictures, Music, Movies and the rest of shared storage. If one file clearly matches, Blu carries on. If several match, tap one or say “the second one”. Android asks for **All files access** the first time, because other apps’ documents are hidden without it. You can choose the file yourself instead. For apps, Blu looks for a single exact contact name and stops if two contacts share it. Finish in the destination app if the attachment can’t be verified.

Files on a paired phone work the same way. Say “Find budget on Phone 2 and share it with Phone 3”, “…and share it here” or “…on both phones”. The other phone asks its owner before showing matches, unless quick commands are allowed. All phones need the current version.

Attach a photo and say “Send similar pics from my gallery to Maya on Telegram”. Blu compares your newest photos on this phone, shows the closest and waits for you to check them and tap **Send**. No photo leaves the phone for this comparison.

Attach a photo and say “Send this pic to Phone 3”. For videos and other files, try “Share a video on both phones” or “Send a file to Phone 2”. Blu uses the existing Wi-Fi or Nearby connection. In another app, open the file and say “Select this file and share it to Phone 3”. The app needs to expose the item and Share control and grant access to the original. Choose **Freefall** in Android’s share sheet if prompted. If the item is ambiguous or protected, use “Send a file” to open Android’s picker. WhatsApp and Messages can require a final selection or Send tap. Some SMS apps cannot attach every file type.

Use the current version on all connected phones for streamed transfers up to 512 MB per file. The receiver saves to **Downloads / Freefall** after checking the file length and SHA-256 digest. Enable **Receive files automatically** on a trusted link to skip the receiving prompt while routine reviews are off. Locking the device or disconnecting clears file and quick command permissions. Paired camera requests keep their visible countdown. Local pairing does not stream screens or relay commands over the internet.

<p align="center"><img src="paired-Night.png" width="215" alt="Paired phone handoff in Night mode"> <img src="android-controls.png" width="215" alt="Android permissions and recent actions"> <img src="voice-settings.png" width="215" alt="Voice preferences and input level"></p>

## Permissions and limits

Freefall uses installed-app visibility to resolve launchers and share targets. Camera, microphone, Contacts, Nearby, display and accessibility access serve separate features. Only enable the features you need. Local OCR runs in memory. Model-assisted tasks can share selected screen data with your chosen provider. Avoid private information in prompts and review permissions before sharing.

App layouts, language, permissions and Android background restrictions affect reliability. Some apps offer few accessible targets. Complete payments, authentication and destructive steps yourself. Check the final result in the destination app.

## Source map

| Area | Main files |
| --- | --- |
| Home, onboarding and appearance | `Main.kt`, `BluIntro.kt`, `BluPose.kt`, `Backdrop.kt`, `FrameMotion.kt`, `HomePrompt.kt`, `SetupStage.kt`, `Tour.kt`, `Composer.kt`, `Visuals.kt`, `Palette.kt` |
| Local planning and execution | `Engine.kt`, `TaskState.kt`, `Requests.kt`, `Routes.kt`, `Goal.kt`, `Workflows.kt` |
| Calls and device controls | `PhoneCall.kt`, `DeviceControls.kt`, `DisplayRequest.kt`, `CallArt.kt` |
| Screen, matching, gestures and overlays | `ClickTask.kt`, `BluCursor.kt`, `Screen.kt`, `ScreenFrame.kt`, `Navigation.kt`, `RowRequest.kt`, `Touch.kt`, `WakeBorder.kt` |
| Circle to Search and shopping | `VisualSearch.kt`, `CircleSelection.kt`, `Shopping.kt`, `PriceCard.kt`, `Research.kt`, `ResearchPage.kt` |
| Blackboard and doubts | `Study.kt`, `ChalkBoard.kt`, `BluScene.kt` |
| Files and similar photos | `FileTask.kt`, `FileFinder.kt`, `FileDesk.kt`, `PhoneFiles.kt`, `SimilarPhotos.kt` |
| Sketches and photos | `DotSketch.kt`, `PhotoSketch.kt`, `SketchReveal.kt`, `InkPlayback.kt`, `BluInk.kt`, `ImageStudio.kt`, `ImageRequests.kt` |
| Camera, sharing and paired phones | `Photo.kt`, `Contact.kt`, `Main.kt`, `Mesh.kt`, `PhoneHistory.kt`, `GalleryBatch.kt`, `PairCode.kt`, `NearbyRadar.kt` |
| Voice | `Sky.kt`, `VoiceInput.kt`, `WakeCommand.kt`, `VoiceTap.kt`, `Commands.kt`, `CommandModel.kt`, `LocalVoice.kt`, `CloudVoice.kt` |
| Model controller | `BluControl.kt`, `AgentRun.kt`, `AgentJournal.kt`, `AgentAction.kt`, `AgentVision.kt` |

Use the Logcat tags `FreefallAgent`, `FreefallVoice`, `FreefallAction` and `FreefallMesh` to follow progress. Logs contain action types, lengths, counts and change flags. Avoid recording transcripts, account details, screen text or key material.

## Build and test

Use JDK 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22 or newer, Ninja, Bash, Git and the included Gradle wrapper. The speech library needs [Rust](https://rustup.rs) with `rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android`. Set ANDROID_HOME to the SDK directory. Minimum Android version is 10. The app verifies the selected [Vosk English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15 or vosk-model-small-en-in-0.4), [Whisper Base English Q5_1](https://huggingface.co/ggerganov/whisper.cpp) and the Piper archive. The build script verifies [whisper.cpp v1.9.6](https://github.com/ggml-org/whisper.cpp/releases/tag/v1.9.6) (MIT). Gradle builds the command recognizer for all three Android ABIs. Speech synthesis uses [sherpa-onnx 1.12.30](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.30) with [Piper en_US-ljspeech-medium](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), trained on the public-domain [LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/). The model card is included in the voice download. The runtime includes [eSpeak NG](https://github.com/espeak-ng/espeak-ng) for phonemes. See the eSpeak NG GPL terms and source distribution obligations when distributing a build.

```sh
./scripts/model.sh
./gradlew :app:testDebugUnitTest :controller:testControlDebugUnitTest :muse:testDebugUnitTest :muse:lintDebug :app:lintDebug :controller:lintControlDebug :app:assembleDebug
```

For release builds set SKY_STORE to an external keystore and SKY_PASSWORD to its password. Use FREEFALL_KEY_ALIAS to select the signing key if the alias differs from freefall. Run `./gradlew :app:assembleRelease`. Keep signing files outside Git.

### Verification

The host suites cover setup, Day and Night rendering, gesture parsing, recipient checks, drawing overlays, app switching, model handoff, speech, local pairing and TLS trust. The release run used local speech pack fixtures. The pairing suite sends data through the app’s TLS host and client contexts. The simulated store test checks that a confirmed item is added once and that a changed price stops the action. To test live downloads, run `SKY_PACK_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*VoicePacksTest' --rerun-tasks`.

Set `SKY_RENDER_DIR` to an existing directory to export PNG screenshots from `BluRenderTest` and `BrandAssetsTest`. Set `FREEFALL_MOTION_DIR` for the 472-frame fixed-clock intro and `FREEFALL_GESTURE_DIR` for the Home entrance, eight tap gestures and the sleeping kitten sketch. Use `--rerun-tasks` if the tests are up to date. Playback at 60 fps illustrates timing. Measure device rendering separately.

Earlier desktop replays used synthetic speech with both English profiles. Of 24 Freefall and Blu command runs, 23 yielded a usable request. The India profile missed the wake cue for a selfie request. Both profiles ignored all three unrelated clips. These samples do not establish real-world accuracy. Test a live microphone, camera hardware, signed-in apps, provider access and paired devices before relying on a specific workflow.

The app ships the controller’s MIT license, Muse pairing notices and font and library licenses in its assets.
