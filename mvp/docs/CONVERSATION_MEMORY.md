# Session conversation

Amelivo now sends reviewed user dialogue alongside the screen. Follow-up questions during guided tasks request an immediate answer, even if the screen has not changed. The original goal is a separate field, so it cannot truncate a new question.

Memory is in RAM only: up to 12 dialogue turns plus the last 12 user requests, independently of the last six automatic task observations. Corrections and preferences therefore survive ordinary screen changes. Stopping assistance (including automatic completion) clears this memory. There is no permanent user profile or saved transcript.

The prompt asks the model to prioritize explicit user corrections, remember supplied details, and use current visible controls as supporting evidence. Memory is bounded and model interpretation can still fail; this is not a guarantee of arbitrary-app task completion.

Verification: 51 gateway checks and 16 Android unit checks pass; the new memory checks cover retained user preferences, corrections, clearing, and sensitive-text exclusion. Real local-model fixtures passed a car-to-train correction (after one validation retry), the long destination chooser and recognition of Maps' current Close navigation caption. Native Maps reached active navigation with a temporary fixed Start safeguard; that safeguard was removed to restore model-led route decisions. Full completion with the final model-led build and Calendar completion remain unverified. The presentation video predates this conversational update.
