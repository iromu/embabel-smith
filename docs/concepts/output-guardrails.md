# Output guardrails

A run produces output at three places: the reply it delivers, the tool calls it makes, and the typed
objects its steps convert into. An **output guardrail** is a check a spec declares on one of those
outputs — a `guardrails` list on `manifest.yml` and a per-step `guardrails` list, the two composing
as a union that the runtime applies at the run-level seams: the platform exposes only the final
result after the tool loop, so both lists join the run's checks in declaration order rather than
each step checking only its own output. Each guardrail names the output it checks (`target`),
the mechanism that checks it (`kind`), and what it looks for (`concern`). The field-level grammar —
every field, its values and the parse-time refusals — is in the [agent spec format
reference](../reference/spec-format.md#guardrails).

## The taxonomy

Three axes decide a guardrail, and the format carries each as a field:

| Axis | Field | Values | What it decides |
| --- | --- | --- | --- |
| Target | `target` | `reply`, `side-effect`, `typed-object` | the output checked, and therefore the seam that enforces it |
| Mechanism | `kind` | `deterministic`, `model-based` | how the check runs — a built-in check, or a question put to a judge model |
| Concern | `concern` | `secrets`, `policy`, `hallucination`, `permissions`, `calculation`, `other` | what the guardrail looks for, and therefore which rail runs |

Of the three, the `target` decides the seam, and the seam decides whether a detection can still stop
the output. The `concern` picks the rail: `secrets`, `policy`, `hallucination`, `permissions`,
`calculation` and `other` each map to a rail class `GuardRailFactory` builds, and the rail carries
the check and the severity its detection reports.

The mechanism axis is where the cost lives. A `deterministic` guardrail runs a built-in check with no
model call. A `model-based` guardrail would put its `prompt` to a judge model; the Constitutional
Classifiers literature estimates that cost at 23.7% inference overhead and a 0.38% absolute increase
in production-traffic refusals, measured in that paper's own deployment — the reason a model-based
check earns an advisory severity rather than a halting one. The figures are literature estimates,
not measurements: no platform measurement was run, and the judge wiring is deferred with
model-based enforcement.

## The seams

Each target is enforced at the one boundary a Java host actually controls, and the three behave
differently because the three outputs differ.

- **`reply` — after the run, before delivery.** The platform's assistant-message seam fires only
  globally-registered rails, so a spec-declared reply guardrail never reaches it;
  `ReplyGuardrailChecker` validates the delivered output after the run and before the result is
  returned, once per run and on the final result only. The run's blackboard is handed to each rail as
  fact-grounding context. A CRITICAL detection throws and the offending reply is never delivered; the
  advisory severities are logged.
- **`side-effect` — at the tool-call boundary, disclosed not refused.** The platform builds
  `ToolCallInspector`s internally per step, so a host declaration never reaches one; the boundary a
  host does control is the skill-script execution engine, which `SideEffectGuardrailEngine` wraps. A
  side effect is irreversible and the preventive seam is out of a host's reach, so a detection is
  disclosed in the log and the call runs anyway — the violation is named, never blocked. The rails
  check what the call carried and said — the call's argument strings, its stdin, the input files'
  path strings, and a successful script's output — not the script's source or the input files'
  contents, so a violation carried inside a file's body is out of their view. The blackboard they
  are handed carries none of the run's facts.
- **`typed-object` — after conversion, on the blackboard.** The jakarta validation path cannot
  observe a spec-generated `DynamicType`, so `TypedObjectGuardrailChecker` renders the run's
  converted output objects — the objects the steps declare as their outputs — off the blackboard and
  checks them there; input bindings are not checked. Checks run on delivered runs only — a parked or
  failed run's intermediates are not checked. A CRITICAL detection halts the run.

A resumed run delivers like any other run and is checked the same way; a resumed run whose spec
cannot be resolved for checking fails the run rather than delivering its output unchecked.

## When each kind makes sense

The POC's test-bed mapping assessed the guardrail kinds against the real catalog specs — an
assessment, not observed firing — and the value is not uniform (P11, `poc-32-output-guardrails`):

| Guardrail | Makes sense on | Why |
| --- | --- | --- |
| Fact-grounding / hallucination, `reply` | multi-step specs that chain outputs | a later step quoting an earlier one is where hallucination enters |
| Typed-object calculation, `typed-object` | specs producing typed, numeric output | the check reads the converted object's fields, not prose |
| Side-effect permissions / limits, `side-effect` | tool-executing specs | the call is the irreversible act; the check names what it carried |
| Secrets in tool results, `side-effect` | tool-executing specs | tool output is where raw credentials surface |
| Policy / compliance / tone, `reply` | user-facing replies | the reply is the surface a person reads |
| Secrets in replies, `reply` | — | low-value: a reply is a summary, not raw data, so secrets rarely appear in one |

The last row is itself a finding: a secrets-in-reply guardrail is expected to almost never fire,
because the place secrets actually surface is the tool result, not the delivered text.

## The severity ladder

A detection carries a severity, and the ladder decides what happens to it. `INFO`, `WARNING` and
`ERROR` are logged; `CRITICAL` halts — the reply is not delivered, and at the typed-object seam the
run stops. The side-effect seam is the exception: the call has already run and is irreversible, so
every side-effect detection is disclosed in the log at its severity and none is refused. A
guardrail's declared `severity` defaults to `WARNING`.

## What is enforced today

The deterministic rails are enforced at the three seams above, but only one concern's check is built:
the `secrets` rail carries pattern detection today; the `policy`, `hallucination`, `permissions`,
`calculation` and `other` rails pass rather than guess, so a declaration in those concerns is
carried, collected and evaluated — and detects nothing until its check is implemented. Three parts
of the declaration are carried by the format but not yet wired to enforcement:

- The declared `pattern`, `expression` and `prompt` — a rail runs its concern's built-in check
  today; a spec-declared check is pending.
- The `severity` a guardrail declares — the ladder runs on the severity each rail's detection
  reports.
- The `model-based` rails — not enforced; per-interaction attachment is pending, and the runtime
  logs the skip at each seam.

The calculation concern is the sharpest case: it is meaningful on the typed-object seam, where the
checker renders the converted output objects off the blackboard, but its arithmetic-invariant check
is pending with the `expression` wiring — the seam is ready, the check is not.

## Evidence

- The declaration — `GuardrailSpec`, carried by `AgentSpec` and `ActionStepSpec`; its round-trip and
  validation — `AgentSpecRoundTripTest`, `AgentSpecValidatorTest`.
- The concern-to-rail factory and the three seams — `GuardRailFactory`, `ReplyGuardrailChecker`,
  `SideEffectGuardrailEngine`, `TypedObjectGuardrailChecker`.
- The probes behind the seams and the value mapping — [`poc-32-output-guardrails`](../../poc/poc-32-output-guardrails/README.md):
  P1 (side effects are detective), P5 and P7 (the typed-object and firing seams), P9 (judge cost,
  a literature estimate), P11 (value assessment).
- The design inquiry, the open decisions A–L and the literature review —
  [`research/08-output-guardrails.md`](../research/08-output-guardrails.md).
