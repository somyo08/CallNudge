# CallNudge

An Android app that makes a Fitbit Air vibrate while your phone rings. The band has no screen and shows no notifications, so this lets you feel a call on your wrist.

![CallNudge in light and dark, choosing people, and recent activity. Names and events are made up.](docs/images/screens.png)

CallNudge is an independent hobby project. It is not made, approved or supported by Google or Fitbit. It relies on an unofficial, reverse-engineered way of talking to the band, so a firmware or Google Health update can break it. Do not depend on it for emergencies.

## What it does

- Buzzes from the first ring until the call is answered, declined or missed. A switch limits it to about 5 seconds instead.
- Three strengths: Light, Medium and Hard. Your own vibration setting is put back afterwards, so your alarms stay as they were.
- Buzzes for everyone, only for people you choose, or for everyone except people you choose.
- Says "Ready for calls" only when that is true, and otherwise names what to fix. It also tells you when your last call did not reach the band.
- A home screen widget switches it on and off with one tap. It never shows who called.
- Saves the band's battery: a solid buzz for the first 3 seconds, then a short burst every 3 seconds.

## What it cannot do

- Only calls through a SIM are covered, not WhatsApp or other internet calls.
- It does not react at once. The band sleeps between radio checks and needs a secure connection first, so the buzz starts roughly 1 to 4 seconds after the phone rings.
- The band ends its own Bluetooth link about every 31 seconds. A long call has a gap of a few seconds while it reconnects.
- The band does not report double-taps, so a call cannot be rejected from the wrist. See [docs/double-tap.md](docs/double-tap.md).

## Requirements

A Fitbit Air already paired in the Google Health app, and a phone with Android 12 or later and a 64-bit ARM processor. It has been tested on one phone and band: a Pixel 8a with Android 17 and band firmware 67.20001.254.14.

## Install

1. Download the APK from this repository's Releases page and open it on the phone. Android will ask you to allow installs from that source.
2. Open CallNudge, tap "Turn on" and allow Phone and Nearby devices.
3. Tap "Try it" while wearing the band.
4. Tap "Let it keep running", so Android does not stop the app in the background.

To hear about new versions, add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) or watch its releases on GitHub.

### Check that a download is genuine

Every release is signed with the same key. `apksigner verify --print-certs CallNudge-<version>.apk` should show this SHA-256 fingerprint:

`c8637a8debeb34034644191e9b4d5026f2914701c46773adb7c1957a69bb0fe9`

## Permissions and privacy

CallNudge has no internet permission, so it cannot send anything anywhere. It has no accounts, ads or tracking.

| Permission | Why |
| --- | --- |
| Phone | To know when the phone rings |
| Nearby devices | To reach the band over Bluetooth |
| Notifications | For the notification Android requires while the app is watching for calls |
| Call logs (optional) | Android only reveals who is calling to apps with this permission. Asked for only if you choose people. Your call history is never read |
| Contacts (optional) | To list people to choose from. Asked for only if you choose people |
| Ignore battery optimisation (optional) | So the app can restart itself when a call comes |

The people you choose, and the times of the last 30 events, are stored only on the phone and are left out of backups and phone-to-phone transfers. Caller numbers are not stored. The details are in [PRIVACY.md](PRIVACY.md).

The band's secure channel uses keys that are public in Google's own open-source code, so it does not prove which device is at the other end. CallNudge relies on the Bluetooth pairing for that and only talks to a paired device named "Fitbit Air".

## Build

Needs JDK 17 and the Android SDK (platform 36).

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows, keep the project in a folder with a short path. A release build needs your own signing key: pass `-Pcallnudge.signing=<file>`, a properties file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

## Help and problems

Open an issue and fill in the form. For security problems, see [SECURITY.md](SECURITY.md).

## Licence

CallNudge is under the [MIT licence](LICENSE). The code in `vendor/` keeps its own licences.

## Design

The screens, icon, widget and motion follow [design.md](design.md).

## Credits

The band protocol comes from [fitbit-air](https://github.com/ThoreKoritzius/fitbit-air) by Thore Koritzius (MIT), which builds on Fitbit's Golden Gate (Apache-2.0). `vendor/` holds a copy with the changes in `vendor/callnudge.patch`. All notices are in [licences.txt](app/src/main/assets/licences.txt), which is also inside the app.
