# Continuous task guidance

Start Amelivo and agree to screen sharing. Select **Tell me your goal**, describe the full result you want, then select **Start guided task** after reviewing the sharing notice. Open the app or website you want to use.

Amelivo first gives a brief overview of the usual process. Select **Let’s begin** and open your app. It remembers the objective and six recent exchanges during this session. When an accessible screen changes and settles, it requests a short next instruction automatically. You make every tap. Voice or typed follow-up questions add information without replacing the original objective. The gold outline identifies the verified button or input field. After entering information, select **I did it** to confirm that step: private field values are not sent to AI. **More → Finish this guidance** ends the remembered task. Stop assistance ends reading, audio and sharing and clears the task, while keeping the one-time Android accessibility grant ready for your next session.

After your first consent, **Start assistance** restarts reading with one tap. Amelivo does not record your screen and does not silently restart an active session after an Android service restart. You can revoke the grant yourself in Android Accessibility settings.

The Android pinned accessibility button now starts help directly over the app you are using, opening task entry without launching MainActivity. If assistance is already active, it reopens the existing card and leaves its goal and requests intact. Android shortcut assignment and first sharing agreement are one-time setup; the app's start button remains a fallback for devices without an on-screen shortcut.

**I did it** also asks the AI to check whether the full requested outcome is visibly achieved. Completion requires exact visible-label evidence, not merely a confirmed field or an app opened. A Maps Start button does not prove active navigation, and Calendar's Save button does not prove a saved event. After verified completion, Amelivo announces it briefly, closes the card and ends reading; the Android pinned shortcut remains. If the goal is incomplete or cannot be verified, help does not auto-close. Verification remains model-based and is not a universal guarantee.

## Full-goal guidance update — 13 October 2026

Every guided-task response now checks the full result, not only responses to I did it. The request includes the original goal, recent exchanges, current public controls/fields and a short screen-supported progress note. The progress note is kept separately from the six recent exchanges and is cleared for a new goal or Stop. Empty or unsupported progress notes are not remembered.

The decision prompt prioritises current screen state over old instructions: decide whether the goal is achieved, whether the current app/page is relevant, and then choose one immediate action. Tap instructions must name the exact target their gold outline points to. Writing and submitting are separate steps. A vague promise to try another route is not accepted as a working step.

Explicit Google Maps/Google Calendar goals on an unrelated native screen can receive a verified Navigate up/Back recovery step. A model-recognised wrong page can fall back to an actual return control after two invalid attempts, only when there are no editable fields, unsaved-change warnings or active navigation. This recovery wording does not falsely claim that Back opens the requested app. Without a verified control, guidance can offer a precise gesture or ask a necessary question; it does not invent a button or location.

Exit navigation is treated as evidence that Maps navigation is already running, not an invitation to stop it. A selected weather forecast for the wrong weekday cannot finish a today-weather request. Current labels remain decisive; progress memory alone is not completion evidence.

On supported local speech output, the completion card closes after its announcement finishes; without speech it stays visible briefly before ending reading. The assistant continues to explain rather than perform taps. Private-app exclusions and manual final booking/payment confirmation remain unchanged.

There is no automatic completion detection or task planner in this flow. You decide when you are done. Password and editable-field values are excluded; public field hints can be read. Protected apps remain private.

If a proposed instruction cannot be verified, the AI makes one alternate attempt using the same goal. If neither suggestion is verifiable, Amelivo asks what happened instead of suggesting an invented button. Select **More → That didn’t work · Try another way** when a step fails in practice; the next request includes the failed suggestion and asks for a different route. Requests do not repeat indefinitely. Network failures and private screens remain separate from guidance failures.

This is general guidance across accessible apps, not a guarantee that every app or task can be completed. Apps that hide accessible labels, private screens, connectivity failures, and missing information may require your help. The connected computer supplies the local AI. No automatic tapping, purchases, or payments are performed.

Verification for this change: Android compilation and unit checks plus gateway contract/privacy tests. A full real-device, multi-app task completion test remains necessary before claiming universal reliability.
