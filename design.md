# CallNudge redesign

Build from this file and the app's code alone. Package `io.github.somyo08.callnudge`, minSdk 31, target 36, Android framework only: no new library, no new permission. Lengths are dp, text sizes sp.

## 1. The idea

One calm black and white page answers two questions at a glance: is it on, and will it buzz? A large sentence gives the answer and, if something is wrong, the one button that fixes it. Solid black (near-white in dark theme) means "on", "chosen" or "needs you"; everything else is quiet grey and empty space.

- **Moved behind one tap:** who can buzz you, the log, limits, privacy, licences.
- **Removed:** raw error codes (still under Details), the teal icon, the action bar, the permanent battery button (shown only while needed).
- **Still reachable:** main switch, three caller modes, people, three strengths, whole-call switch, test, battery exemption, log.
- **No control for** `rhythm` or `calmLink`: they stay as saved.

## 2. Tokens

One set for app and widget, in `values/colors.xml` and `values-night/colors.xml`. No colour or text size is written anywhere else, except inside the launcher icon.

| Colour role | Light | Dark | Use | Contrast, light / dark |
| --- | --- | --- | --- | --- |
| `page` | #FFFFFF | #111111 | Window, splash | - |
| `surface` | #F2F2F2 | #1F1F1F | Main switch, unchosen tiles, search field, widget when not on | - |
| `ink` | #111111 | #E6E6E6 | Main text, icons, solid fill | on page 18.9 / 15.1, on surface 16.9 / 13.2 |
| `quiet` | #505050 | #B3B3B3 | The one grey for text; outlines of switches, radios, boxes and pills | on page 8.1 / 9.0, on surface 7.2 / 7.9 |
| `on_ink` | #FFFFFF | #111111 | Text and icons on solid fill | on ink 18.9 / 15.1 |
| `on_ink_quiet` | #C4C4C4 | #454545 | Quiet text on solid fill | on ink 10.8 / 7.7 |
| `edge` | #858585 | #7A7A7A | 1 dp outline of `surface` shapes, only with raised contrast | on page 3.7 / 4.4, on surface 3.3 / 3.8 |
| `hairline` | #DADADA | #3A3A3A | 1 dp outline of the plain widget. Decoration | - |
| `ripple` | #1A111111 | #1AE6E6E6 | Touch, 10% | - |
| `ripple_on_ink` | #33FFFFFF | #33111111 | Touch on solid fill, 20% | - |

- There is no red. A fault is shown by the alert icon and words.
- **Raised contrast:** main switch, unchosen tiles and search field have no outline by default. When `UiModeManager.getContrast()` is 0.5 or more (API 34 and up, read in `onResume`), they get a 1 dp `edge` outline.

| Text style | Size / line | Weight | Use |
| --- | --- | --- | --- |
| `Text.Title` | 36 / 44, letter spacing -0.02 | 500 | The headline, screen titles |
| `Text.Body` | 16 / 24 | 400 | Rows, line under a title (`quiet`) |
| `Text.Strong` | 16 / 24 | 500 | App name, buttons, strength labels, main switch |
| `Text.Small` | 14 / 20 | 400, `quiet` | Second lines, captions, results, times (`fontFeatureSettings="tnum"`) |
| `Text.Section` | 14 / 20 | 500, `quiet` | Section and day headings |

Parent: `@android:style/TextAppearance.DeviceDefault`, which carries the phone's own font. Use `textFontWeight`; set `lineHeight` in the view style. Only the widget uses other sizes.

- **Spacing:** 4, 8, 12, 16, 24, 32, 40. Side margin 24. Content at most 560 wide, centred. Gap before a section 40, or 32 when a row comes before it; heading to content 12.
- **Shape:** pills 48 high, radius 24, side padding 24. Tiles 24 outside, 4 where they meet. Search field 24. Check box 4. No shadows, no cards.
- **Rows:** at least 56 high, 72 with a second line, vertical padding 12, full-width touch area.
- **Icons:** 24, 2 wide round strokes, tinted by role; paths in Appendix A. To line up with the text edge, shift the app mark and alert icon 3 towards the start and row chevrons 7 towards the end. Chevrons are `quiet`.

**Theme.** Parent `@android:style/Theme.DeviceDefault.DayNight`; `windowActionBar` false, `windowNoTitle` true, `windowBackground` and `windowSplashScreenBackground` `page`, `colorAccent` and `colorControlActivated` `ink`, `colorControlHighlight` `ripple`, `textColorHint` `quiet`, `forceDarkAllowed` false, both system bars transparent, `enforceNavigationBarContrast` false, light bar icons only in dark theme.

## 3. Main screen

One `ScrollView` with one column.

```
READY                                      BLOCKED
+--------------------------------------+   +--------------------------------------+
| (C) CallNudge                        |   | (C) CallNudge                        |
|                                      |   | (!)                                  |
| Ready for calls                      |   | Bluetooth is off                     |
| Your band buzzes when this phone     |   | CallNudge needs it to reach your     |
| rings. Internet calls, like ...      |   | band.                                |
| [ Your last call didn't buzz     > ] |   | (# Turn on Bluetooth #)              |
| (  Buzz for calls           (==O)  ) |   | [ Your last call didn't buzz     > ] |
|                                      |   | (  Buzz for calls           (==O)  ) |
| Strength · tap one to feel it        |   |                                      |
| /----------++----------+/##########\ |   |   (the rest as on the left)          |
| | Light    || Medium   |#Hard     v# |   |                                      |
| | . . . .  || | | | |  |#||||||||||# |   |   [ ] = only when it applies         |
| \----------++----------+\##########/ |   |   # = solid                          |
| Strong pulses, about 8     ( Try it )|   |                                      |
| a second.                            |   |                                      |
| Keep buzzing until I answer   (==O)  |   |                                      |
| Buzzes for 3 seconds, then briefly   |   |                                      |
| every 3 seconds.                     |   |                                      |
|                                      |   |                                      |
| [ Keep working in the background > ] |   |                                      |
| Who can buzz you                 >   |   |                                      |
| Everyone                             |   |                                      |
| Recent activity                  >   |   |                                      |
| Buzzed for a call, 14:02             |   |                                      |
| [ Add to home screen             > ] |   |                                      |
| About                            >   |   |                                      |
+--------------------------------------+   +--------------------------------------+
```

1. **App name:** `ic_stat_callnudge` in `ink`, 8 gap, "CallNudge" `Text.Strong`, 48 high. It scrolls away.
2. **Headline** (section 4), 16 below: alert icon for a fault (8 below it), title, 8, line, 16, button. It is the **only solid button in the app**.
3. **Last-call row**, 16 below, only while the last call did not buzz: "Your last call didn't buzz", second line "{reason}, {time}", chevron. Opens Recent activity. See "Last call" below.
4. **Main switch "Buzz for calls"**, 24 below: a `Switch` whose own text is the row, 72 high, radius 36, fill `surface`, padding 24 start and 20 end, `Text.Strong`. It stays grey when on; only the switch itself fills. On: saves, then starts the service if ready, otherwise asks for permissions. Off: saves and stops the service. It shows the saved wish; the headline tells the truth.
5. **Strength**, heading "Strength · tap one to feel it". Three `RadioButton`s in a horizontal `RadioGroup`, equal width, 4 apart. Each is a subclass, `PulseOption`, without a button drawable: at least 80 high, padding 12, label at top start, 16 tick at top end when chosen, pulse strip at the bottom. Unchosen: `surface`, corners 24 at the group's outside and 4 inside, `ink` label and bars. Chosen: `ink` fill, all corners 24, `on_ink` label, bars and tick.
   - **The strip is the true rhythm to scale.** It is as wide as the tile minus 24, at most 160, and stands for 1.2 seconds. A bar 3 wide with round ends marks each pulse: Hard every 120 ms (10 bars), Medium every 300 ms (4), Light about every 300 ms (4). Medium and Hard bars are 16 high, Light 8, centred. Compute them from `BuzzStyle.beatMillis ?: 300`, never by hand.
   - **Tap:** saves the style if it changed, then plays a test, also when it was already chosen. If permissions are missing it only saves. During a test it saves but starts no second test. The phone's tick and the lighting of the bars come only if a test really starts. Use `OnClickListener`, not the group's change listener.
6. **Test row**, 12 below the tiles, at least 48 high: text at the start (`Text.Small`, may grow), 16 gap, outlined pill at the end (no fill, 1 dp `quiet` outline, `ink` text). A mark, 20 in size with an 8 gap, may stand before the text. Text above the pill, 12 apart and both at the start, when `fontScale` is over 1.15.

| Test state | Pill | Text | Mark |
| --- | --- | --- | --- |
| No result | Try it | Caption of the chosen strength. Light: "Uses your band's own strength setting." Medium: "Strong pulses, about 3 a second." Hard: "Strong pulses, about 8 a second." | none |
| Running | Testing… | Reaching your band. | band icon, animation 3 |
| Running for 8 s | Testing… | Still working. This can take up to a minute. | the same |
| Ended | Try it | Appendix B | tick if accepted, alert if failed, otherwise none |

   Bluetooth off: do not start, show that line from Appendix B. The pill stays enabled; taps during a test do nothing. A result older than 10 minutes gives way to the caption on the next return to the app. When a test starts and when it ends, bring this row on screen if it is not fully visible (`requestRectangleOnScreen`), without moving focus.
7. **"Keep buzzing until I answer"**, a `Switch`, 8 below. Second line when on: "Buzzes for 3 seconds, then briefly every 3 seconds." if `Prefs.rhythm` is `ECO`, otherwise "Buzzes until the phone stops ringing." When off: "Stops after 5 seconds at most."
8. **Links**, 16 below, no heading, each with a chevron:
   - **"Keep working in the background"**, "Without this, Android may stop it and calls won't buzz." First, and only while the battery exemption is missing and the headline does not offer it. Opens the exemption question.
   - **"Who can buzz you"**, second line "Everyone"; "Only {n} people" / "Only 1 person"; "Everyone except {n} people" / "Everyone except 1 person"; "None chosen yet" if a list mode has nobody; "Everyone buzzes until you allow Call logs and Contacts." if a list mode lacks access. Opens People.
   - **"Recent activity"**, second line the newest call outcome (Appendix B) and time, such as "Buzzed for a call, 14:02", or "No recent calls". The time has the date only if it was not today: "26 Dec 14:02".
   - **"Add to home screen"**: if `isRequestPinAppWidgetSupported` and no widget is placed. Calls `requestPinAppWidget`.
   - **"About"**.

**Last call.** One pure function, `lastCall(log)`, serves items 3 and 8. A call runs from its "Incoming call" line to the next one, and counts once "Call answered or ended" has followed; lines after that still belong to it, because "Band buzzed {n} times" is written after the end. With "Band buzzed {n>0} times" it **buzzed**; else with "Lost the band while buzzing" it **buzzed, then lost the band**; else with "Band did not respond" it **didn't buzz**, for the reason in Appendix B of the latest such line; else it has no outcome. Item 3 shows for "didn't buzz" and goes after the next call that buzzes. Item 8 also counts "Call from someone you set not to buzz", which stands alone. While `SharedAir.callActive` is true, keep the previous answer and look again every second, until `onPause`; otherwise the row would flash up before a good call's last line arrives.

**Control drawings.** Switch track 52 x 32, radius 16: on `ink`; off no fill, 2 dp `quiet` outline. Thumb: 24 and `on_ink` when on, 16 and `quiet` when off, 28 while pressed, centred in a 32 square, as an `AnimatedStateListDrawable`. Radio: 20 circle, 2 dp `quiet` outline; chosen 2 dp `ink` outline and a 10 dot. Check box: 20 square, 2 dp `quiet` outline; ticked `ink` fill with an `on_ink` tick. A second line inside a `Switch` or list row is part of the same text, styled with spans, so that TalkBack reads one item.

## 4. The headline

Decided by one pure function, `headline(facts: Facts): Headline`, in `Headline.kt`. First match wins. The widget uses it too.

| # | State | When | Title | Line | Button and target |
| --- | --- | --- | --- | --- | --- |
| 1 | SETUP | not ready, switch off | Feel calls on your wrist | Android will ask for {missing}, to {purpose}. Notifications are optional. | "Turn on": the same as the switch |
| 2 | PERMISSION (!) | not ready, switch on | Needs permission | Allow {missing} so CallNudge can {purpose}. | "Allow access": ask |
| 3 | OFF | switch off | Off | Calls won't buzz your Fitbit Air. | none |
| 4 | NOT_RUNNING (!) | `startBlocked` | Not watching for calls | Calls won't buzz until it starts. | "Try again": `CallWatchService.start` |
| 5 | BLUETOOTH_OFF (!) | adapter off | Bluetooth is off | CallNudge needs it to reach your band. | "Turn on Bluetooth": `ACTION_REQUEST_ENABLE`; if that throws, Bluetooth settings |
| 6 | NOT_PAIRED (!) | `paired` is false | No Fitbit Air paired | Pair it in the Google Health app, then come back. | "Check again": ask again |
| 7 | NO_SIM (!) | `simCount` is 0 | No active SIM | Put in a SIM or turn one on. Internet calls don't buzz. | none |
| 8 | NOBODY (!) | only-chosen mode, callers visible, nobody chosen | Choose someone to start | Until you do, no call will buzz. | "Choose people": People |
| 9 | RESTRICTED (!) | `isBackgroundRestricted` | Android limits CallNudge | Calls may not buzz. In settings, open Battery and allow background use. | "Open settings": app details |
| 10 | NO_CALLER_ACCESS | a list mode, callers not visible | Buzzing for everyone | To pick people, allow Call logs and Contacts. They stay on this phone. | "Allow access": People, which asks at once |
| 11 | NOT_EXEMPT | battery exemption missing | Ready for calls | Android may stop CallNudge to save battery. Then calls won't buzz. | "Let it keep running": exemption question |
| 12 | READY | otherwise | Ready for calls | by mode, below | none |

- (!) means the alert icon. `{missing}`: "Phone", "Nearby devices" or "Phone and Nearby devices". `{purpose}`: "notice calls", "reach your band", or "notice calls and reach your band".
- **READY line.** Everyone: "Your band buzzes when this phone rings. Internet calls, like WhatsApp, don't count." Only chosen: "Only the person you chose can buzz your band." / "Only the {n} people you chose can buzz your band." Except: "Everyone except the person you chose can buzz your band." / "Everyone except the {n} people you chose can buzz your band." / with nobody chosen "Everyone can buzz your band until you choose who can't."
- **One text.** Title and line are one `TextView` with spans: one heading, one live region.
- **Unknown is not a fault.** `paired` and `simCount` are nullable, and null never matches. `simCount` is `activeSubscriptionInfoList?.size`. Any exception gives null.
- **`paired`:** ask `isAirPaired` only while Bluetooth is on, and accept "false" only if it is still on when the answer comes. Keep the last answer in a process-wide object and use it until a new one arrives.
- **`startBlocked`** means "not running". After `onResume` or "Try again" has called `start`, treat it as false, and hold back the widget refresh too, until it changes or 1 s has passed. Then draw what is true.
- **"Check again" and "Try again"** read "Checking…" for at least half a second. If nothing changed, the line becomes "Still no Fitbit Air paired. Pair it in the Google Health app, then come back." or "It still won't start. Calls won't buzz until it does.", until the next return to the app. While the button reads "Checking…", the rest of the headline stays as drawn, also when it already says "Still …".
- **If a control that goes away had focus,** TalkBack focus moves to the headline and keyboard focus to the main switch. Android clears TalkBack's focus when a question or another screen opens, so remember what was tapped: if that is gone afterwards, focus moves once the window is in front again. On People the same goes for "Allow access" and the chosen mode.
- **Never shown:** a ringing call (the app gets no redraw when it ends) and "band out of reach" (the link drops for a second about every 31 s; only a call or test can tell).

**Permissions**
- Always request the full `Prefs.permissions()`, so that Notifications is asked too. Judge and name only Phone and Nearby devices; a refused Notifications permission blocks nothing.
- Between the tap that asks and the answer, do not redraw. An empty answer changes nothing but ends the wait.
- **Refused for good:** something needed is still missing, `shouldShowRequestPermissionRationale` is false for all that is missing, and either it was true for one of them before asking, or this is the second such answer in a row. Tapping beside the question twice therefore counts as refused, on purpose: Android cannot tell the two apart. Save this for each group (basic, callers), clear it once granted, keep "before asking" through rotation.
- Then states 1, 2 and 10 say "Allow {missing} in Android's settings, under Permissions." with the button "Open settings" (app details). For state 10, {missing} is "Call logs and Contacts" or the one that is missing.
- Any other control that would ask (main switch, "Try it") then scrolls to the headline and moves focus there. Android's settings open only from a button that says so.

## 5. The other screens

People, Recent activity and About are **separate activities**, `exported="false"`: Android then gives transition, back preview and saved state without code of ours. Each has a fixed top bar, 56 high, with a 48 x 48 back button ("Back"), and its visible title as its `label`.

### People (`PeopleActivity`)
```
| <   ( search  Search names or numbers   x )   |  fixed; search only in the two list modes
| Who can buzz you                              |  from here on it scrolls
| ( ) Everyone                                  |
| (o) Only some people                          |
| ( ) Everyone except some people               |
| 3 chosen                                      |  only in the two list modes, like the list
| Anna Berg                                [v]  |
| Sam Lee                                       |
| 020 7946 0018                            [ ]  |  number only if two people share a name
```
- **Structure:** one `ListView`. Its header holds the title, 8, the radios (56 high, circle at the start, 16 gap), 8, and the count line. With "Everyone" the list has no rows, and contacts are not read.
- **Choosing a mode** saves at once. A list mode without caller access asks for it, also at once when the screen opens in that state, as from headline 10. It asks like this once per opening; after that only the button does.
- **Without caller access** the screen stays open. In place of count, search and list: "Everyone buzzes until you allow Call logs and Contacts. They stay on this phone." and an outlined pill "Allow access", or "Open settings" if refused for good. Check again on each return.
- **Count line,** only-chosen mode: "{n} chosen"; except mode: "{n} won't buzz you"; nobody: "None chosen yet". It changes at each tick without motion.
- **Search:** `surface`, 48 high, radius 24, hint in `quiet`, no keyboard until touched. The clear button ("Clear search") shows only with text and returns focus to the field. When the words change, scroll the header away. While searching, a fixed line under the bar says "1 match" or "{n} matches"; its text is set 1 s after the last key. With "0 matches", TalkBack reads this line only, not the message row, which changes at every key.
- **Rows:** one `CheckedTextView` each, names wrap. A tick is saved at once and the row stays put. Those chosen when the list loaded come first. A chosen person missing from the contacts stays, with "No longer in your contacts".
- **Messages** are a row just below the header: "Loading contacts…"; "No contacts with a phone number."; "No match for “{words}”."; "Couldn't read your contacts." with an outlined pill "Try again". In the last case the chosen people are still listed, so that they can be unticked, without "No longer in your contacts".
- **Rotation** keeps the words, the loaded list, its order and the scroll position.
- **Files:** `PeopleList.kt` (pure: order, search, what shows), `PeopleScreen.kt` (draws it), `Page.kt` (what these three screens share).

### Recent activity (`HistoryActivity`)
- Title "Recent activity", line "The last 30 events. They never say who called." Text button "Details" / "Hide details" at the end of the top bar, 48 high, `Text.Strong`.
- Day headings: "Today", "Yesterday", then "26 Dec"; 24 above, 4 below. No dividers.
- One line per entry, at least 48 high: words `Text.Body` at the start, hours and minutes `Text.Small` at the end, in the phone's 12 or 24-hour setting.
- "Phone rang", "Ringing stopped", "Test started" and "Watching for calls" show only with details on, and so does "Didn't buzz: {reason}" if that same call buzzed after all.
- Details also adds seconds to the time and the original saved message, codes included, as a second line.
- Nothing to show: "Nothing yet". Updates live, without motion or announcement. Words are in Appendix B; saved lines never change.
- **Files:** `HistoryScreen.kt` draws it.
- Saved times have no year: take the latest one that is not in the future. If a time cannot be read, show it as saved under the heading "Earlier".

### About (`AboutActivity`)
Title "About", line "CallNudge {versionName}". Section headings with `Text.Body`:
- **What it can't do:** "Only SIM calls count, not WhatsApp or other internet calls." "The buzz starts about 1 to 4 seconds after the phone rings, and a long call can have a gap of a few seconds." "You can't answer or reject a call from the band."
- **Privacy:** "CallNudge has no internet permission, so it can't send anything anywhere. Your settings, the people you choose and the last 30 events stay on this phone and out of backups."
- **Good to know:** "This is a hobby project, not made or approved by Google or Fitbit. An update to the band can break it. Don't rely on it in an emergency."
- Rows: "Permissions and app settings" (app details) and "Licences": the same activity with an extra and the title "Licences", showing `assets/licences.txt` in a list, one item per paragraph, without the file's own line wrapping and heading marks (`Licences.kt`, pure). `AboutScreens.kt` draws both.

## 6. Motion

Calm throughout, with one lively moment: the test result. Only a change seen on screen moves; the first drawing after `onResume` never does.

| Curve (`PathInterpolator`) | Values | Time |
| --- | --- | --- |
| `spatial` (move, resize, corners) | 0.27, 1.06, 0.18, 1.00 | 350 ms |
| `lively` (result mark only) | 0.42, 1.67, 0.21, 0.90 | 350 ms |
| `effect_fast` (colour, fade on touch) | 0.31, 0.94, 0.34, 1.00 | 150 ms |
| `effect` (text and row fades) | 0.34, 0.80, 0.34, 1.00 | 200 ms |

| # | Trigger | What happens | If interrupted |
| --- | --- | --- | --- |
| 1 | A switch, or the headline changes on screen | Thumb slides (built in, 250 ms) and changes size, `effect_fast`. New headline text is set at once and fades from 0.3 to 1, `effect`. Phone, for a switch: `TOGGLE_ON` / `TOGGLE_OFF` | Continues from where it is |
| 2 | A strength is tapped | Old and new tile: corners `spatial`, fill and tick `effect_fast`. Only if a test starts: all bars of the new tile drop to 50%, then each lights on its true beat, once, 1.2 s, linear. Phone: `SEGMENT_TICK` at the tap, before the test starts, and then no `REJECT` within 0.5 s | A new choice leaves all bars lit and starts its own |
| 3 | Test running for 300 ms | The band icon fades 1 to 0.5 and back, 800 ms each way, repeating | Any end: to 1 in 150 ms, then 4 |
| 4 | Test ends while on screen | Accepted: tick scales 0.6 to 1, `lively`; text fades, `effect`. Failed: fade only, phone `REJECT`. Stopped or busy: fade only | A new test replaces it at once |
| 5 | A row or button appears or goes, or the test row changes size | `TransitionManager`, together: `ChangeBounds` `spatial`; `Fade` in 200 ms, out 150 ms | Continues from the current layout |
| 6 | Person ticked | Tick drawn with `trimPathEnd`, `effect_fast`. Radio marks cross-fade in 150 ms | Reverses |
| 7 | A pill is pressed | Corner radius 24 to 12, back on release, `spatial`, with the ripple | Reverses |
| 8 | Moving between screens | Android's own transition | Handled by Android |

- **Phone vibration:** none between the start of a test and its result, none on success: it would blur what the wrist feels. Below API 34 use `CLOCK_TICK` for the toggle and segment ones.
- **Remove animations** (`ValueAnimator.areAnimatorsEnabled()` false, checked before each start): final states at once, 3 does not run, the words are enough. Haptics stay.
- **Battery saver:** the sweep in 2, and 3, stay still.
- **Never animate:** log, counts, contacts loading or being searched, theme change, app start.
- **Budget:** 0 frames while idle; at most 3 animators plus the ripple (one per tile); no animator, timer or callback after `onPause`. Animate alpha, scale and position only, except 2, 5 and 7.

## 7. Widget and icon

### Icon
Create the five files in Appendix A under `app/src/main/res/`. In the manifest set `android:icon="@mipmap/ic_launcher"`. Delete `drawable/ic_buzz.xml` and add to `values/drawables.xml`: `<item type="drawable" name="ic_buzz">@drawable/ic_stat_callnudge</item>`. The notification then has the new icon without a change in the service. The splash uses the launcher icon by itself.

### Widget
One widget, resizable sideways. **Small** (2x1, default): the whole tile is the switch and fills with `ink` when on. **Wide** (from 3x1): adds a switch, and the strength where it fits; the rest opens the app. No test, no strength choice, no sign of a call.

| State (from `headline`) | State text, small / wide | Look | Tap |
| --- | --- | --- | --- |
| SETUP, PERMISSION | Set up / Needs permission | plain, alert icon | opens the app |
| OFF | Off | plain | turns on |
| NOT_RUNNING | Not running | plain, alert icon | opens the app |
| BLUETOOTH_OFF | Bluetooth off | plain, alert icon | `ACTION_BLUETOOTH_SETTINGS` |
| NOT_PAIRED | No band paired | plain, alert icon | opens the app |
| NO_SIM | No SIM | plain, alert icon | opens the app |
| NOBODY | No one chosen | plain, alert icon | opens the app |
| RESTRICTED | May not buzz | plain, alert icon | opens the app |
| all others | On / On · Hard (`BuzzStyle.label`) | filled | turns off |

SETUP and PERMISSION look the same: "Set up" on small, "Needs permission" on wide. With an alert, the wide switch is hidden and the whole widget has the one action.

| `SizeF` keys | Layout |
| --- | --- |
| 110 x 96 | Padding 16. Icon 24 at top start; at the bottom the state, below it "CallNudge". Lower than 96, icon and text would overlap |
| 200 x 80 | Side padding 16. Icon 28, gap 16, the two lines in the middle, `Switch` at the end. State without the strength |
| 270 x 80 | The same with side padding 24 and the strength: "On · Medium" needs this width |
| 110 x 40, 200 x 40, 270 x 40 | Fallback for low cells. Icon 24, gap 8, the two lines beside it, side padding 12 (small, 8 at the end) or 16 (wide), switch on wide, strength at 270 |

- **Text:** state 20 in a 26 line (24 is too low for some phone fonts), weight 500, "CallNudge" 12/16 quiet; in the 40-high fallback 14 in a 20 line and 12 in a 16 line. The two lines share the full height. Single line, ellipsis, uniform autosize down to 8 dp, not sp, or large text would be cut off.
- **Look:** plain is `surface` with a 1 dp `hairline`; filled is `ink`, with `on_ink` and `on_ink_quiet`. On the filled tile the switch is reversed: `on_ink` track, `ink` thumb. Thumb 16 off, 24 on. The switch's touch area is the full height and reaches the end edge, at least 64 wide. Root id `@android:id/background`, radius `@android:dimen/system_app_widget_background_radius`.
- Set colours as resources (`setColor`, `setColorStateList`, `setBackgroundResource`), so a theme change needs no update from us.
- **Descriptions**, on the root only, which is a polite live region; its children are hidden from TalkBack, except the wide switch ("Buzz for calls"). A changed description is then read once. Small: "CallNudge. Call buzzing is on. Turns it off." / "CallNudge. Call buzzing is off. Turns it on." Alert: "CallNudge. {state}. Opens the app." or "… Opens Bluetooth settings." Wide: "CallNudge. On, Hard. Opens the app."
- **`xml/widget_info`:** 2x1 target cells, `minWidth` and `minResizeWidth` 110dp, `minHeight` 40dp, `resizeMode` horizontal, `updatePeriodMillis` 0, `initialLayout` the plain small tile without a state, `previewLayout` the 110 x 96 tile in its on state, description "Turn call buzzing on or off", category `home_screen`. A copy in **`xml-v36`** has `home_screen|not_keyguard`, so a stranger cannot switch alerts off on the lock screen.
- **`NudgeWidget : AppWidgetProvider`**, not exported. **A widget error must never touch a call:** `refresh(context)` posts to the main handler and does everything there, reading the facts included, inside `runCatching`. It returns if none is placed, otherwise sends one full update with all sizes. It never starts the service and never writes a setting.
- **`WidgetSwitchReceiver`**, not exported, no intent filter; explicit immutable `PendingIntent`s for `TURN_ON` and `TURN_OFF`. They name the wanted state, so repeated taps are harmless. `TURN_ON`: if not ready only refresh, else `setEnabled(true)` and `CallWatchService.start`. `TURN_OFF`: `setEnabled(false)` and `stop`. Log "Turned on from the widget" / "Turned off from the widget", only if it changed something. Wide: `setCompoundButtonChecked` and `setOnCheckedChangeResponse`.
- `MainActivity` also refreshes it in `onResume` (after the wait in section 4), after a permission answer and after a new `paired` answer. No alarm, job or timer.
- **Known gaps:** the widget knows about pairing only from the app's last answer, and shows "On" when there is none, as after a restart. If Android kills the app and does not restart it, the old picture stays until the phone restarts, the app is opened or, while permissions are granted, the next call.

### The only hooks allowed in the call path
**`CallWatchService`:**
1. A process-level `running` flag, private to set: true where `started` becomes true, false in `onDestroy`.
2. `onStartCommand`: `Prefs.setStartBlocked(true)` in the `catch` around `startForeground`; `setStartBlocked(false)` after that whole try/catch, not inside it.
3. `start()`: in its `catch`, `setStartBlocked(true)` only if not `running`.
4. `NudgeWidget.refresh` in the `!enabled || !ready` branch before it returns, and at the end of `onStartCommand`.
5. Bluetooth receiver: `warmUp()` first, as now, then `refresh` for every state it reports. Also at the end of `listenToSims`, so that a SIM that appears late after a restart clears "No SIM".
6. Notification title: "Watching for calls".

**`Prefs`:** `startBlocked`, saved only when it changes, cleared by `setEnabled(false)`; the "refused for good" records; `refresh` at the end of `setEnabled`, `setStyle`, `setMode`, `setPeople`, `setStartBlocked`.

## 8. Accessibility, large text, landscape

- Titles, section names and day headings are headings. The radio groups are labelled "Strength" and "Who can buzz you" from Android 14 on; before that Android has no such label, and the heading or title above has to do.
- Polite live regions, set only when the text differs: headline, test text, and on People the message row and the match line. Nothing else; never the log. Set the words first and then the region, and leave the region off for words that focus is about to read, or TalkBack reads them twice. A test result or a failed "Check again" with the same words as before is announced once.
- The main switch has no state description of its own: Android's "On" and "Off" stay true during a fault, which the headline explains.
- `PulseOption` reads as its label and caption, "radio button", checked or not, with the click label "choose and feel it". While the test row shows a caption, hide that text from TalkBack, so it is not read twice. The strip is not described.
- Every target is at least 48 x 48. Keyboard focus shows a 2 dp `ink` ring, 2 outside the shape (parents with `clipChildren` false), but inside the edge on full-width rows, top-bar buttons and tiles, in `on_ink` on the chosen one. Chosen and on always have a mark or position as well as a fill.
- Nothing has a fixed text height; everything wraps at 200%, and titles may hyphenate. The tiles stack vertically, 4 apart, when `fontScale` is above 1.15, the width is under 360, or a label would not fit beside its tick; "outside" corners are then the top and bottom of the stack.
- Edge to edge: pad for system bars and display cutout, on People also the keyboard, with `clipToPadding` false. On Android 12 to 14 call `setDecorFitsSystemWindows(false)`.
- Landscape is the same single column. `supportsRtl` true, start and end everywhere, back and chevron mirrored; the strip always runs left to right.

## 9. Builder's notes

**Commit locally only. Never push, publish, tag, or change the version:** the user looks at the app first.

**May change:** `MainActivity`, `PeopleActivity`, the hooks above, `People.all` (one line: a null cursor throws instead of looking empty; leave `isChosen` alone), `AndroidManifest.xml`, `res/`, tests, `src/debug`, and the button names in README's install steps. **Not:** `CallBuzz`, `RingController`, `SharedAir`, `StrengthMemory`, `LinkWait`, `Callers`, `CallNote`, `CallTracker`, `BuzzStyle`, `BuzzRhythm`, `BandError`, the existing receivers, `vendor/`, Gradle files.

**New files.** Pure and unit tested: `Headline.kt` (`Facts`, `headline`, `widgetState`), `PermissionAnswer.kt` (refused for good), `Words.kt` (test codes, log lines, reasons), `CallLog.kt` (`lastCall`, times, days, what details hide), `Pulses.kt` (times in 1.2 s), `Phrase.kt` (words from `strings.xml` chosen without a Context). Shared: `Views.kt` (view pieces), `Motion.kt` (curves, start and stop), `Asking.kt` (a permission question through rotation), `PhoneFacts.kt` (reads `Facts`). Others: `MainScreen.kt` (draws a `ScreenState`), `LastTest.kt`, `LastPaired.kt`, `PulseOption.kt`, `HistoryActivity.kt`, `AboutActivity.kt`, `NudgeWidget.kt`, `WidgetSwitchReceiver.kt`. For screenshots of rare states, add a debug-only activity in `src/debug` that gives `MainScreen` made-up `Facts`.

**Traps**
1. `refresh()` runs on every saved value, and every 2 s while a call rings. Build an immutable `ScreenState`, compare it with the last one drawn, touch only what differs. `setText` and `Switch.setChecked` with the same value are not free: the switch replays its motion.
2. **Never call `SharedAir.get(c).watchConnection` and never create a `FitbitAir`:** the call path would silently lose its connection stream. Only the one-shot `SharedAir.get(c).isAirPaired` is allowed, on resume, on a Bluetooth change and on "Check again".
3. Listen for `ACTION_STATE_CHANGED` between `onResume` and `onPause` only. Keep the preference listener in a field. `onResume` keeps `CallWatchService.start` and `SharedAir.repairSoon`.
4. `isSaveEnabled = false` on every settings control, on People too, and wrap programmatic switch changes in `updating`. Otherwise rotation changes settings or plays a buzz.
5. **Test order:** clear `LastTest`, log "Test started", call `SharedAir.test`. In its callback, which uses only the application context, set `LastTest` (code, pulses, `SharedAir.callActive`, whether Bluetooth is off, style, time) and **then** write the closing log line: that write redraws the screen. Keep the saved log texts exactly as they are. A `BUSY` answer can come before `test` returns.
6. Whether a test runs is `SharedAir.testing` and nothing else: no timeout, no reading of log text. After rotation, resume animation 3 if it is true, and show an old result without motion.
7. Do not disable a control during a test: it would lose focus. Ignore the tap instead.
8. Call `beginDelayedTransition` only when visible rows change or the test row changes size, and before setting texts, so that they land in the same layout. Also for any change while an earlier transition holds back the layout. Leave the column itself out of `ChangeBounds` only: excluded from the whole set, nothing in it would move. A row that is fading out still reports itself visible, so decide from the states, not the views.
9. People: the header shifts positions by one, so use `getItemAtPosition`. Set `itemsCanFocus` so the header's radios can be reached. Do not use `setEmptyView`: it hides the header. Change only the tapped row, and call `jumpDrawablesToCurrentState()` when binding a row.
10. Register no back callback. Set `enableOnBackInvokedCallback="true"` on the application.

## 10. Acceptance checks (yes or no)

1. (code) No new permission, library, version change, push, or file changed outside the lists in section 9?
2. (code) The diffs of `CallWatchService` and `Prefs` contain only the hooks listed in section 7, the `running` flag and notification title included?
3. (code) Does `NudgeWidget.refresh` post to the main handler and run entirely inside `runCatching`, and does `warmUp()` come before it in the Bluetooth receiver?
4. (code) No colour or text size outside the resource tokens, launcher icon excepted?
5. (code) `headline` has a test for each of the 12 states, for each neighbouring pair in the order, and for null `paired` and `simCount`?
6. (code) Tests cover every line of Appendix B, an unknown code and an unknown log line?
7. (code) Tests of `lastCall` cover: buzzed after a failed try, end line before the "buzzed" line, 0 pulses, lost band, restart during a call, skipped call, empty log?
8. (code) The strip times are computed from `BuzzStyle`, and tests expect 10, 4 and 4 bars?
9. (code) No `watchConnection`, no second `FitbitAir`, no `getRunningServices` in new code?
10. (code) No control offers `rhythm` or `calmLink`, and the 3-second line shows only for `ECO`?
11. (code) All new activities and both widget receivers are not exported in the merged release manifest, and every activity's label is its visible title?
12. (code) Every animator start checks `areAnimatorsEnabled`, and `onPause` stops all animators, timers and callbacks?
13. (screenshot) Every headline state shows the exact title, line and button of section 4, in light and dark?
14. (screenshot) The whole ready screen fits 411 x 914 without scrolling when neither the background row nor the last-call row shows?
15. (screenshot) At most one solid button is visible, and only in the headline?
16. (screenshot) At 200% text nothing is cut off or overlaps on any screen or in the widget, and the tiles are stacked?
17. (screenshot) In landscape no content lies under a bar or the camera cutout?
18. (screenshot) People: Everyone, both list modes, no access, loading, none, no match, unreadable with chosen people, same name twice and deleted contact all look as described?
19. (screenshot) Recent activity shows day headings, and no code, second or hidden line without "Details"?
20. (screenshot) With raised contrast, main switch, tiles and search field have an `edge` outline, and none by default?
21. (screenshot) The launcher icon is the open C with its nudged pebble, uncropped, and follows themed icons?
22. (screenshot) The widget picker shows name, description and a preview like the small on tile, and "On · Medium" is not cut off at 4x1?
23. (phone) Tapping any strength, also the chosen one, plays it, and the test row is on screen at start and end?
24. (phone) With the band away, the test says so in plain words, and a second test can start?
25. (phone) Rotating during a test and after it changes no setting, starts no buzz and keeps the result?
26. (phone) A first refusal never opens Android's settings, a refusal for good leads to "Open settings", and "Try it" then moves to the headline?
27. (phone) Choosing a list mode without caller access asks on the People screen, which stays open after either answer?
28. (phone) Bluetooth off and on changes headline and widget within 1 s while the service runs?
29. (phone) Opening the app never flashes "Not watching for calls" or "No Fitbit Air paired" when all is well?
30. (phone) After a call with the band out of reach, "Your last call didn't buzz" shows, and it goes after a call that buzzes, without flashing up during one?
31. (phone) With the app swiped away for 10 minutes, one widget tap starts the service and fills the tile within 1 s?
32. (phone) After ten fast widget taps, widget, app and service agree?
33. (phone) The widget is right after a phone restart, an app update, and a force stop followed by opening the app?
34. (phone) A real call buzzes after switching on from the widget, and the widget does not change during it?
35. (phone) The `dumpsys gfxinfo` frame count stays the same over 10 idle seconds?
36. (phone) With "Remove animations" on, everything works and nothing moves?
37. (phone) TalkBack reads each switch and row as one item, the headline as one heading, a test result and a widget change once, and stays quiet during a call?
38. (phone) TalkBack and keyboard focus are never lost when a headline button goes away?
39. (phone) The lock screen does not offer the widget?

## 11. Open choices for the user

| Choice | Built in by default |
| --- | --- |
| Wallpaper colour for the "on" switch and the chosen strength | Off: black and white |
| White version of the launcher icon | Near-black |
| Quick Settings tile beside the widget | Not built |
| Button that opens Google Health when no band is paired | "Check again", as the app's package name was not confirmed |
| Link to the project page in About | Left out until the project is public |
| Widget on the lock screen | Not offered |

---

# Appendix A. Drawables

All five icon files, complete. Add `<?xml version="1.0" encoding="utf-8"?>` as the first line of each, and `xmlns:android="http://schemas.android.com/apk/res/android"` to each root element.

`mipmap-anydpi/ic_launcher.xml`
```xml
<adaptive-icon>
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
```
`drawable/ic_launcher_background.xml`
```xml
<vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FF1B1B1D" android:pathData="M0,0H108V108H0Z" />
</vector>
```
`drawable/ic_launcher_foreground.xml`
```xml
<vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:pathData="M48.28,38.56A18.5,18.5 0 1 0 69.44,59.72" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="10.5" android:strokeLineCap="round" android:strokeLineJoin="round" />
    <path android:pathData="M64.96,35.97L72.03,43.04" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="14.5" android:strokeLineCap="round" android:strokeLineJoin="round" />
</vector>
```
`drawable/ic_launcher_monochrome.xml`: the same as the foreground, with both `strokeColor` values `#FF000000`.

`drawable/ic_stat_callnudge.xml` (notification, app name, widget, test mark)
```xml
<vector android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
    <path android:pathData="M9.9,6.52A6.8,6.8 0 1 0 17.48,14.1" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="2.6" android:strokeLineCap="round" android:strokeLineJoin="round" />
    <path android:pathData="M16.31,5.14L18.86,7.69" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="5" android:strokeLineCap="round" android:strokeLineJoin="round" />
</vector>
```

Interface icons: 24 x 24 viewport, no fill, stroke 2, round caps and joins, tinted.

| Name | Path |
| --- | --- |
| `ic_tick` | `M5,12.5L10,17.5L19,7.5` |
| `ic_alert` | `M12,3.5A8.5,8.5 0 1 0 12,20.5A8.5,8.5 0 1 0 12,3.5M12,8V12.5M12,16V16.01` |
| `ic_chevron` (`autoMirrored`) | `M9.5,6L15.5,12L9.5,18` |
| `ic_back` (`autoMirrored`) | `M19,12H5M11,6L5,12L11,18` |
| `ic_search` | `M10.5,4.5A6,6 0 1 0 10.5,16.5A6,6 0 1 0 10.5,4.5M15,15L20,20` |
| `ic_clear` | `M6,6L18,18M18,6L6,18` |

# Appendix B. Words

**Test results.** Check from the top. "Failed" shows the alert icon and `REJECT`.

| Case or code | Kind | Text |
| --- | --- | --- |
| `callActive` when the test ends | stopped | Stopped for a call. |
| no error, more than 0 pulses | accepted | Your band got the buzz. If you didn't feel it, wear it tighter or try Hard. (On Hard: "… wear it tighter.") |
| no error, 0 pulses; `CANCELLED` | stopped | The test stopped early. |
| `BUSY` | busy | Something else is using the band. Try again shortly. |
| Bluetooth is off, whatever the code; `BLUETOOTH_OFF` | failed | Bluetooth is off. |
| `NO_LINK` | failed | Couldn't reach your Fitbit Air. Keep it close and try again. |
| `AIR_NOT_FOUND` | failed | No Fitbit Air is paired. Pair it in Google Health. |
| `BLUETOOTH_PERMISSION` | failed | Allow Nearby devices first. |
| `GATT_…`, `SUBSCRIBE`, `TX`, `RX`, `TIMEOUT`, `COMMAND_EXPIRED` | failed | The connection dropped. Try again. |
| `AIR_NO_REPLY` | failed | Your Fitbit Air didn't answer. Try again. |
| `HANDSHAKE_TIMEOUT` | failed | Your Fitbit Air is busy, perhaps syncing. Try again shortly. |
| `HAPTIC_UNCONFIRMED` | stopped | It may have buzzed, but the band didn't confirm. |
| `RING_FAILED`, `DTLS…`, `GOLDENGATE…`, `TRACKER_CHANNEL`, `INVALID_RESPONSE`, `EMPTY_RESULT` | failed | CallNudge couldn't read the band's answer. Try again. A band update may have broken it. |
| `NATIVE_UNAVAILABLE` | failed | This phone isn't supported. |
| anything else | failed | The test didn't work. For the code, open Recent activity and tap Details. |

**Reasons a call didn't buzz.** Start with a capital in the last-call row, with a small letter after "Didn't buzz:" (except "Bluetooth").

| Code | Reason |
| --- | --- |
| `NO_LINK` | The band was out of reach |
| `BLUETOOTH_OFF` | Bluetooth was off |
| `AIR_NOT_FOUND` | Bluetooth was off, or no band was paired |
| anything else | The band didn't answer |

**Log lines.** A saved line is time, two spaces, message. Split at the first two spaces.

| Saved message | Shown |
| --- | --- |
| Incoming call | Phone rang |
| Restarted during a call | Restarted during a call |
| Call answered or ended | Ringing stopped |
| Band buzzed {n} times | Buzzed for a call; if n is 0: Ringing stopped before the next buzz |
| Lost the band while buzzing: {code} | Buzzed for a call, then lost the band |
| Band did not respond: {code} | Didn't buzz: {reason} |
| Call from someone you set not to buzz | Didn't buzz: you chose this for the caller |
| Android did not say who is calling, so buzzing anyway | Caller unknown, so it buzzed |
| Your own vibration strength is back | Band set back to its own strength |
| Could not start: {class} | Android stopped CallNudge from starting |
| Android blocked a background start. Open the app once. | Android blocked a start in the background |
| Phone permission missing | Phone access was missing |
| The call ended without Android saying so | Ringing had already stopped |
| Test: band accepted {n} buzzes | Test: your band got the buzz; if n is 0: Test stopped early |
| Test failed: {code} | "Test: " and the text for that code above, judged by the code alone |
| Watching for calls; Test started; Turned on from the widget; Turned off from the widget; anything unknown | unchanged |
