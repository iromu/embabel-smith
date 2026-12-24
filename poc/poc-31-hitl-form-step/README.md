# POC 31 — Can the HITL form step wire onto upstream primitives at all?

Page 05's scope C — full HITL setpoints — is POC-first by ruling (design.md D4): the format
decision for approval gates needs the wiring proven before the ruling, and the scope's center of
gravity is upstream. The question this module answers is the prerequisite itself: can a form
step over a *declared dynamic output type* park a run, survive a restart, and be resumed by a
submission — on Embabel 1.5.5 primitives alone, with zero product code?

**Verdict up front: binds.** Eight tests, all green: the run parks at a form awaitable whose
output type exists only as a declaration (no `Class` anywhere in the leg), the platform
checkpoints the parked run to a persistent snapshot store, a fresh runtime over the same store
restores it with identity intact, and a form submission resumes it to `COMPLETED` with the
tagged-map carrier as the run's output. The serialization leg additionally proves a wall wave 4
inherits: the Jackson fallback cannot restore the awaitable — and cannot restore upstream's own
`FormBindingRequest` either — so the sanctioned `BlackboardEntrySerializer` seam is not optional
even for class-typed forms.

## Hypothesis

The three walls page 06 named for the form step — `WaitFor.formSubmission` takes a `Class<T>`
against the same dynamic-type wall the converted types hit; resumption needs a checkpoint policy
plus a surface round-trip no `modules/` surface carries today; and the platform's form pipeline
is Class-based at every seam — are bridgeable with upstream primitives, because the platform's
park mechanism is type-agnostic and its persistence and serializer seams are sanctioned extension
points.

## How it works

One goal, one action, one dynamic output type — `SetpointApproval`, two value properties, no
Class behind them. The pieces, all in this module:

| Piece | What it is |
|---|---|
| `HitlPocAgent` | The goal/action/agent pair, hand-crafted in the shape `SmithGoalSpec` emits: the output-derived entry binding, the declared `DynamicType` as output, the agent's domainTypes derived from the action. |
| `DynamicFormAwaitable` | A smith `AbstractAwaitable<Form, FormResponse>` over the declared type: renders a control per declared property (SimpleFormGenerator's label and id rules), and on response binds the submission as a `_typeName`-tagged map — the carrier `satisfiesType` accepts for a dynamic type. |
| `ParkAction` | The action a form step compiles to: throws `AwaitableResponseException` with the awaitable — the one catch `ActionRunner` makes type-agnostically. Everything dynamic lives in the awaitable, not the action. |
| `FileAgentProcessSnapshotStore` | A file-backed `AgentProcessSnapshotStore`: one directory per process, one JSON envelope per version, payload base64'd and never inspected — the "persistent store" half of the checkpoint claim. |
| `AwaitableSerializer` | A `BlackboardEntrySerializer` for the awaitable: a plain DTO of the type's declarations, the binding, the form title and the identity; restore rebuilds the form deterministically. |

The IT boots the real platform (`@SpringBootTest`, the starter's auto-wiring collects the store
and serializer beans), runs the goal on GOAP alone — no model call is possible — and then plays
the restart: a fresh `InMemoryAgentProcessRepository` under a freshly assembled
`PersistentAgentProcessRepository` over the same store directory, wired exactly as the platform
wires its own.

## The three legs

**Park.** `runAgentFrom` returns a process in `WAITING` whose `lastResult` is the
`DynamicFormAwaitable` — the action threw, `ActionRunner` caught it type-agnostically, added the
awaitable to the blackboard, and the process parked. The form carries one `TextField` per
declared property plus the submit button. No `Class<T>` was consulted anywhere: the awaitable
built its form from the `DomainType`'s properties directly, which is the bridge over the
Class-based pipeline (`WaitFor.formSubmission`, `FormBindingRequest.outputClass`,
`SimpleFormGenerator` are all Class-typed at the seam).

**Checkpoint and restore.** The parked run's snapshot is on disk under the process's own id
(`WAITING` status, the agent's name, non-empty payload) — written by the platform's own
`PersistentAgentProcessRepository` under the default lifecycle policy, which checkpoints
`WAITING`. A fresh runtime over the same store restores the process: same id, same awaitable id,
same binding name, same declared type — and the submission resumes it. `restored.run()` takes the
process `WAITING → RUNNING → COMPLETED`: the `hasRun` condition was set *before* the checkpoint,
so the restored run does not re-park; the named binding satisfies the goal's data-binding
condition; the carrier map (`_typeName` = `SetpointApproval`, `targetTemperature` = 88.5, `mode` =
cooling) is the run's last result.

**Surface round-trip.** The outbound leg exists in the product today — the emitter renders
`flow:"form"` with a field per binding and a submit button. The inbound leg does not:
`A2uiA2ARequestHandler` starts a new run, never a resume. What this POC proves is the wire-shape
contract that bridges them, as an executable test: the awaitable's form renders one control per
declared property (control id = property name); the flow's submit event context carries each
field's data-model path (`{@path: /form/<binding>}`); resolving those paths against the filled
data model yields exactly the values map the resumed awaitable's `onResponse` consumes, under the
rendered form's id. Wave 4's surface work implements that inbound leg; the mapping is no longer a
guess.

## Findings wave 4 inherits

- **The park catch is type-agnostic.** `ActionRunner` catches any `AwaitableResponseException` and
  adds any `Awaitable` to the blackboard. A form step kind emits onto the hitl layer without
  touching the platform — the D4 ruling's premise holds.
- **The Class wall is real but bridgeable.** Every seam of upstream's form pipeline is
  Class-typed. A smith awaitable built from the declared `DomainType` bypasses the pipeline
  entirely; the submission binds a tagged-map carrier instead of a typed instance.
- **Checkpointing needs exactly one awaitable on an `InMemoryBlackboard`.** The snapshot factory's
  rule for `WAITING`; the restore rebuilds the process from the agent name plus the restored
  blackboard, conditions included.
- **The serialization wall is wider than the dynamic type.** The Jackson fallback records the JVM
  class name; under the platform's mapper it restores neither the custom awaitable nor upstream's
  `FormBindingRequest`. The `blackboardEntrySerializers` seam (bean-collected by the platform's
  own wiring) is therefore required for form steps generally — class-typed or dynamic — not only
  for the dynamic bridge.
- **Resume is two calls.** `set(bindingName, carrier)` satisfies the goal's data-binding
  condition; `addObject(carrier)` makes it the run's output. From Java the second call must be
  `addObject`, not `plusAssign`: the carrier's `Map` type resolves `plusAssign` to the `bindAll`
  overload, which spreads the carrier's entries into individual bindings. (Kotlin's `+=` inside
  `FormBindingRequest.bind` picks the `Any` overload; Java's resolution does not.)
- **The value-class seams wave 4's runtime code will hit:** `IoBinding`'s constructors are
  hyphenated synthetics reached reflectively (the `SmithGoalSpec` pattern); `Semver` is a value
  class with no Java-visible form — `Agent`'s `@JvmOverloads` secondary constructor takes the
  version as a plain `String` and derives domainTypes from the action's.

## What this POC does not prove

- No real a2ui surface renders or submits over HTTP: the round-trip is proven at the data level
  (the wire-shape contract), and the product's outbound `flow:"form"` rendering exists but was
  not exercised here.
- No admin approval queue, no pause/resume admin route — scope C's other legs.
- The file store stands in for a production snapshot store (JDBC); the interface it implements is
  upstream's, so the substitution is storage-only.
- The form is rendered by POC code from the declaration, not by the product's emitter or
  `SimpleFormGenerator` — the declaration-to-controls mapping is this POC's, and wave 4's
  `FormStepSpec` will own it.

## Run it

```
make test-module MODULE=poc/poc-31-hitl-form-step
```

or directly:

```
./mvnw -Ppoc -pl poc/poc-31-hitl-form-step -am verify
```

No model endpoint is consulted: the goal plans on GOAP and the action is hand-crafted.
