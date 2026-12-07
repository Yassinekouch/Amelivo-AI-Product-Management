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

## Remaining generic rules and data

Privacy exclusions, payload limits, JSON/action schemas, actual-control membership, field/slider roles, HTTPS validation, launch approval, Stop, stale-response checks, bounded retries and expiry remain program rules. They do not define a task's route or semantic success condition.

Criteria, one prior public observation and first numeric measurements stay in session RAM and may be forwarded to the selected model during later checks. Raw editable-field values remain excluded. Stop clears phone memory and requests deletion of the gateway session; failed cleanup relies on expiry. This is separate from the provider's retention behavior. Request contents are not logged to disk.

## Tests and limits

```powershell
python -m unittest discover -s server -q
python server/check_generic_generation.py --provider agnes --model agnes-2.5-flash
```

The live check uses a real model over public synthetic observations: font size, media volume, a previously unseen exposure control and saving a draft. It checks unchanged and opposite changes before completion. This is not Android end-to-end. `UiInstrumentation` modes `agent-font` and `agent-volume` drive real Android controls against the paired gateway. Historical gateway 54 results do not certify gateway 56.

The writer and reviewer may use the same provider/model. Separate calls do not guarantee independence from shared mistakes. Semantic criteria, bindings and meaningfulness of evidence can still be wrong. Extra calls also increase latency and cost. Universal task success is not established.
