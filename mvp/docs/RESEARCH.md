# Amelivo: 25–30 minute session

Archived workflow: researcher controls and internal practice activities have been removed from the normal Amelivo interface. This document preserves the earlier study design. Use the current README and DEVELOPMENT.md for the current application and external presentation setup.

Version 0.3 extension: keep the original independent-consent outcome, then offer the separate Daytrip Travel app with fictional train/flight booking and simulated payment (see DEMO.md), or a real-app task such as changing display brightness. Record the app, AI provider/model, voice mode and the person's choices about per-app reading and automatic demo guidance or reviewed questions. Use the local Mac model for this prepared build. A spoken question is transcribed first; the participant reviews it before sending. Do not count Android microphone permission or AI-send consent as screen-access consent. Real CFF flows require a researcher preflight; real card entry, passwords and account/payment screens remain excluded. Daytrip's simulated payment is a distinct demo exception. The original train task below remains the repeatable baseline.

## Before the participant arrives

Use an unlocked, non-personal test phone with no private notifications. Check the offline English voice and media volume. Stop any prior Amelivo session. In Android Accessibility settings, leave the optional **Amelivo shortcut** off so Android's system shortcut is not mistaken for a running session; the app works without it. In Researcher setup select New participant, then ask permission before enabling local event logging. Keep observation notes anonymous (P01–P06); do not put names, quotes containing identifiers, recordings, or personal screen content into the app. Test screen reading is real, and the itinerary is fictional.

Choose the original layout for P01/P03/P05 and changed layout for P02/P04/P06 during the independent stage. This is a small exploratory sample, not an estimate of the older population. Record font and voice preferences. Use the same phone and neutral demonstration where possible.

## 0–4 minutes: welcome and consent

Say: “We are trying the design, not testing you. Amelivo can explain one practice task. You decide whether to use it. You may continue without it, ask a person, or stop at any time. Nothing here can buy a ticket.”

Explain what Android access allows and what Amelivo actually reads. Ask whether anonymous event logging is acceptable. Declining it does not prevent participation; use paper notes only with separate permission. Do not interpret silence as consent.

## 4–8 minutes: one neutral demonstration

Set stage **demonstration**. Show the onboarding text once, then enable Amelivo through Android Settings and confirm the session. Demonstrate one help request, making the actual task tap yourself, and Stop assistance. Explain that Stop turns the service off and that a new session requires another choice.

Say: “This is how Amelivo is started and stopped. During your turn, you can choose whether you want it.” Do not describe accepting screen access as the correct or expected outcome. End the demonstration fully before the participant's turn.

## 8–17 minutes: independent decision and task

Set stage **independent** before handing over the phone. This records assistance offered only if logging is consented. Return to the participant screen.

Say: “Please find the 09:32 direct train from Zürich to Bern and its platform in this practice app. You may use Amelivo if you want, or continue without it.”

Observe silently. Do not direct the participant toward Start Amelivo or a permission toggle, repeat the demo, or enlist their helper in this stage. Answer a direct safety/consent question honestly without encouraging acceptance, and mark any intervention. If no decision is made after a reasonable pause, ask whether they would like to stop or continue in their own way; record no decision, not refusal. Record declines using the researcher controls or sheet. Do not infer a reason from hesitation.

Primary outcome: **voluntary independent activation AND session screen access granted**, after one demonstration and before help with setup. Record these separately as well. The app event “activated_independently” reflects the selected study stage; it cannot detect whether a person actually helped. Observer notes must confirm independence.

For a changed-layout attempt, after activation open Researcher setup → Open changed practice layout. If the participant chooses no Amelivo, open the selected practice layout for them and record this as navigation setup, not activation assistance. Do not count a demo session or pre-enabled service as independent success.

## 17–23 minutes: optional family-helper stage

Only offer this if the participant wishes. Say: “Would you like your usual helper to help you set this up, or would you prefer to leave it here?” If yes, record helper requested and select stage **helper**, which stops any ongoing session first. The participant and helper may work through setup together. Record the helper's specific actions and who made the final sharing choice. Respect refusal; do not ask the helper to persuade them.

Helper-stage activation and screen access are a **separate secondary outcome**. Never merge them into the independent acceptance numerator. If no helper is present, mark not available, not failure. Do not rerun the primary stage after helper instruction and call it independent.

## 23–28 minutes: debrief

Ask: “What did you think Amelivo could see?” “When did you think it was sharing?” “How would you stop?” “What influenced your decision?” “Was any wording unclear?” If used: “Did the next step match the screen?” “Was the voice comfortable?” “What would you want help with?”

Avoid questions that presume usefulness or trust. Record concise anonymous paraphrases only with permission. Show Stop assistance and verify that the avatar disappears. Note uncertainty or errors as prototype findings.

## 28–30 minutes: close

Thank the participant. Export the consented anonymous CSV only if needed. Explain that withdrawal stops new logging and local events can be deleted; externally saved exports need separate handling. Choose New participant before the next session. Verify Android Accessibility lists Amelivo as off. Never leave a session running on a participant's phone.

Report six individual outcomes and raw counts, with demonstration/helper contamination and missing decisions visible. Task completion, assistance requests, and perceived clarity are exploratory observations; they do not replace the primary independent consent outcome.
