# Double-tap to reject a call

**Status: not built. It needs the band to tell the phone about a tap, and nothing so far shows that it does.**
Earlier trials (firmware 67.20001.253.2) saw no Bluetooth traffic for idle double-taps or for one that dismissed an alarm.
On 67.20001.254.14, six 22-second buzzes, half with a double-tap asked for after each beep, showed no channel that separates taps from no taps. The band's light did not flash for any double-tap, not even with nothing buzzing, so it probably never registered them.
`TapRecorder` (debug builds) and `tools/compare_taps.py` can repeat the question on later firmware.
Build the rest only if a channel separates, and does so again on fresh runs that include plain arm movement.

## If a signal is found

1. The library reports the signal from the ring's own session. A `TapGate` class (plain Kotlin, unit tested) decides.
2. `TelecomManager.endCall()` rejects the call. It needs `ANSWER_PHONE_CALLS`, asked for with the normal Android prompt when the user turns the option on, never before.
3. The activity log says "Rejected by double-tap", and a notification offers to call back.

**Which call:** `endCall()` takes no call as an argument. It rejects a ringing call if there is one; otherwise it ends the call in progress.
So the gate acts only when exactly one line is `RINGING` and none is `OFFHOOK`, read again just before the call.
With a second call waiting it does nothing. A small race remains if the user answers at that very moment. Only the default phone app can name the call to reject.
WhatsApp and other internet calls are not covered.

**Against mistakes**, all must hold:
- the option is on, and this call is one the band is buzzing for;
- the buzz has been felt for at least 1 s, so a tap already under way does not count;
- the signal is the exact one that separated in the trials, never "some traffic" or a slow answer;
- no link drop, new session or Google Health sync within 3 s (the band drops its link about every 31 s);
- at most one rejection per call.

`endCall()` is deprecated but still works for apps targeting current Android. Check it on a real phone first.

## Without a tap signal, best first

1. **Say "Decline".** Pixels have offered this for incoming calls as Quick Phrases (Settings, search "Quick phrases"). Hands-free and nothing to build. It depends on model, language and assistant.
2. **Turn the phone face down to reject.** The app reads the motion sensor while a call rings, then uses `endCall()` with the guards above. The most dependable one to build, but the phone must be in reach.
3. **Lift the band off the skin.** The only wrist-only option. On the older firmware the band sent `WRS_OFF` in a session like ours when it was taken off. It is unproven on this firmware and during a buzz, and a loose band could reject a call by accident. `--es mode lift` records it.
4. **Reject after a set time.** Reliable, but it also rejects calls the user meant to answer. Off by default, if offered at all.

None of these is a double-tap, and the app should not call them one.
