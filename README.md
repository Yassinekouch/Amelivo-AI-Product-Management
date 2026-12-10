# Amelivo · Android AI guide

Amelivo is a university course project that helps older adults use Android apps. Tell it what you want to do, such as “Make the text bigger.” It reads the current screen, suggests one step, and highlights the control when it can locate it. You perform the taps, typing, and gestures yourself.

This README describes **`mobile-direct-ai`**. New installations can run the Agent on the phone and connect directly to an HTTPS model API. The computer-gateway option remains available. The [v0.4.0 release](https://github.com/Yassinekouch/Amelivo-AI-Product-Management/releases/tag/v0.4.0) is an older build.

## Test on another person's phone

Build `:app:assembleDebug` and send `app/build/outputs/apk/debug/app-debug.apk` to the tester. This branch supports Android 9+ on **64-bit ARM phones** (and x86_64 emulators). The APK includes the Python runtime; the tester does not install Python or connect a computer.

In **Settings → AI connection**, enter the HTTPS API base address, model name and API key. Tap **Check connection**, then **Save and finish**. The service must support OpenAI-compatible `/chat/completions` with system messages and JSON text responses. There is no shared key in the APK: each tester configures a key on their own phone. Requests use that account's quota. See [phone setup and testing](docs/MOBILE_TESTING.md).

```text
Android App + embedded Agent/Generator → HTTPS model API
```

Direct mode bundles the existing `agent.py`, `generation.py` and validators from `milo_server.py` at build time. It starts no HTTP server. Task state remains in phone RAM; Android Keystore encrypts the saved API key. A stopped or expired session loses its state, and an Android process restart starts fresh. Direct-provider retention follows the selected provider's policy; the app does not assume zero retention. Sharing details include previous observations and task measurements when sent again to the model.

## How Agent mode works with an optional computer gateway

```text
Android App → Python gateway on your computer → Ollama or Agnes
            ← one verified suggestion or a question ←
```

The **gateway** is the local Python service listening on port `8765`. The Android app sends it the task goal and the text, controls, and state it can read through Android Accessibility. The gateway stores task progress in memory and requests model guidance when needed. With Ollama, inference runs on your computer. With Agnes, the gateway calls the remote API.

1. **Start a task.** The Agent works from the current screen when possible. If it proposes opening an app or site, it shows a plan first. You tap **Let’s begin** to open it.
2. **Follow one step.** The Agent gives an instruction, asks a question, or suggests another route. The app highlights a target when it can locate it.
3. **Check the result.** A screen change or **I did it** triggers another read. The model defines observable success criteria, generates one suggestion, and independently reviews it against the whole goal and observed evidence. Generic numeric operators check actual initial/current measurements. Other outcomes require current evidence approved by the reviewer. Unchanged, opposite or unavailable measurements cannot satisfy a relative numeric criterion.

There are no task-specific font, navigation, calendar, forecast or booking branches in the generator. Installed-app choices and public HTTPS destinations come from the model and still require the person's approval. The program retains generic privacy, protocol, control-role, evidence-membership, numeric-comparison and session rules. See [the pipeline and its limits](docs/GENERIC_GUIDANCE.md).

**Settings → Agent mode (beta)** is on by default. Guided tasks use `/agent`, retaining criteria, first measurements and one previous public observation in gateway RAM until Stop or session expiry after 30 minutes of inactivity. `/ask` uses the same generator without retained session state. These observations can be included in later model calls; raw editable-field values remain excluded. No request contents are logged to disk.

Amelivo shares accessibility text and control state. It does not send screenshots or raw editable-field values to the model. It previews what will be shared when you submit a task or question. During an active task, it also shares permitted screen updates to check progress. **Stop** ends the help session.

**What you share** is the single sharing entry before a task, with the task always visible. It shows app icons and names plus up to four screen items, combining duplicate screen text and controls. Extra apps, screen items and secondary context remain available in compact disclosures. During guidance, **Shared for this step** appears directly on the help card; tap it to see the content acknowledged by the help service for that step. Multiple requests within one step are combined. The next step starts a fresh receipt; unconfirmed requests never reuse an earlier receipt. Stopping clears it. This presentation does not change the request payload. The gateway can use part of a request or answer from phone controls alone. Its in-memory Agent session expires after 30 minutes of inactivity. The provider may retain material forwarded to it under its own terms.

For a confirmed self-hosted zero-retention deployment, build with `-PmiloZeroRetentionEndpoint=https://your-deployment.example`. The short “does not save” notice appears only when the configured help-service address matches that deployment. This setting controls the notice. The deployment must implement the promised retention behavior across its models, logs and storage.

## Run this branch on Windows

You need Python 3.10 or newer, Android Studio with SDK 37 and Android SDK Platform-Tools, the project’s Gradle daemon toolchain (JDK 25), and a running Android emulator or USB-debugging device. The app supports Android 9 and later. The Agent tests described below used an Android 35 emulator.

From a clone of the repository, run these commands in PowerShell:

```powershell
git switch mobile-direct-ai

# Use the actual SDK Location shown in Android Studio's SDK Manager.
$env:ANDROID_SDK_ROOT = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
$adb = Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe'
& $adb devices
.\gradlew.bat :app:assembleDebug
```

Once your emulator or phone appears as `device`, choose a model provider:

**Agnes remote API** — enter your key at the masked prompt:

```powershell
$env:AMELIVO_PROVIDER = 'agnes'
$env:AMELIVO_MODEL = 'agnes-2.5-flash'
$env:AGNES_API_KEY = [Net.NetworkCredential]::new('', (Read-Host 'Agnes API key' -AsSecureString)).Password
try {
    python tools\start_milo.py --switch-provider
} finally {
    Remove-Item Env:AGNES_API_KEY
}
```

**Ollama local model** — install [Ollama](https://ollama.com/) on your computer and download the model:

```powershell
ollama pull qwen2.5:7b
$env:AMELIVO_PROVIDER = 'ollama'
$env:AMELIVO_MODEL = 'qwen2.5:7b'
python tools\start_milo.py --switch-provider
```

The launcher installs `app/build/outputs/apk/debug/app-debug.apk`, forwards port `8765` over ADB, pairs the app and opens it. Keep the gateway and device connection running while you use AI guidance. The API key stays on the computer. Keep the pairing configuration in `.local/` private.

On macOS or Linux, use `./gradlew :app:assembleDebug` and `python3 tools/start_milo.py`. Set `ANDROID_SDK_ROOT` to your SDK location and configure the same provider variables in your shell.

## Start a task

1. Open Amelivo and tap **Start help**. On first use, follow the prompt to enable Amelivo in Android Accessibility settings and agree to screen sharing.
2. Open the app you want help with, or enter your goal in Amelivo. Tap **Continue**, review the request, then tap **Start guided task**.
3. Follow the help card. Tap **I did it** to check an action, **Check screen** to read again, or **Reply** when Amelivo asks a question. Tap **Stop** to end assistance.

## What has been tested

The gateway suite has **87 passing tests** that run without a model or API key:

```sh
python -m unittest discover -s server
```

The following are historical results from gateway 54, not acceptance results for gateway 56. Re-run live tests after changing the model or pipeline:

| Scenario | Result |
|---|---|
| Increase Android font size | **Passed.** Confirming without changing the value left the task open. A real slider drag changed Android’s font scale and the Agent reported completion. |
| Lower Android media volume | **Passed.** The Agent retained the earlier value while the slider was out of view and verified the decrease. |
| View train details from an already-filled route | **Passed** on the controlled train page in Chrome. |
| Save a calendar draft | **Passed** on the controlled calendar page in Chrome. The Agent waited for the save confirmation. |
| Change the destination from Zurich to Bern | **Failed** on the controlled train page. The route changed to Bern, but the Agent asked the user to enter Bern again. |

The Chrome scenarios exercise real Android accessibility, user interactions, gateway requests and live model responses against test pages. Official SBB and native Google Calendar flows remain unverified on this branch.

[Test commands and fixtures](docs/DEVELOPMENT.md) · [Historical verification](docs/VERIFICATION.md)

## Where to look in the code

| Path | Role |
|---|---|
| [`app/`](app/) | Android UI, Accessibility service, help overlay and emulator tests. |
| [`server/agent.py`](server/agent.py) | Agent session, task events, state comparison and next-step decisions. |
| [`server/milo_server.py`](server/milo_server.py) | Local gateway endpoints, model calls and response validation. |
| [`tools/start_milo.py`](tools/start_milo.py) | Starts the gateway, installs the APK and pairs the device. |
| [`travel-demo/`](travel-demo/) | Separate fictional booking demo used for earlier tests. |
