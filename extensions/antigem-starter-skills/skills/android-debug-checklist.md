---
name: android-debug-checklist
description: Safe diagnostic checklist for debugging Android builds, ADB, and runtime crashes in AntiGem.
---

# Android Debug Checklist

1. Check compilation with `./gradlew compileTermuxDebugKotlin` before running full APK tasks.
2. Inspect `adb logcat -d -s AndroidRuntime:E` for uncaught exceptions and stack traces.
3. Verify permissions and runtime state before modifying manifest or Gradle configuration.
4. Never hardcode secrets or print API tokens in logs or error messages.
