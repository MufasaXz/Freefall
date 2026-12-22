# Muse connection

Freefall uses the Apache 2.0 Android port of the [Muse Gadget SDK](https://github.com/facebookincubator/muse-gadget-sdk) from [MuseDive for Android](https://github.com/notef-neighbor/musedive-android/tree/a22d3f5f510221d19452b3d22a1037b0695cf129). The selected Kotlin sources cover pairing, Android Keystore storage, the gadget connection, voice notes and the in-memory test service. See the [license and notices](src/main/assets/licenses/musedive), which also ship in the APK.

Freefall identifies itself during registration, injects verified storage into Bluetooth pairing, disables HTTP redirects and connection retries for single-use requests, bounds incoming data and adds typed chat. It matches voice transcripts to the specific acknowledged user message. A request can return as soon as that message arrives. Freefall supplies its own device guide and exposes no remote input or screenshot tools. Phone actions go through the Android app's existing checks.

This module omits the desktop relay, renderer, control service and remote command handlers. Hardware pairing and account availability depend on Muse.
