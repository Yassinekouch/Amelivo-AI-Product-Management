# General guidance pipeline

Gateway 56 removes task-specific routing, caption filters, goal-language regexes and completion shortcuts from the generator. Examples and controlled test pages remain fixtures, not production decision rules.

```mermaid
flowchart LR
    G[Human goal and observations] --> C[Model defines success criteria]
    C --> W[Model proposes one step]
    W --> V[Independent model review]
    V --> E[Generic evidence and measurement checks]
    E --> R[Show step or confirm completion]
    E -->|Unverified| W
    R -->|Human acts| G
```

## Responsibilities

- `server/generation.py`: model-defined criteria, observed initial values, one generated suggestion and an independent review. The reviewer checks relevance, factual claims and whether the answer contains a single action. Invalid output can be repaired once before offering a retry.
- `server/agent.py`: criteria, first measurements, one previous public observation, milestones and pending action in RAM. It coordinates reflection, replanning and expiry. A changed human goal can replace the contract; acknowledgements preserve it.
- `server/milo_server.py`: privacy and protocol checks, provider transport and model-selected starting apps or HTTPS pages. Named services are no longer mapped to fixed URLs or task-specific instructions.
- Android: installed-app and HTTPS validation, user approval before opening, actual-control highlighting, Stop and stale-response rejection.

## Success contracts

The model chooses criteria with generic `increase`, `decrease`, `equals` or `observed` operators. Numeric control bindings must refer to actual measured sliders; unbound criteria may bind when the control becomes observable. Initial measurements come from the phone, not the model. Wrong-direction, unchanged, missing or another app's values cannot establish a relative numeric change.

The reviewer must account for every criterion with exact current evidence. The host checks criterion IDs, evidence membership and numeric comparisons. A true numeric comparison does not skip model generation or independent review. Semantic criteria and the meaning of control bindings remain model judgements.

Gateway 62 also supplies `criterion_measurements`: the original observed value,
current value and program-calculated comparison for each model-defined numeric
criterion. The previous screen remains separate and never replaces the task's
first measurement. If a reviewer says the goal is achieved but omits the required
evidence token, one bounded review repair rechecks the same proposal and observations.
It does not ask the person to repeat an already successful adjustment, and it still
must pass the unchanged completion guards. No task-specific caption or success rule
is introduced.

Gateway 64 distinguishes numeric measurements, selected options, relative selection
changes and other observed outcomes. Android reads checked/selected states even
when a radio indicator and its caption are separate views, and includes public
state descriptions without editable values. The model may ground an unresolved
numeric assumption in an actual choice UI, preserving the criterion IDs, other
goal parts and the initial observations. Relative choice completion needs a new
current `Selected:` token in the same app and option context plus independent
semantic review of the requested direction; option order is never treated as a
numeric size. Current evidence and an initial choice cannot be borrowed from a
different app or page. A UI which exposes no usable selection evidence remains
uncertain rather than automatically successful.

The bounded evidence repair also covers selected options: if the reviewer approves
completion but omits its exact current selection token, it reviews the same
observations once more. Unchanged choices, unrelated option contexts and changes
in the wrong semantic direction still cannot bypass the completion checks.

Guidance, plans, questions and completion messages are requested in English,
regardless of the request or screen language. Exact on-screen captions retain
their original spelling. Internal recovery categories distinguish contract,
writer, reviewer and completion-evidence failures without logging screen content.

## Remaining generic rules and data

Gateway 68 repairs an invalid model-defined contract once using its validation
category. Numeric operators and selection evidence must still agree; the host
does not silently reinterpret an invalid criterion. Contract instructions exclude
redundant or unobservable requirements that duplicate the requested outcome.
See [the real Android UI run](REAL_UI_E2E.md) for the reproduced failure and fix.

Gateway 67 assesses the whole outcome before generating another instruction when
checking an action's result. Verified completion no longer depends on the writer
first producing a valid next action. This uses the same model-defined criteria,
initial observations and evidence guards; wrong-direction or missing evidence
still cannot complete. A successful result check skips the writer call entirely.

Gateway 66 uses public radio-group option membership for selection context when
Android exposes it. Changing surrounding increment/decrement or navigation
buttons no longer creates a new selection baseline. The fallback for screens
without group membership remains conservative. Android 12's text-size control
exposes RadioGroup options rather than a SeekBar; this was verified by actual
touch changes and production readScreen observations, not assumed from its look.

Gateway 65 reviews goal achievement separately from the proposed next action.
An unnecessary next action can be rejected while a separately approved English
completion message is returned, provided every criterion still passes the existing
evidence guards. A rejected completion message cannot fall through to completion.
After `finish`, the Agent retains a terminal result until end or session expiry;
late screen/check events return that result without model calls. A new task creates
a new session. No task-specific success rule is introduced.

Privacy exclusions, payload limits, JSON/action schemas, actual-control membership, field/slider roles, HTTPS validation, launch approval, Stop, stale-response checks, bounded retries and expiry remain program rules. They do not define a task's route or semantic success condition.

Criteria, one prior public observation and first numeric measurements stay in session RAM and may be forwarded to the selected model during later checks. Raw editable-field values remain excluded. Stop clears phone memory and requests deletion of the gateway session; failed cleanup relies on expiry. This is separate from the provider's retention behavior. Request contents are not logged to disk.

## Tests and limits

```powershell
python -m unittest discover -s server -q
python server/check_generic_generation.py --provider agnes --model agnes-2.5-flash
```

The live check uses a real model over public synthetic observations: font size, media volume, a previously unseen exposure control and saving a draft. It checks unchanged and opposite changes before completion. This is not Android end-to-end. `UiInstrumentation` modes `agent-font` and `agent-volume` drive real Android controls against the paired gateway. Historical gateway 54 results do not certify gateway 56.

The writer and reviewer may use the same provider/model. Separate calls do not guarantee independence from shared mistakes. Semantic criteria, bindings and meaningfulness of evidence can still be wrong. Extra calls also increase latency and cost. Universal task success is not established.
