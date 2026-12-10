# Real Android UI check: make text bigger

Date: 2026-12-10. Android 12 / API 31 emulator, Agnes `agnes-3.0-flash`,
gateway 67 before the fix and 68 after it. This is a real app UI and network
run, not an instrumentation fixture or a replay of synthetic observations.

## Reproduced failure

Started at the app home, selected the text-size example, confirmed the request
and sharing preview, then opened Settings through the generated plan. The app
showed “I need another look” at the Settings home screen, before any size change.

A dedicated local test server, using the production Handler/Agent/Generator and
real provider, captured the test's model decisions. A retry produced a criterion
with `evidence_kind=selection_change` and `comparison=increase`. These fields are
incompatible: choice changes use `comparison=observed`, while numeric operators
require measurements. It also added a redundant visual-comparison criterion.
Contract validation rejected the result with no bounded model repair, leaving
the user with the generic retry message.

This explains one directly reproduced failure, not every historical retry.

## Generic fix

Contract validation now sends a bounded, category-specific repair request back
to the model once. It does not reinterpret an invalid contract in program code,
infer success, change the original goal or replace initial observations. Two
invalid contracts still fail. The contract prompt asks for consistent evidence
representations and excludes redundant/unobservable requirements. There are no
font, Settings-caption or device-specific branches in this repair.

## Real UI results

ADB touch and text-input events operated the installed app. Screenshots were
inspected after each action. Windows computer-use initialization was unavailable.
No target application actions or success responses were injected by test mocks.

| Run | Actual actions | Result |
| --- | --- | --- |
| Typed request, version 67 | Home → Type instead → `make text bigger` → confirmation → sharing → generated Settings launch → Display → Font size → Large | Task complete; actual Android font scale 1.0 → 1.15; completion remained visible |
| Example, version 67 | Home → example → confirmation → sharing → Settings | Reproduced generic retry at Settings home |
| Example, version 68 | Home → example → confirmation → sharing → Settings → Display → Font size | Correct actionable guidance through the previous failure point |
| Unchanged, same version 68 task | Clicked “I’ve done it” while Default remained selected | No false completion; further adjustment guidance |
| Opposite change, same task | Selected Small | Model explained the decrease and asked for Large; no false completion |
| Corrected change, same task | Selected Large | Task complete; reviewer compared original Default with Large, retaining Default through the intermediate Small choice |

Screenshots and a local gallery are saved under `output/e2e-make-text-bigger/`.
The temporary test decision trace is local and ignored by Git; the diagnostic
server is stopped after this run. Production request-content logging remains off.

104 Python regression tests also passed, including the exact incompatible
contract case, bounded repair, initial-state retention and failure after two
invalid contracts. These checks supplement the real UI run above.

This covers the Android 12 emulator and configured model, not Samsung hardware,
all languages, every possible provider response or universal task success.
