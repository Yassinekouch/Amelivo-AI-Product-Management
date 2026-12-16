# Amelivo current verification — 12 October 2026

## Latest visible-guidance fix

20 Android unit checks and 54 gateway checks pass. The first reviewed request now has one Start guided task action rather than a separate one-off Send question path. During a guided task, each verified new response expands the help card again, preserving its compact size and dragged position. This prevents the next instruction remaining hidden after the person hides the card to tap the app.

Real emulator guidance check PASSED: AI selected and opened Maps, the Directions control was outlined, a real tap was made, then the card returned and Choose destination was outlined. Stop/restart and retention of the Android grant also passed. A full Maps completion check is running separately; this two-step check alone does not prove arbitrary-task completion. Non-actionable information/completion is still checked against the exact current screen; pending tap actions tolerate only recognized last-updated timestamps, not changed prices, selections, controls, fields, apps, or private screens.

## Latest decision update — 13 October 2026

Final app-opening build: 16 Android unit checks and 53 gateway checks pass. AI-selected Maps opening passed in the actual emulator, retaining the Geneva goal; Stop/restart and retained Android grant also passed. Real-model startup selection checks passed for navigation, current weather search, and Calendar. The website/search destination is displayed before the user taps Let's begin. Website opening and Calendar task completion were not separately validated in the phone. The final model-led full Maps run passed through destination selection but again failed at the busy route's Start decision. A shorter route fixture passed, demonstrating why fixture success alone cannot establish end-to-end reliability. The current local model remains inconsistent; this is not a production-ready arbitrary-app assistant.

Latest conversational build: 16 Android unit checks and 51 gateway checks pass. Reviewed follow-up questions now trigger an immediate AI response; session dialogue and user preferences are retained independently of automatic screen history. Stopping clears this RAM-only memory. Real local-model fixtures passed for a car-to-train correction and the previously failing long destination chooser; the correction needed one bounded validation retry. These fixture checks are not end-to-end phone proof.

Native Maps validation reached the correct Geneva driving route and active turn-by-turn navigation. That run used a temporary fixed-rule Start safeguard, subsequently removed at the user's request for model-led decisions. The run did NOT pass the final purpose assertion: Maps exposed Close navigation instead of the older Exit navigation caption, and the assistant repeated turn-list controls before encountering a busy inference response. The current build recognizes both actual navigation exit controls as screen evidence and retries busy responses up to three times. A separate real-model fixture using Close navigation now returns completion. Full end-to-end completion with the final model-led build remains unverified. Calendar completion remains unverified. No claim of arbitrary-app reliability or perfect performance is made.

Historical checks before this conversational build:

- Assistant builds successfully; 13 Android unit checks and 44 gateway unit checks pass.
- Seven public-screen fixture checks pass through the real local guidance pipeline: wrong Settings screen recovery, focused destination writing, exact Geneva result selection, route-ready Start, active-navigation completion, wrong shopping-page recovery and selected-day forecast. The wrong-native-app and invalid wrong-page response cases use verified-control safeguards rather than claiming the model alone chose the return action.
- These are screen-state decision checks, **not** proof of an end-to-end phone task. The new full Maps instrumentation attempt could not pass Android shortcut/service setup; it did not validate navigation in the actual app. Calendar still has no completed end-to-end pass.
- The stronger prompt, separate progress checkpoint, automatic result verification on each task response, single-action wording checks, wrong-screen safeguards and completion-speech handling are installed in the current build. The earlier presentation recording predates this update.

The source for repeatable real-model decision checks is `server/check_task_guidance.py`. It uses only public constructed screen labels, no participant data, canned model answers, purchases or calendar changes.

## Latest goal-guidance checks

The current build uses free local Ollama **qwen2.5:7b**, not the earlier model listed in the historical checks below. The app is not yet validated for unrestricted everyday tasks.

- **Weather passed and recorded:** the final stricter check required the selected weekday, exact conditions and both forecast high/low values. The real Chrome page and local-model answer agreed: Clear, high 19°, low 6°. An earlier recording that mixed forecast days was rejected and excluded from presentation assets. The page was opened directly through its search URL; this does not establish guided search from an empty browser.
- **Persistent access passed:** Stop ended screen reading; Start assistance restarted with one tap without repeating access or sharing agreement. The Android accessibility grant stayed enabled. Starting a session remains explicit.
- **Maps:** the latest run correctly entered and selected Geneva, Switzerland and displayed the correct driving route. It did not pass through Start into active navigation: next-step guidance remained unreliable. Do not present it as a completed task.
- **Calendar:** not passed through correct date, time, reminder, Save and reopening. Only unsaved temporary drafts have been made; no test event has been saved or deleted.
- **Automated checks:** 13 Android unit checks and 34 gateway checks passed; assistant and verification APKs build successfully. New checks reject completion with invented evidence, reject Maps Start as proof of navigation, and preserve a working next step as incomplete.
- **Pinned shortcut, manual live check:** tapping the actual Android floating Amelivo icon over Settings opened task entry without MainActivity or repeated sharing agreement. Stop followed by tapping the same pinned icon restarted help over that external app. The instrumented cold-start shortcut setup remains unreliable, so it is not counted as an automated pass.
- **Completion, manual live check:** a weather task was entered through the pinned assistant, the real Geneva page was opened in Chrome, and its answer matched the selected high 19° / low 6° forecast. After I did it, the AI verified completion and the whole assistance card disappeared automatically. The pinned System UI icon remained. Evidence screenshots are in `.local/pinned-started.png`, `.local/pinned-goal.png`, `.local/pinned-weather.png` and `.local/task-finished.png` (not part of the presentation kit).
- **Still needed:** Maps and Calendar end-to-end outcomes; human voice input on the intended phone; older-adult usability feedback; real-service booking checks. No real purchase/payment has been made.

The validation runner performs the user's taps and typing. Production Amelivo does not tap controls or fill fields automatically. Fresh model responses are required at every validated step; prerecorded/canned AI responses are not used.

The current overview is a generic process explanation, not a model-generated prediction of unseen results. The final weather recording uses the real local model for its on-screen forecast answer. It is approximately 28 seconds, silent, with a 1920×1080 presentation version and original portrait footage. No waits were removed in this final recording. The normal app has been restored to its home screen, with reading off and Android access ready.

## Historical 0.4 checks (before the latest task changes)

The normal Android interface builds and runs on the installed Pixel 10 Pro emulator with the real local Ollama llama3.2:3b model. It has cheerful blue/peach/yellow colours, an updated smiling icon and animated companion. Practice activities and research metrics have been moved out of the installed application into test/legacy material.

## Passed live checks

- Normal home screen contains no demo, prototype, researcher, practice or testing commands.
- Android accessibility and session sharing started through their actual consent interfaces.
- Chrome opened a separate local booking website while the session remained active, with no extra permission on each app change.
- Real model replies identified the correct visible controls through search, journey choice, traveller, review and simulated payment in Chrome.
- Ordinary Payment, Sign in and booking navigation no longer pause the whole page. No real booking or charge was made by the test.
- The session continued from Chrome to the actual Android Settings display screen; the model answered a brightness question.
- Dragging the assistance card moved it upward correctly. It no longer snaps back to the bottom after refresh.
- Smaller reduced both its width and height while retaining the recommendation. Bigger restored the full controls.
- The dragged location survived a guidance refresh.
- Stop removed the assistant/target outlines. **Current behaviour differs:** Stop ends reading but retains the Android grant for the next explicit session.
- Android offline text-to-speech completed its sample.

The full independent Daytrip app train/flight flows and exact model targets also passed earlier in this turn; historical evidence is in VERIFICATION_V03.md. The separate app/site stays outside Amelivo's normal home and installation. The latest card-movement checks used Android Settings; browser persistence and booking guidance were checked separately.

## Automated checks

- 12 Kotlin unit tests passed, covering booking control verification, unsupported/private states, field filtering, package exclusions and ordinary booking/payment navigation.
- 11 Python gateway tests passed, covering provider/payload validation, private requests/apps, fictional-page boundaries, model parsing and verified targets.
- Both APKs assembled. Final lint after card resizing has no errors: 29 assistant warnings and 3 travel-app warnings, primarily literal UI text/platform deprecations and configuration. The resized card compiled and its live interaction checks passed.

## What the tests do not establish

No real SBB/SWISS purchase or payment was executed. The normal home opens those actual services, but real provider layouts can change and accessibility labels can be incomplete. The Chrome payment verification used a fictional local site. Private editable/password values are omitted; banking, messaging and health packages remain excluded. This is not a guarantee against every possible private label in every app—users should inspect the request preview.

Human speech recognition, physical-phone audibility and older-adult acceptance still need checks on the intended phone. The model runs on the connected Mac, not inside the APK; keep the computer awake and USB connected. OpenAI access has not been tested with a paid account. These emulator results are not a universal app-compatibility claim.

Instrumentation alone generates screenshots and automated touches for verification. The installed assistant neither screenshots the screen nor presses controls. The test APK is removed for handoff. Screenshots in docs/images contain fictional travel or emulator settings, not participant data.
