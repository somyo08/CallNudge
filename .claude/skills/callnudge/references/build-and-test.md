# Build and test
Needs JDK 17, Android SDK platform 36 with build-tools 36, and Gradle 9.3.1. Set `JAVA_HOME` and `ANDROID_HOME`.
Build from a short path: this workspace path is long enough to hit Windows path limits.

- Tests: `gradle :app:testDebugUnitTest`
- APK: `gradle :app:assembleDebug` gives `app/build/outputs/apk/debug/app-debug.apk`
- Install for the main profile only: `adb install -r --user 0 app-debug.apk`
- Logs: `adb logcat -s CallNudge FitbitAir`
- Service state: `adb shell dumpsys activity services io.github.somyo08.callnudge`
- The debug key must stay the same between builds, or updates need an uninstall first.
