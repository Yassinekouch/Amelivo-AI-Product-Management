# Try Amelivo on a phone

This branch runs the same Agent and guidance validator inside the app. An internet
connection and a compatible AI account are required; a computer is not required
after installation. It does not run an offline language model.

## Give the app to a tester

1. Build `:app:assembleDebug`. Send `app/build/outputs/apk/debug/app-debug.apk`.
2. On an Android 9+ **64-bit ARM** phone, open the APK and allow its installation.
3. Open Amelivo → Settings → AI connection.
4. Fill in the HTTPS API base address, exact model name and API key. The base
   address typically ends in `/v1`; do not append `/chat/completions`.
5. Tap **Check connection**, then **Save and finish**. Checking sends a short
   connection prompt, without screen contents. It uses the account's API quota.
6. Start a task and follow the app's screen-help permission instructions.
7. Allow microphone access if using speech. Speech availability depends on the
   phone's recognition service and language downloads; typing remains available.

The API must accept OpenAI-compatible chat completions, system messages,
`temperature`, `max_tokens`, and text containing JSON. A reasoning-only or
Responses-only model is not necessarily compatible. Use the provider's documented
model name. Each account must have API access and sufficient quota.

For Agnes, use `https://apihub.agnes-ai.com/v1` and a model enabled for the account.
For OpenAI-compatible services, use their own documented base address and model.
The APK contains no API key. A tester enters their own key, or a dedicated test
key issued by the project owner. Charges apply to whichever account owns that key.
Keys are encrypted using Android Keystore, excluded from backup, and not shown
again in the form. A different API address requires entering the key again.

If Android blocks enabling Accessibility for a downloaded APK, open Android
Settings → Apps → Amelivo → the menu → **Allow restricted settings**, if available,
then return to Accessibility. Availability depends on Android version, device
policy and installation method. Only grant this for the app you intend to test.
See [Android's instructions](https://support.google.com/android/answer/12623953).

## Representative tasks

Try these in order, using a test account and ordinary non-sensitive screens:

| Task | What to check |
| --- | --- |
| Make the text bigger | Plan approval, correct control, completion after a real change |
| Increase media volume | Same agent with a different setting; no font-specific path |
| Change the setting in the opposite direction | Should describe the mismatch and guide recovery, not claim completion |
| Choose an option in a radio/list control | Current selection is read and completion does not require a slider |
| Use a non-English settings page | Guidance remains English while quoted control names match the screen |
| Leave the screen unchanged and check again | Should retain the goal and avoid false completion |
| Hide help, then reopen | Underlying controls remain usable and the task is remembered |
| Stop, then start a new task | Old task ends; the shortcut remains available |
| Turn off the internet during a check | Clear retry path; Stop still works |

For a bug report, record the phone model, Android version, app version, exact task,
what you tapped, and expected/actual result. Do not include API keys. Screenshot
only non-sensitive screens. Testing on one emulator is not real-phone certification.

## Implementation and limits

- `app/src/main/python/mobile_bridge.py` calls the production Agent, Generator,
  launch and payload validators. Gradle copies only those three source modules,
  not the rest of `server/`, credentials, tests or logs.
- `DirectAi.kt` starts Python lazily on a background request, with one in-process
  turn at a time. Native HTTPS transport enforces TLS and disables redirects.
- Only model requests leave the phone. No localhost listener, ADB reverse or
  computer pairing is used in direct mode. Original gateway mode is still optional.
- The current protocol shares accessibility text/control state, app choices,
  conversation and relevant task memory. It does not attach screenshots or send
  raw editable-field values. Sharing details include actual model context, including
  retained observations reused for checking. The provider's retention policy applies.
- Task state is in RAM, expires after inactivity and is removed on normal Stop.
  Android killing the process loses progress; the app can restart the goal from
  the current screen. This is not background cloud session persistence.
- This branch includes ARM64 and x86_64 native runtimes, increasing APK size.
  32-bit-only phones are unsupported. The debug APK is for manual testing, not
  Play Store distribution.

## Automated verification

```powershell
Push-Location server
python -m unittest test_mobile_bridge test_generation test_agent -v
Pop-Location
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest '-PmiloTestRunner=org.milo.prototype.MobileAiInstrumentation'
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb shell am instrument -w org.milo.prototype.test/org.milo.prototype.MobileAiInstrumentation
```

The mobile instrumentation runs the production Python core on Android with fixture
model responses. It verifies state, measured completion, receipt contents, Stop
and cancellation without a gateway. It does not certify a particular remote model
or complete an end-to-end real-phone task. Use **Check connection** and the tasks
above with the tester's actual API configuration for that validation.
