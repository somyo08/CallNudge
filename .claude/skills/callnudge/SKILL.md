---
name: callnudge
description: "Builds, reviews, installs and tests the CallNudge Android app, which vibrates a Fitbit Air on incoming calls. Use to change, rebuild, reinstall, debug or re-test that app, its call alerts or its screens. Not for other Android apps, Google Health settings, or general Fitbit questions."
---
# CallNudge orchestrator
Mode: sub-agent delegation (generate, then verify). The steps are few and each needs one result, so no standing team or workflow is used.

## Steps
0. Look at this repository and `_workspace/runs/`. New request: do all steps. Follow-up fix: start at step 1 with only the affected files. Reinstall or re-test only: start at step 4.
   For a visual change, first have `callnudge-designer` write or update `design.md`, check it against the app, then have `callnudge-ui-builder` build it instead of step 1. Steps 2 to 6 stay the same; the review also answers the checks in `design.md`.
1. Build the change with `callnudge-builder` (or directly, for small edits).
2. Review with `callnudge-reviewer`. Send confirmed findings back to step 1, at most twice, then report what is left.
3. Run unit tests and assemble, following `references/build-and-test.md`. Stop on any failure.
4. Check `adb devices` shows `device`, then install and grant only the agreed permissions.
5. Test in order: band buzz from the Test button, service alive with screen off, then a real incoming call. Only the wearer can confirm a buzz was felt; an acknowledgement from the band is not proof.
6. Write results to `_workspace/runs/<id>/result.md` as passed, failed or not tested. Never store phone numbers or full Bluetooth addresses.

## Data passing
Code in this repository; findings as the agent's return message; results as the file in step 6.

## Errors
- `unauthorized` phone: ask the user to accept the prompt; do not retry in a loop.
- Custom agent types not registered in this session: use a built-in agent and tell it to read the agent file.
- `BUSY` or other temporary band errors: retry once after a few seconds. Compatibility errors: stop and check for a newer library.

## Test scenarios
- Normal: phone rings, band buzzes repeatedly, call is answered, buzzing stops.
- Error: Bluetooth is off when the phone rings; the app records the failure, does not crash, and works on the next call.

## Trigger checks
- Should load: "the band didn't buzz when mum called", "rebuild CallNudge", "make the call buzz slower".
- Should not load: "set a Fitbit alarm", "build me an Android notes app", "why is my Fitbit battery low".
