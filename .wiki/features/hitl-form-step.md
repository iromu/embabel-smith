---
title: "The HITL form step (POC 31)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "poc/poc-31-hitl-form-step/README.md"
  - "poc/poc-31-hitl-form-step/pom.xml"
  - "poc/poc-31-hitl-form-step/src/main/java/org/iromu/embabel/smith/poc/hitl/HitlPocAgent.java"
  - "poc/poc-31-hitl-form-step/src/main/java/org/iromu/embabel/smith/poc/hitl/DynamicFormAwaitable.java"
  - "poc/poc-31-hitl-form-step/src/main/java/org/iromu/embabel/smith/poc/hitl/ParkAction.java"
  - "poc/poc-31-hitl-form-step/src/main/java/org/iromu/embabel/smith/poc/hitl/FileAgentProcessSnapshotStore.java"
  - "poc/poc-31-hitl-form-step/src/main/java/org/iromu/embabel/smith/poc/hitl/AwaitableSerializer.java"
  - "poc/poc-31-hitl-form-step/src/test/java/org/iromu/embabel/smith/poc/hitl/HitlFormStepIT.java"
  - "poc/poc-31-hitl-form-step/src/test/java/org/iromu/embabel/smith/poc/hitl/FormFlowRoundTripTest.java"
updated_at: "2026-12-25"
---

# The HITL form step (POC 31)

`poc/poc-31-hitl-form-step` answers the prerequisite the SCADA exploration's scope C ruled POC-first
(`docs/research/05-scada-panel-exploration.md`; the format decision for approval gates needs the
wiring proven before the ruling): **can a form step over a declared dynamic output type park a run,
survive a restart, and be resumed by a submission — on Embabel primitives alone, with zero product
code?** Verdict up front: **binds.** Eight tests, all green, no model call possible (the goal runs
on GOAP alone).

## The three legs it proves

**Park.** One goal, one action, one dynamic output type (`SetpointApproval`, two value properties, no
`Class` anywhere in the leg). `ParkAction` throws `AwaitableResponseException` carrying a smith
`DynamicFormAwaitable` built from the declared `DomainType` — the one catch `ActionRunner` makes
type-agnostically — and the process parks in `WAITING`. The Class wall is real (upstream's
`WaitFor.formSubmission`, `FormBindingRequest.outputClass` and `SimpleFormGenerator` are all
Class-typed at the seam) but bridgeable: the awaitable renders one control per declared property and
binds the submission as a `_typeName`-tagged map, the carrier `satisfiesType` accepts for a dynamic
type.

**Checkpoint and restore.** The platform's own `PersistentAgentProcessRepository` checkpoints the
parked run under a file-backed `AgentProcessSnapshotStore` (one JSON envelope per version, payload
base64'd and never inspected); a fresh runtime over the same store restores it with identity intact,
and a submission resumes it `WAITING → RUNNING → COMPLETED`. The serialization leg proves a wall the
product inherits: the Jackson fallback restores neither the custom awaitable nor upstream's own
`FormBindingRequest`, so the sanctioned `BlackboardEntrySerializer` seam is not optional even for
class-typed forms.

**Surface round-trip.** The outbound leg exists in the product today ([[a2ui-surface]] renders
`flow:"form"`); the inbound does not — the A2A handler starts a new run, never a resume. The POC
proves the wire-shape contract that bridges them as an executable test: the submit event's data-model
paths resolve against the filled form to exactly the values map the resumed awaitable consumes.

## What it does not prove

No real surface renders or submits over HTTP (the round-trip is proven at the data level), no admin
approval queue or pause/resume route, the file store stands in for a production JDBC snapshot store,
and the form is rendered by POC code, not the product's emitter. Findings wave 4 inherits are listed
in the module README — among them the `addObject`-not-`plusAssign` resolution trap and the
value-class seams (`IoBinding`'s reflective synthetics, `Semver`'s missing Java-visible form). Run
book: `./mvnw -Ppoc -pl poc/poc-31-hitl-form-step verify`.

See [[admin-surface]], [[a2ui-surface]], [[agent-spec-format]] (the format now carries `formSteps`)
and [[what-the-pocs-prove]].
