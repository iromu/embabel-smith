---
title: "Output Guardrails"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/GuardrailSpec.java
  - agent-specs/guardrails/
  - poc/poc-32-output-guardrails/
  - docs/concepts/output-guardrails.md
updated_at: "2026-12-30"
---
# Output Guardrails

A run produces output at three places: the reply it delivers, the tool calls it makes, and the typed
objects its steps convert into. An **output guardrail** is a check a specification declares on one of those
outputs. A specification declares them at two scopes that compose as a union: an agent-level `guardrails`
list in `manifest.yml` and a per-step `guardrails` list in each `steps/<name>.yml`. The runtime
collects both lists in declaration order and applies the union at the run-level seams — the platform
exposes only the final result after the tool loop, so a step-level declaration applies to the run's
delivered output beside the agent-level ones ([[agent-spec-format]]).

Each guardrail is a `GuardrailSpec` naming three axes:

| Axis | Field | Values | Decides |
| --- | --- | --- | --- |
| Target | `target` | `reply`, `side-effect`, `typed-object` | the output checked — and the seam that enforces it |
| Mechanism | `kind` | `deterministic`, `model-based` | a built-in check, or a judge model |
| Concern | `concern` | `secrets`, `policy`, `hallucination`, `permissions`, `calculation`, `other` | what it looks for — the rail `GuardRailFactory` builds |

`kind`, `target` and `concern` are required (a missing one is a `PARSE_ERROR`, not a guardrail read
as off); `severity` defaults to `WARNING` and is matched case-sensitively. A value outside any
field's domain is refused at validation (`GUARDRAIL_UNKNOWN_KIND/TARGET/CONCERN/SEVERITY`), and a
misspelled `guardrail:` key in the manifest is refused as `MANIFEST_UNKNOWN_KEY` ([[validation-codes]]).

## The three seams

- **`reply` — after the run, before delivery.** The platform's assistant-message seam fires only
  globally-registered rails, so a specification-declared reply rail never reaches it; `ReplyGuardrailChecker`
  validates the delivered output once per run, on the final result only, with the run's blackboard
  handed to each rail as fact-grounding context. The whole union is evaluated before halting:
  advisory severities log and the run continues, a CRITICAL stops delivery only after every
  applicable rail has been checked.
- **`side-effect` — at the tool-call boundary, disclosed not refused.** `SideEffectGuardrailEngine`
  wraps the skill-script execution engine. The call has already run and is irreversible, so a
  detection is disclosed in the log at its severity and never refused. Rails check what the call
  carried and said — argument strings, stdin, input path strings, a successful script's output — not
  file contents.
- **`typed-object` — after conversion, on the blackboard.** The jakarta validation path cannot
  observe a spec-generated `DynamicType` (POC 32, P5), so `TypedObjectGuardrailChecker` renders the
  run's declared converted outputs off the blackboard and validates them there; input bindings are
  not checked, and checks run on delivered runs only. A CRITICAL halts the run.

A resumed run is checked the same way; a resumed run whose guardrail specification cannot be resolved **fails
closed** rather than delivering its output unchecked.

## What is enforced today

Only the `secrets` concern carries a built-in detection (regex pattern); the `policy`,
`hallucination`, `permissions`, `calculation` and `other` rails pass rather than guess. The declared
`pattern`, `expression`, `prompt` and `severity` are carried by the format but their enforcement
wiring is pending — the ladder runs on the severity each rail's built-in detection reports. The
`model-based` (judge) rails are not enforced at all; the runtime logs the skip at each seam. The
model-based cost figures are Constitutional Classifiers literature estimates (23.7% inference
overhead), not platform measurements.

## The example specification

`agent-specs/guardrails` is the ninth flat specification and the only manifest carrying `guardrails:` —
an agent-level deterministic secrets rail on the reply at CRITICAL, a deterministic secrets rail on
the converted `GuardedSummary` at the default WARNING, and a step-level model-based policy
declaration carried with enforcement deferred. Its README carries the authoring rule: declare
`severity` explicitly, because the writer emits `severity: WARNING` through the model's accessor and
the checked-in corpus round-trip gate (`CheckedInAgentSpecsRoundTripTest`) fails on an omitted one.

## Where it came from

POC 32 settled the open decisions (A–L) against the pinned 1.5.6 jars by interface inspection and
decompile — eleven probes, no live runtime experiment; the implementation settled what the probes
could not. The design inquiry and literature review live in `docs/research/08-output-guardrails.md`
(research register, not a wiki source). Builder refinement no longer drops guardrails: every copy
path rebuilds through the full constructors, so declarations survive refinement, prompt rewrite,
output remap and normalization ([[embabel-smith-builder]]).

Full detail: `docs/concepts/output-guardrails.md`. See also [[skill-knowledge-alignment]] — the
runtime-wired sibling check at the same delivered-output site.
