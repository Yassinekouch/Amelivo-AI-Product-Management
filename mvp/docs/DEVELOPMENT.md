# Development and external presentation

Gateway 56 uses the [general generation pipeline](GENERIC_GUIDANCE.md). Run `python -m unittest discover -s server -q` for the complete server suite, including real localhost HTTP tests. `python server/check_generic_generation.py --provider agnes --model agnes-2.5-flash` runs live model checks with public fixtures. These do not replace the Android end-to-end modes below. Results labelled gateway 54 are historical.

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

## Agent mode (phase 1, beta)

Settings → **Agent mode (beta)** (on by default) routes guided tasks through `POST /agent` instead of `/plan` + `/ask`. The gateway (`server/agent.py`) keeps a short-lived, in-memory task session (30 min TTL, at most 8, no screen text stored) and answers each turn with exactly one tool:

| Tool | Runs on | What happens |
|---|---|---|
| `plan` | gateway | Picks the starting app/website and 2–6 milestones (`plan_task(..., with_subgoals=True)`). |
| `guide_step` | gateway | The existing `generate()` pipeline with the plan, notes and verified progress added as `agent_plan`. All validation and fallbacks apply unchanged. |
| `reflect` / `remember` / `replan` | gateway | After repeated failed tries, or when the person sends a message, the planner chooses `guide_step`, `ask_user` or `replan`, and may store a short note. |
| `open_app` | phone | Shows the plan sheet. Nothing opens until the person taps "Let's begin". |
| `show_step` / `ask_user` / `finish` | phone | Highlight + speak one step, ask one question, or finish with visible evidence. |

The agent never taps for the person. Phone events: `start`, `screen` (stable new screen), `tool_result` (`check` from "I did it"), `user_message`, `end`. An expired session (HTTP 410) restarts on the current screen with the same goal. Turn the toggle off to use the previous `/plan` + `/ask` flow.

The gateway remembers the target and its observable state before a suggested step. If a slider disappears temporarily, the session retains its initial position and asks the person to check again once the slider is visible. For a relative adjustment it compares the observed values and checks the requested direction. A field that becomes filled establishes that it contains text. Navigation to a different screen or filling a field still requires separate evidence to verify the whole goal.

To run the font-size regression on the Android emulator, install the current app and the test APK built with `UiInstrumentation`, enable Agent mode, and start the paired gateway. The test uses the English Android 35 text-reading screen. It checks that tapping “I did it” before a change does not finish the task, drags the actual Font size slider, verifies Android's font scale independently, and waits for verified completion. The original font scale is restored at the end.

```powershell
.\gradlew.bat :app:assembleDebugAndroidTest '-PmiloTestRunner=org.milo.prototype.UiInstrumentation'
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -e mode agent-font org.milo.prototype.test/org.milo.prototype.UiInstrumentation
```

Representative regression cases on `agent-state`:

| Scenario | Pass criteria | Test layer |
|---|---|---|
| Increase Android font size | Confirming without a change leaves the task open. A real drag increases the OS font scale and the Agent reports completion. | Android 35 emulator, live provider, `agent-font` |
| Lower media volume with an intervening system tip | A hidden slider preserves the baseline. No change and the wrong direction do not finish. A decrease finishes. | Agent session with simulated screen data |
| Continue from SBB results with both stations filled | Reject a model suggestion to refill the destination. Guide to the visible train and keep the booking task open. | Agent and gateway with simulated screen data |
| Create a calendar event | Reject a completion claim while the filled draft still has Save. Accept the saved-event detail with the fixture's expected title and time. | Agent and gateway with simulated screen data |
| Change a train destination mid-task | The next guidance request carries the correction and accepts a step that changes the destination field to Bern. | Agent and gateway with simulated screen data |

The simulated-screen tests replace provider replies so that error and recovery paths are repeatable. Run the Agent cases with `python -m unittest discover -s server -p test_agent.py`.

The Android runner also has `agent-volume`, `agent-sbb`, `agent-calendar`, and `agent-destination` modes. The volume test uses Android Sound settings and independently reads the media stream volume. The other three use interactive browser fixtures for train and event flows in Chrome, with live Agent requests through the paired gateway. They make no booking or calendar account changes.

From the project root, start the fixture server in a separate terminal:

```powershell
python -m http.server 8876 --bind 127.0.0.1 --directory app/src/androidTest/fixtures
```

After installing the test APK as above, run the suite:

```powershell
adb -s emulator-5554 reverse tcp:8876 tcp:8876
foreach ($case in 'agent-font','agent-volume','agent-sbb','agent-calendar','agent-destination') {
    $result = adb -s emulator-5554 shell am instrument -w -e mode $case org.milo.prototype.test/org.milo.prototype.UiInstrumentation
    $result
    if (($result -join "`n") -notmatch "AGENT CHECK PASSED: $case") { Write-Warning "$case did not pass" }
}
```

Results on `Amelivo_API_35` with gateway 54 and Agnes: `agent-font`, `agent-volume`, `agent-sbb` and `agent-calendar` passed. In `agent-destination`, the Agent selected the destination field and the browser changed to Lausanne to Bern. The test failed because the Agent repeated the instruction to enter Bern instead of moving on to the visible direct train.

```bash
cd server && python -m unittest test_server test_agent
```
