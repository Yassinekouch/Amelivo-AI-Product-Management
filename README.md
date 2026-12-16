# Amelivo

**EPFL CS-500 · AI Product Management**

[![Download APK](https://img.shields.io/badge/Download_APK-Android_9%2B-28558C?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Yassinekouch/Amelivo-AI-Product-Management/releases/download/v0.5.0-demo/Amelivo-debug.apk)

[Release notes and SHA-256](https://github.com/Yassinekouch/Amelivo-AI-Product-Management/releases/tag/v0.5.0-demo) · Debug build for 64-bit ARM and x86_64 devices

Amelivo helps older adults complete everyday tasks on Android. Say or type **“Make the text bigger”** and Amelivo guides you through Settings, one step at a time. You make every tap and swipe.

[Watch the demo](#product-demo) · [Phone setup](mvp/docs/MOBILE_TESTING.md) · [Developer guide](mvp/docs/DEVELOPMENT.md)

## Product demo

1080p · 1 min 39 sec

https://github.com/user-attachments/assets/dba37556-a10d-4b36-9b03-e0c74b876e7d

## How it works

1. **Describe your goal.** Choose **Talk to me**, **Type instead**, or a suggested task.
2. **Review what you share.** Check the request and app list before starting.
3. **Follow the highlight.** Amelivo reads the current screen through Android Accessibility and highlights the next control when it can locate it.
4. **Check the result.** Amelivo reads the screen again and compares the outcome with your goal. If you move the font slider left by mistake, it can guide you back to the right.

Amelivo checks the suggested action and task completion separately. A valid next step does not mean the task is finished.

## Quick start

The default setup runs the guidance logic on the phone and connects to a model over HTTPS. It requires an internet connection and your own API key. The APK includes Python, so you can disconnect the computer after installation.

**Device** — Android 9 or later on a 64-bit ARM phone or an x86_64 emulator. Android 15 is a good starting point.

**Install** — Download the APK above, open it on your Android device, then skip to **Connect and try it**.

**Build from source (optional)** — Install Android SDK Platform 37, Platform-Tools, and JDK 25. Set `ANDROID_HOME` to your SDK directory. Start an emulator or connect a phone with USB debugging enabled, then run from the `mvp/` directory (first run `cd mvp` from the repository root).

| Platform | Build and install |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat :app:installDebug` |
| macOS / Linux | `./gradlew :app:installDebug` |

**Connect and try it**

1. Open Amelivo and go to **Settings → AI connection**.
2. Enter the HTTPS API base URL, model name, and API key. The provider must support OpenAI-compatible `/chat/completions` and JSON responses.
3. Tap **Check connection**, then **Save and finish**.
4. Select **Make text bigger**. Enable Amelivo in Android Accessibility settings when prompted, review the sharing options, and tap **Start task**.

For voice input on an emulator, enable **Extended Controls → Microphone → Enable Host Microphone Access**. If offline recognition is unavailable, you can use Android’s online speech service or type instead.

## Privacy and control

On your first task, choose when Amelivo should ask before sharing a step. Change this later in **Settings → Sharing approval**.

| Mode | What happens |
| --- | --- |
| **Ask me first** | Amelivo waits for your approval before sharing each step. |
| **Auto-send** | A four-second preview appears. Tap **Your privacy** to pause and inspect the details. Amelivo also pauses if it detects sensitive information. |

A step can include your request, app names, screen labels, control values, device details, and relevant task history. The same approval covers generating and checking guidance for that step. Amelivo excludes screenshots and raw editable-field values from guidance requests.

**Stop** ends the session. Amelivo can remember successful routes locally for future tasks. The selected provider’s retention policy and API charges apply. Sensitive information may still appear in screen labels, so use a demo account and avoid passwords or payment details.

## Explore the project

| Component | Where to start |
| --- | --- |
| Android interface and screen reading | [App source](mvp/app/src/main/java/org/milo/prototype/) |
| Task state and next-step decisions | [Agent](mvp/server/agent.py) |
| Guidance generation and verification | [Generator](mvp/server/generation.py) |
| Optional computer gateway for Ollama or Agnes | [Launcher](mvp/tools/start_milo.py) · [Gateway](mvp/server/milo_server.py) |

The optional gateway uses the same guidance code as the phone. Use the gateway from this checkout so it supports sharing previews.

**Prototype limits** — Guidance depends on what each app exposes through Android Accessibility. Missing labels, custom controls, or ambiguous screen changes can prevent Amelivo from verifying a step. See [how guidance is checked](mvp/docs/GENERIC_GUIDANCE.md) and [historical evaluation results](mvp/docs/VERIFICATION.md).

## Submission materials

| Folder | Contents |
| --- | --- |
| [MVP](mvp/) | Android app, Gradle project, Python agent and gateway, optional travel demo, technical documentation and tools. |
| [Evidence](evidence/) | Research, testing, earlier prototypes, screenshots and restricted evidence links. |
| [Resources](resources/) | Product requirements, roadmap and project reference inventory. |
| [Deliverables](deliverables/) | Assignment presentations, final demo video, screenshots and links to original presentation files. |

Participant-level materials remain in the [original Google Drive folder](https://drive.google.com/drive/folders/1mSAfljnH9WcZR6q3fv3X9J0F8h8EWU1T). Request access from the owner if required. The installable Android APK is available from the release linked at the top of this README.
