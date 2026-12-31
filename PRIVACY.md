# Privacy

Freefall has no account, no ads and no analytics of its own. There is no Freefall server.

## What stays on your phone

- Hands-free wake words, and speech recognition in the languages you downloaded.
- File search, the similar photo comparison and reading text on the screen.
- Offline drawings and the built-in worked examples.
- Your settings. Android backup is turned off for the app.

## What leaves it, and when

| When you | This is sent | To |
| --- | --- | --- |
| Connect an AI and ask something | Your request, photos you attach and, while Agent mode is on (the default), the text and controls of the app on screen during a task. Screenshots only if you turn them on | The provider you connected |
| Use the mic before your languages are downloaded, with **Online English speech** on | Your voice while you speak | Android’s speech service |
| Use the mic after turning on **Listen with Gemini** or **Listen with OpenAI**, which are off by default | Your voice, when your languages aren’t downloaded, nothing was understood on the phone, or the words are a message for someone | The provider you connected |
| Hear Blu’s answers with **Speak with Gemini** or **Speak with OpenAI** on (the default) | The text of the answer | The provider you connected |
| Speak a request in a language other than English or Hindi | The words, to translate them into a command | The provider you connected |
| Compare prices or ask online | The search words | The search engine, shop or site |
| Ask for a route or a song | The place or the song name | Google Maps, YouTube or the music app you named |
| Ask Blu to message, call or share | What you asked it to send | The app and person you named |
| Ask Blu to message several businesses from a map search | The search words, then your message after you approve the list. New numbers are saved in your contacts | Google Maps, then WhatsApp or Messages |
| Use a linked phone | Commands and files you request | That phone, over your own Wi-Fi or Nearby link |
| Tap the mic with **Live conversation** on | Each sentence you speak until you say stop or stay quiet for a minute, and how each step went. Silence stays on the phone | Nobody, once your languages are downloaded. Google, if you turned on **Listen with Gemini**. Otherwise Android’s speech service |
| Speak to floating Blu with a ChatGPT plan connected | The words so far and the screen’s text, while Agent mode is on, so the plan is ready sooner | OpenAI |
| Finish setup, choose a language or turn on offline voice | A download request | The host of the speech and voice files, such as Hugging Face |

Provider keys and sign-ins are saved on your phone, encrypted with Android Keystore, so they survive restarts and updates. They are left out of backups, and disconnecting a provider removes its saved key. Muse pairing details are protected with Android Keystore. Google’s Nearby and on-device text recognition libraries can send Google their own diagnostics under Google’s privacy policy. Each AI provider handles your requests under its own policy.

## Permissions

Freefall asks when a feature needs one, and works without the rest.

- **Accessibility** lets Blu read visible controls and tap them when you ask. It works only while the phone is unlocked, and skips password fields.
- **All files access** lets Blu find a file by part of its name. Files are not uploaded to search them.
- **Microphone, camera, contacts, phone, notifications and Nearby** serve the feature of the same name.

## Your control

Say “stop” or tap **Stop** at any time. Payments, deletions, permissions and passwords always need you. Turn off access in Android Settings, or uninstall Freefall to remove everything it stored in the app. Files saved to Downloads and Pictures stay.

Questions: open an issue in this repository.
