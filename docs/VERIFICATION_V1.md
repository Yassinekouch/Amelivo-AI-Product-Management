# Archived verification record — version 0.1

Date: 24 September 2026. This file reports observed results, not intended behavior alone.

## Build and environment

- macOS 26.6.2 ARM64 host, Temurin Java 21.0.11 launcher. Android Studio's generated daemon criteria select Java 25.
- Gradle wrapper 9.6.0, AGP 9.4.1, built-in Kotlin 2.2.10, compile SDK 37.
- Pixel_10_Pro Android 17 emulator, API 37, ARM64 Google Play system image with 16 KB pages.
- `assembleDebug`, `assembleDebugAndroidTest`, `testDebugUnitTest`, and `lintDebug` succeeded.
- 9 JUnit tests passed, no skipped tests, failures or errors. They cover the complete rule chain, missing visible controls, layout order, foreign packages, password screens, unknown screens, wrong-train recovery, alternative wording and unsupported consequences.
- Android lint: 0 errors, 5 warnings (older target API, newer Gradle available, draggable-button accessibility heuristic, English-only string, absolute drag gravity). The drag listener calls `performClick`; TalkBack remains a separate untested combination. The build also reports deprecated APIs retained for backward compatibility.
- Debug APK installed successfully through ADB. The project was opened in Android Studio.
- Final debug APK SHA-256: `30504a8f7a9149ee993c2e85f0d315c682c8172c653b4ddbcd4a839903c8edff`.

## Completed core emulator run

The custom instrumentation driver operates real Android Settings UI and uses `FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES` so Milo can run during the test. The separate test APK performs test taps; the application APK does not contain that capability. No secure settings are written to grant permissions.

| Scenario | Observed result |
|---|---|
| Decline initial access explanation | No active session |
| Continue without Milo | Original task completed; platform 6 displayed |
| Enable Android accessibility | Service connected through Settings consent UI |
| Enabled service before session agreement | Idle; no active session |
| Decline session agreement | Access disabled |
| Agree to session | Session and overlay started |
| Original layout | Live next-step guidance matched all four screens; completion recognized |
| Changed layout | Live next-step guidance matched all four screens; completion recognized |
| Explain “Bern” | Displayed the correct effect after checking the visible label |
| Open Android Settings | Avatar remained visible; paused state displayed |
| Ask for help in Android Settings | Refusal/unsupported-app explanation displayed |
| Stop from overlay | Session stopped; overlay removed; accessibility access disabled |
| Return to Milo after stop | Fresh activation required |

The complete core run ended with `ALL SMOKE CHECKS PASSED`.

## Additional checks

The expanded run also ended with `ALL SMOKE CHECKS PASSED`. A subsequent export-only defensive change rejects a missing URI/output stream instead of reporting success. The build, nine unit tests and lint were rerun after that change, followed by the document-picker export test below.

| Additional scenario | Observed result |
|---|---|
| Drag avatar using injected touch gesture | Overlay moved horizontally |
| Mute, then Unmute | Both controls responded and changed state |
| Choose Slow speaking speed | Visible voice-speed status updated; Repeat invoked successfully |
| Opt in to quiet suggestions | Visual hint appeared after a real 46-second wait |
| Turn quiet suggestions off | Control responded and cleared the hint |
| Select Largest text | Changed-layout route remained operable and completed with platform 6 |
| Decline Android notification permission | Assistance remained functional with on-screen Stop |
| Grant notification permission in next session | Ongoing session notification appeared |
| Dispatch notification's Stop action | Service/session stopped and notification disappeared |
| Logging without consent | No event appended |
| Independent then helper activation | Distinct stages and event names in CSV |
| CSV schema | Four anonymous fields; no route content |
| Withdraw logging consent | Further help request did not append an event |
| Export via Android document picker | Save completed; `/sdcard/Download/milo-events.csv` read back with the expected four-column header and no events (logging off) |

Visual QA images from the test's synthetic screens: [onboarding](images/onboarding.png), [live guidance](images/guidance.png), [largest text](images/large-text.png). All three were visually inspected: text is readable, the task scrolls at largest size, and the help panel has a fixed Stop button above its scroll area. The movable avatar can cover a heading, so demonstrate dragging it. The test-only APK was removed after verification; the app remains installed with assistance stopped. A final read of Android's enabled accessibility services returned `null`.

## Issues discovered and resolved

- Android lint found a navigation-bar style introduced after the initial minimum SDK. The supported minimum is now API 28 (Android 9), and lint passes.
- The goal-choice dialog could still be the active accessibility window when the next step was requested. Choices now dismiss their dialog and defer the task read; the assisted task then passed on both layouts.
- The test driver needed to normalize Android's uppercase dialog labels and handle this image's “Turn off” confirmation and residual Settings dialogs. These were test-driver corrections; the production consent flow always uses Android's actual UI.
- In-app stop footers now disappear when a session is ended through another stop control.
- Speaking-speed changes preserve the last guidance for Repeat. Quiet hints are suppressed on the completed-task screen.

## Not verified / limits of the evidence

- No physical Android phone was tested. API 28–36 devices, tablets, foldables, landscape, OEM accessibility restrictions, and coexistence with TalkBack were not covered by this emulator run.
- Audible voice quality and comfort require a human listening check with a local English TTS voice installed and media volume set. A UI test of voice controls is not evidence that speech was heard.
- A research session with older participants has not been conducted. The code cannot prove voluntariness or distinguish a helper's finger from the participant's; the observation sheet must record this.
- This tests accessibility-based sharing of a controlled task. There is no MediaProjection capture path or general-purpose AI to verify.
- CSV export was verified with the emulator's local Downloads provider. Cloud providers, full-storage failures, and other OEM document pickers were not tested.
- The main APK saves no screen/audio content. The separate, explicitly invoked emulator test creates screenshots of Milo's synthetic task in its cache solely for visual QA; these are not a participant logging feature.

Before a real session, follow the README walkthrough once on the actual phone, listen to its offline voice, verify font size and drag placement, decline access once, and stop a session once. Keep the study phone free of personal apps and notifications.
