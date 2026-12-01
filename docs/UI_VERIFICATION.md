# Simplified interface — 11 November 2026

Branch: `ui-improvements`.

The home screen has one primary task entry, examples on demand and a separate settings entry. Starting help opens task entry directly. The guidance card uses a white surface, lighter typography, one primary action, More, Stop and an explicit Hide control. Voice/display and less frequent help tools are grouped in secondary menus. The send preview shows a short summary with expandable sharing details.

Task entry now uses a custom white card with a filled multiline input, one blue Continue action, and separate Cancel/Stop controls. Empty input disables Continue. The system dialog underline and default three-button action row are removed.

Verification on the `Amelivo_API_35` Android emulator:

- Debug application and UI-test APK build successfully with cached dependencies.
- `UiInstrumentation` passed the home/example flow, direct task entry, request review and expandable sharing details.
- Expanded/compact help, menu navigation, hide/reopen and Stop passed through real UI taps.
- Compact help was measured smaller than expanded help, with Stop inside the card.
- Largest text retained visible task and settings controls; standard text was restored.
- Empty/filled Continue states and navigation to review passed. The largest-text input kept Continue, Cancel and Stop visible, and Cancel/Stop were exercised before restoring standard text.
- Home, task entry, send preview and help-card screenshots were inspected. The test also saves a largest-text screenshot.

The runner uses Android's actual accessibility consent/shortcut and waits for setup dialogs. It sends no AI request, makes no booking and does not validate LLM guidance or arbitrary-task completion. See `DEVELOPMENT.md` for the repeatable UI-test command.
