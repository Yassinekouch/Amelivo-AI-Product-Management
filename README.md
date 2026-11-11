# Amelivo · AI Product Management

Amelivo is a university course project exploring a friendly Android AI assistant for older adults. It explains the next phone action, highlights visible buttons/fields, and remembers the conversation during a session. The user makes every tap. Its normal interface has no practice pages or research/testing commands.

**Status: course preview, not a finished production assistant.** Automatic app opening and a two-step highlighted Maps flow passed in the emulator. Longer tasks still sometimes stall with the local model. Do not rely on it for purchases, payments, medical decisions or urgent tasks.

## Download the APK

- [Download Amelivo v0.4.0 APK](https://github.com/Yassinekouch/Amelivo-AI-Product-Management/releases/download/v0.4.0/Amelivo-v0.4.0.apk)
- [Release page and checksums](https://github.com/Yassinekouch/Amelivo-AI-Product-Management/releases/tag/v0.4.0)

The repository and downloads are **private**: sign in with an invited GitHub account. Open the downloaded APK on Android and allow installation from that source only if you trust this course project. Minimum Android version: Android 9 (API 28). This is a debug-signed development APK, not a Play Store release.

**Installing the APK alone does not provide AI answers.** The model runs on a connected computer, not inside the APK. The local setup needs no paid API key. Keep the computer awake and the USB/emulator connection active.

## Set up on another computer

The tested setup is macOS with Android Studio, Android SDK platform-tools, Python 3 and [Ollama](https://ollama.com/). Clone this private repository or download and extract its source ZIP after accepting your invitation.

```sh
git clone https://github.com/Yassinekouch/Amelivo-AI-Product-Management.git
cd Amelivo-AI-Product-Management
ollama pull qwen2.5:7b
```

The model is a separate multi-gigabyte download. Response speed depends on the computer. Start an emulator in Android Studio, or connect an unlocked Android phone with USB debugging enabled and approve the computer on the phone. Check that `adb devices` lists the device.

Download the APK above and run:

```sh
python3 tools/start_milo.py --apk /absolute/path/to/Amelivo-v0.4.0.apk
```

Alternatively, put the downloaded file at `downloads/Amelivo-v0.4.0.apk` inside this project and double-click **Start Amelivo.command** on macOS. The launcher installs the APK, starts local AI, forwards port 8765 over the authorized device connection, pairs the app and opens it. Its private `.local/` token files must never be shared.

Set `ANDROID_SDK_ROOT` to your Android SDK folder if it differs from the default macOS location. Linux/Windows users must set that variable and use the Python launcher; the `.command` shortcut is macOS-only. Other desktop platforms have not been verified.

## Build and test from source

Open the repository root in Android Studio and synchronize Gradle. This project uses Android SDK 37 and the configured JDK 25 daemon toolchain; Android Studio generates machine-specific SDK settings, which are not checked in.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
python3 -m unittest discover -s server -p 'test_*.py'
```

On Windows use `gradlew.bat`. The APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. Gateway unit tests use mocked inference and need no API key/model. The latest automated checks passed: 20 Android unit tests and 54 gateway tests. Separate live UI/model checks can change emulator state; consult the verification notes before running or citing them. The full Maps task with the final simplified retry was interrupted when work paused, not validated to completion.

## Share with group members

The owner can invite members through **Settings → Collaborators → Add people**. Members must accept the invitation to access source and APK downloads. Use Issues for feedback, describing the device, request and failed step without uploading credentials or private screen captures.

Local credentials, machine settings, build caches, duplicate presentation copies and raw local test captures are excluded from Git. Historical presentation files are coursework evidence, not proof of the current build's full-task reliability.

## Start using Amelivo

1. Start the emulator, or connect an unlocked Android phone with approved USB debugging.
2. Double-click **Start Amelivo.command** on this Mac. It installs Amelivo and connects the local AI.
3. Once, choose **Start Amelivo → Open Android settings**, select Amelivo and enable **Amelivo shortcut → Accessibility button**. Some phones also show **Use Amelivo**.
4. Choose **Start assistance → Agree and start** the first time, or tap the pinned Amelivo button and agree there. Later, tap the pinned face from any app to start help without entering Amelivo. During a session it reopens the help card without resetting your goal. Android access stays ready after Stop; reading does not start silently in the background.
5. Choose **Book a train ticket**, **Book a flight**, or **Use my phone**. Travel choices open the actual SBB/SWISS websites in your browser. You can also open another app yourself.
6. Use **Tell me your goal → Start guided task** (or the pinned button's task entry) for a short overview and remembered screen-by-screen help. AI selects a supported installed app or website; the overview shows the destination. Tap **Let’s begin** to open it automatically. Website search queries are shown before opening. Instructions name the verified button or field and show a gold outline. **I did it** confirms your step without sharing field values and checks the full goal. If completion has visible supporting evidence, Amelivo briefly says All done, closes assistance and stops reading automatically; the pinned face remains ready. Otherwise it gives the next step. **Speak** and **More → Ask a question** add information; **That didn’t work · Try another way** requests a different route. Reviewed conversation stays in RAM until assistance stops; this is not permanent memory or a guarantee of arbitrary-app task completion.
7. Follow the current instruction in the help card. **I did it** checks an action, **Check screen** checks after a scroll or gesture, and **Reply** answers a question. Open **More** for voice, card size and other controls. Drag the header to move the card, or hide it for more room.
8. **Stop** (or **Stop assistance** when the card is collapsed) ends screen sharing across all apps.

Amelivo remains with you when you open the browser or change apps. Editable values and password nodes are omitted; ordinary sign-in, booking and payment navigation labels do not pause the whole session. Banking, messaging and health apps remain private. **More → Keep this app private** excludes an app for the rest of the session.

## Comfortable and personal

**Settings & voice** offers larger text, a still companion, Android voice settings, AI connection and privacy information. Gentle animation respects Android's disabled-animation preference. Spoken questions are transcribed and reviewed before sending. On-device recognition is preferred; Android online speech input requires a separate choice when needed. Answers use an offline English TTS voice, with repeat, mute and speed under More.

AI can make mistakes. You choose dates, review amounts and terms, and make all taps yourself, including any final booking/payment. Amelivo never enters details, submits a booking or charges a card.

## AI connection

**Keep the Mac awake and USB connected.** The prepared setup uses the free local Ollama qwen2.5:7b model on this computer. No paid API key is needed. The model is not embedded in the phone APK. The launcher pairs the app securely over USB/emulator forwarding; no public network server is opened.

Before each ordinary request, the app shows the question and screen labels sent to your connected AI. No screenshots, audio recordings or request-content logs are saved. Common contact/long-number patterns are redacted. These safeguards are heuristic, so inspect the preview and keep private information to yourself.

### Remote Agnes AI on Windows

Start the Android emulator and build the debug APK from the current source. In PowerShell at the project root, set the SDK path to your installation and enter your Agnes API key at the masked prompt:

```powershell
$env:ANDROID_SDK_ROOT = "$env:LOCALAPPDATA\Android\Sdk"
$env:AMELIVO_PROVIDER = 'agnes'
$env:AMELIVO_MODEL = 'agnes-2.5-flash'
$env:AGNES_API_KEY = [Net.NetworkCredential]::new('', (Read-Host 'Agnes API key' -AsSecureString)).Password
try {
    py -3 tools\start_milo.py --switch-provider
} finally {
    Remove-Item Env:AGNES_API_KEY
}
```

The gateway sends reviewed questions, permitted screen labels and recent task context to the Agnes Chat Completions endpoint. The APK stores only its gateway pairing code. The launcher requires an explicit `--switch-provider` to replace a running gateway that uses another provider.

## Files

- `app/`: Android assistant, screen overlay, voice, privacy filtering and tests.
- `server/`: local AI gateway, prompts, response checks and model tests.
- `tools/`: device connection launcher and presentation-video tooling.
- `travel-demo/`: independent fictional booking app/site; no real tickets or charges.
- `presentation-assets/`: presentation video, screenshots and narration notes.
- `docs/`: research, development and verification history. Older reports describe older builds.

- Installable assistant: `app/build/outputs/apk/debug/app-debug.apk`
- [Current verification](docs/VERIFICATION.md)
- [Development and external presentation setup](docs/DEVELOPMENT.md)

The separate Daytrip Travel application and local booking website remain available for external presentation/verification. They are not inside Amelivo and are not part of its normal installation or home screen. Their payments are simulated and tickets are not valid for travel.

Real browser/app interfaces may expose incomplete accessibility content. Actual CFF and airline purchase flows, physical-phone speech and older-adult acceptance require checks on the intended device. The original app ID `org.milo.prototype` is retained for installation compatibility; the displayed app name is Amelivo.
