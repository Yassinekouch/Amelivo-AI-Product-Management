# Development and external presentation

The Android Studio project has two modules: app (Amelivo) and travel-demo (the independent Daytrip Travel app). Daytrip has its own package and launcher, a local HTML website, sample journeys, a saved fictional traveller and simulated payment. It has no Amelivo/assistant branding. Normal Amelivo installation does not install or launch Daytrip.

Build and checks:

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
python3 -m unittest discover -s server -v
```

To install the separate external presentation app as well:

```sh
python3 tools/start_milo.py --with-daytrip
```

Open Daytrip from its launcher icon while an Amelivo session is active. Guide me authorizes automatic AI steps for that controlled external app only. Otherwise questions are individually reviewed. The website is also served locally at http://127.0.0.1:8765/travel through the existing USB forwarding, so it can be opened in Chrome as a genuinely external browser screen. This local example does not make real bookings or charges.

Focused real-model UI verification on a disposable paired emulator:

```sh
./gradlew :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e mode browser org.milo.prototype.test/org.milo.prototype.BookingInstrumentation
```

Mode settings checks the normal app and Android Settings without repeating the travel flow. Without a mode argument the runner checks the separate Daytrip app's train and flight flows. Only instrumentation performs automated taps; no assistant action execution exists. Remove the test APK before user handoff.

For the simplified interface, run this UI-only check on a disposable emulator. It exercises home, examples, task entry, expandable sharing preview, overlay menus, compact mode, Stop and largest text without sending an AI request. Android's real accessibility consent and shortcut are used during setup. In PowerShell, keep the Gradle property in quotes:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest '-PmiloTestRunner=org.milo.prototype.UiInstrumentation' --offline
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w org.milo.prototype.test/org.milo.prototype.UiInstrumentation
```

Screenshots are written to the app's external cache as `ui-*.png`. This check validates interface interactions, not task completion by the model.

The local gateway binds loopback, uses authenticated ask/health requests, omits request-content logging, and limits replies to verified visible controls. The unauthenticated /travel route serves only the fixed public example page. Provider keys stay on the computer. Optional OpenAI access is not tested with a paid account; variables are AMELIVO_PROVIDER, AMELIVO_MODEL and OPENAI_API_KEY. The default is free local Ollama.

Legacy practice/research source and reports are retained as historical material, not part of the normal interface. Real provider/browser flows and physical speech need their own verification.
