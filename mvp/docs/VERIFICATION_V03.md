# Amelivo 0.3 verification — 12 October 2026

The controlled external-app demonstration passed on the installed Pixel 10 Pro emulator with a real Ollama llama3.2:3b model on this Mac. The assistant and Daytrip Travel are separate APKs and Android packages.

## Live UI and model checks — passed

The BookingInstrumentation runner used the actual Android permission UI, session and app consent, live accessibility labels, live model replies and website buttons. It did not substitute canned model answers.

- Accessibility enabled through Android settings; session started only after explicit agreement.
- Separate Daytrip app allowed for that session; automatic demo AI guidance separately agreed.
- Train: search, journey selection, saved sample traveller, review, simulated payment, confirmation.
- Flight: the same complete flow through confirmation.
- At each of the ten decision steps, the model's suggested target matched the correct next website button and that button was currently visible/readable. The test made the taps; the assistant does not.
- Model guidance also answered a brightness question on the external Android Settings display screen, following separate app permission and a request preview.
- Stop removed the assistant and ended accessibility access.
- Android offline text-to-speech completed a voice sample.

Final focused runner output: `BOOKING AND CROSS-APP CHECKS PASSED`.

## Build and automated checks — passed

- Both debug APKs assembled successfully.
- 16 Kotlin unit tests passed: original practice guide, privacy policy and both booking guides.
- 10 Python gateway tests passed, including invalid targets, private questions/apps, provider changes and the restricted fictional-payment exception.
- Android lint: no errors. The last full report contains 29 assistant warnings and 3 travel-app warnings, mainly literal English UI text/platform deprecations and prototype configuration. These are not accessibility certification results.

## Design and implementation review

The separate travel website has Daytrip branding, booking controls and confirmation details without Amelivo/assistant wording. Its payment and ticket remain discreetly identified as simulated. Amelivo uses a compact card, warm palette, larger text, a smiling waving/blinking character and a thinking state. It supports a still character and respects Android's disabled-animation setting. The suggested target outline is non-touchable; the person can press the underlying website control. The demo reserves space below its website content for the assistant.

The window reader selects the underlying application window, excluding Amelivo's overlay and dialogs. This corrects the earlier cross-app screen-change problem. An Android accessibility feedback interruption now stops speech instead of ending an otherwise consented session.

## Limits not verified by these results

- Human speech recognition, accents, physical-phone microphone/TTS audibility and older-adult acceptance need checks on the actual demonstration device with participants.
- No real flight or train booking/payment was made. Daytrip's fare, saved traveller, card and confirmation are fictional.
- CFF/SBB Mobile and real airline browser checkout flows have not been comprehensively tested. Accessibility content can differ by app/device/site version. Real card/password/private screens pause reading.
- The optional OpenAI adapter has not been used with a paid account. Default demo guidance uses the free local Mac model.
- The model is not embedded in the phone APK: the Mac must remain awake and connected. If an AI step cannot be verified or the connection fails, the card explicitly labels the offline demo hint.
- The earlier 0.1 practice/research checks are preserved in VERIFICATION_V1.md; they are historical evidence and were not all rerun after this interface change.

Read DEMO.md for the presentation flow and README.md for installation.
