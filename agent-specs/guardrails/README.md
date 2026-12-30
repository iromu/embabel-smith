# The guardrails spec

This spec exists to exercise the output guardrails format. It is the only manifest in the catalog
that declares `guardrails:`. What is interesting is not the prompt, which writes a short summary
from the request, but the three declarations the spec carries and the enforcement state each one
is in today.

## What the spec declares

**Agent level, `manifest.yml`:** two deterministic secrets rails.

- `target: reply`, `pattern: "sk-[a-zA-Z0-9]{20,}"`, `severity: CRITICAL`. Fires after the tool
  loop, on the delivered reply only. A CRITICAL detection halts the run before the offending
  output is delivered.
- `target: typed-object`, `severity: WARNING`. Fires after conversion: the runtime renders the
  run's declared converted outputs, here the goal's and the step's `GuardedSummary` bound as
  `guardedSummary`, and checks them off the blackboard. Input bindings are never inspected.
  WARNING is logged only.

**Step level, `steps/writeSummary.yml`:** one model-based policy rail carrying a judge `prompt`
and `severity: WARNING`. The declaration ingests, validates and round-trips; the runtime logs
that the rail was skipped. Enforcement is deferred: 1.5.6 has no per-interaction attachment seam
for judge rails (POC P2), and when wired it reuses the agent's configured chat model rather than
adding a provider dependency.

The two lists compose as a union the runtime collects in declaration order and applies at
run-level seams. Step-level scoping is not observable at those seams, because the platform exposes
only the final result after the tool loop (POC P7), so the step's declaration applies to the run's
delivered output beside the agent-level ones.

## What is enforced today

The `concern` picks the rail, and today only the `secrets` concern carries a built-in detection;
the other concerns' rails pass rather than guess. The declared `pattern`, `prompt`, `expression`
and `severity` are carried by the format, but their enforcement wiring is pending: the severity a
rail reports is the one its built-in check produces. Of this spec's three rails, the two
deterministic secrets rails run their built-in detection at the seams their `target` names, and
the model-based rail is logged and skipped.

The severity ladder at the reply and typed-object seams: INFO, WARNING and ERROR are logged only,
and CRITICAL throws the violation so the run fails with a guardrail outcome. A side-effect rail,
which this spec does not declare, would fire at the script-call boundary and be disclosed in the
log at its severity, never refused, because the call has already run and is irreversible.

## Authoring note

Declare `severity` explicitly on every entry. An omitted severity reads back as a null component,
but the writer emits `severity: WARNING` through the model's accessor, so the component-equality
round trip the corpus gate asserts (`CheckedInAgentSpecsRoundTripTest`) fails on the difference.

## Where the detail lives

- Grammar, field table and validation checks: `docs/reference/spec-format.md`, the Guardrails
  section.
- Seams, per-kind behaviour and the current enforcement state:
  `docs/concepts/output-guardrails.md`.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_guardrails("guardrails")
    step_writeSummary("writeSummary")
    type_GuardedSummary("GuardedSummary")
    entry_UserInput("UserInput")
    goal_guardedSummaryProduced("guardedSummaryProduced")
    agent_guardrails -.-> step_writeSummary
    step_writeSummary --> type_GuardedSummary
    entry_UserInput --> step_writeSummary
    type_GuardedSummary --> goal_guardedSummaryProduced
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_guardrails agent
    class step_writeSummary step
    class type_GuardedSummary type
    class entry_UserInput entry
    class goal_guardedSummaryProduced goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
