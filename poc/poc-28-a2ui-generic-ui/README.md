# POC 28 — Does a generic renderer present an arbitrary pack?

An agent spec declares what a capability computes and nothing about what its result looks
like, so every consumer renders a run as a paragraph. This module falsifies or confirms the
claim that closes that gap: **a deterministic emitter can turn a `TraceRecord` plus a pack's
presentation declaration into A2UI v1.0 wire messages that the *unmodified* official renderer
(`@a2ui/lit` / `@a2ui/web_core` at 0.17.0) presents — with no per-pack interface code and no
per-pack renderer change. The emitter composes those messages as a pure function with no model
call; the run whose trace it renders is a real agent, not a fixture.**

It is the POC leg of the `a2ui-generic-ui` OpenSpec change; the production work in that change
is gated on this verdict rather than on the argument for it.

**Verdict up front: proven — and the live leg runs a real agent.** An unmodified renderer
presents packs it has never seen, through fixed patterns alone. The rendering stays model-free
(the emitter is a pure function), but the follow-up run it renders is no longer a composed
record: a submitted topic runs the `topic-brief` AgentSpec through the product's
`AgentSpecRunService` against a live model endpoint, and that run's real trace renders back into
the page. The offline measurements below stand on fixtures the Java tests write; the live
end-to-end leg (task 1.8) is now run, recorded in the trace, and screenshotted.

## Hypothesis

A pack can state how its goal's result is presented — in the pack, in YAML, with no interface
code — and one generic surface can render any installed pack from that declaration plus the
run's own trace, drawn by an unmodified official renderer. The flows the surface offers cannot
disagree with what a run would accept, because a submission starts a new run carrying what was
submitted rather than resuming anything.

## How it works

```mermaid
sequenceDiagram
    participant B as Browser page<br/>(static/index.html + app.js)
    participant R as Official renderer<br/>@a2ui/lit 0.17.0 (unmodified)
    participant C as ShowcaseController (REST)
    participant E as A2uiEmitter<br/>(pure function)
    participant S as CatalogShowcase<br/>(full Basic Catalog)
    participant T as TraceRecord<br/>(embabel-smith-common)
    participant RS as AgentSpecRunService<br/>(product run service)
    participant L as Model endpoint<br/>Qwen-instruct (live)
    participant P as AgentPlatform<br/>(webmvc starter introspection)
    B ->> C: GET /api/showcase
    C ->> S: messages()
    S -->> C: createSurface + updateComponents + updateDataModel
    C -->> B: wire messages (Jackson 2 → 3 bridge)
    B ->> R: processMessages(messages)
    R -->> B: all 18 Basic Catalog components mounted
    Note over B,R: user types a topic, clicks Submit
    B ->> C: POST /api/action {action, context}
    C ->> E: followUpFrom(action, context)
    E -->> C: FollowUpRun(goal, input) — a NEW run, never a resume
    C ->> RS: run(source, goal, input, planner, tier)
    RS ->> L: the spec's writeBrief step calls the model
    L -->> RS: the generated brief
    RS -->> T: the run's real TraceRecord
    RS -->> C: RunResult(success, output, trace)
    C ->> E: emit(trace, detail presentation, goal output)
    E -->> C: the follow-up run's wire messages
    C -->> B: replace the surface with that run's result
    B ->> P: GET /api/v1/platform-info
    P -->> B: agentCount, models, …
```

- **`A2uiEmitter`** — the claim, in one class. A pure function of the trace record, the
  presentation declaration and the goal output that composes A2UI v1.0 wire messages. No model
  call, no pack-specific branch: the flow name selects one of the fixed patterns (`detail`,
  `list`, `form`), and the pack's data enters only through the data model, never through the
  component graph. Its only Java dependency is `embabel-smith-common`. A run that did not succeed
  renders its reason — the block or failure message the trace carries — instead of an empty
  surface.
- **`CatalogShowcase`** — one surface exercising every component of the Basic Catalog: Text,
  Image, Icon, Video, AudioPlayer, Row, Column, List, Card, Tabs, Modal, Divider, Button,
  TextField, CheckBox, ChoicePicker, Slider and DateTimeInput — composed by the same
  deterministic, model-free path. It also carries the interactive leg: a topic field and a
  submit button whose event a host turns into a follow-up run.
- **`Presentation`** — the declaration as the POC reads it: one flow name from the fixed set,
  plus the bindings that name the pack-declared types the flow presents. The format itself does
  not carry this yet; the POC hand-writes it beside each trace fixture.
- **`ShowcaseController`** — the two endpoints the page talks to, on top of the platform's own
  introspection controllers the webmvc starter registers: `GET /api/showcase` returns the
  showcase's wire messages, and `POST /api/action` resolves a dispatched action into the follow-up
  run it starts and executes it for real — the `topic-brief` AgentSpec through the product's
  `AgentSpecRunService` against the configured model endpoint — then emits that run's real trace.
  The emitter composes Jackson 2 nodes (embabel-smith-common's line) while Spring Boot 4
  renders responses with Jackson 3, so the controller bridges via `convertValue(..., Object.class)`
  at the boundary.
- **`ShowcaseApplication`** — boots the surface offline by default: the inert custom OpenAI
  endpoint in `application.yml` means `ModelProvider` loads one well-formed-but-dead model and
  the platform answers `/api/v1/platform-info` without contacting anything. Point
  `OPENAI_CUSTOM_BASE_URL` / `_API_KEY` / `_MODELS` and `EMBABEL_MODELS_DEFAULT_LLM` at a live
  OpenAI-compatible endpoint and `POST /api/action` runs the topic-brief spec against it — the
  default LLM must name one of the registered models or the platform will not boot.

### What the tests pin

33 Java tests and 17 headless-renderer tests run offline; a 34th Java test, `ShowcaseLiveRunIT`, is gated behind the `live` group and a model endpoint:

- **`EmitterSpikeTest`** — the array carries the three server messages in order, the graph is
  root-connected with unique ids, and an unknown flow is refused rather than rendered.
- **`GenericPathTest`** — two real packs from `agent-specs/` (`explainer`, `arithmetic`) render
  through one code path; the component graph is a function of the flow, not of the pack, and
  the wire messages carry no pack provenance. The absence check has a control: injecting the
  pack's identity into a rendering trips the same check, so the check can fail.
- **`FlowPatternsTest`** — `list` binds one template to the goal-output array and refuses a
  non-array output; `form` renders a field per binding with a local required check and a submit
  button dispatching an event carrying the field values.
- **`RefusalStatesTest`** — a tier block and a lifecycle block each render their reason rather
  than an empty surface, using the exact strings a recorded blocked run leaves in the trace.
- **`FollowUpRunTest` / `FollowUpRenderingTest`** — a submission resolves to a new run carrying
  the submitted value as input; any other action resolves to nothing.
- **`CatalogShowcaseTest`** — all 18 component types are present, the surface carries the right
  catalog id, the submit button dispatches the right event, the data model seeds every bound
  path, and the modal trigger is a Text (a Button would require an action).
- **`ShowcaseApplicationIT`** — the whole Spring Boot stack boots offline against a fake run
  service and the three endpoints answer; the follow-up endpoint renders the fake run's trace, so
  the controller emits whatever the run service returns.
- **`ShowcaseLiveRunIT`** — gated behind the `live` group and `OPENAI_CUSTOM_BASE_URL`: POSTs a
  topic to the running app and asserts the response is a real run — the goal, the submitted input,
  `writeBrief completed`, and a non-blank model-generated brief, with no error.
- **Headless renderer tests** (`frontend/test/`) — the jsdom harness mounts each emitted
  fixture through the pinned renderer and asserts real components appear; the interactive test
  types a topic, clicks Submit, and proves the action carries the typed value with **zero**
  requests leaving the page (with a control proving the network spy counts a request when one is
  made).

## How to run

```bash
# The offline suite — 33 Java + 17 frontend tests, no endpoint
./mvnw -Ppoc -pl poc/poc-28-a2ui-generic-ui test

# The interactive web surface (Spring Boot, port 18028 by default). Offline by default; point the
# OPENAI_CUSTOM_* and EMBABEL_MODELS_DEFAULT_LLM variables at a live endpoint to run the real agent
./mvnw -Ppoc -pl poc/poc-28-a2ui-generic-ui spring-boot:run

# The live end-to-end leg — runs the topic-brief spec against a real endpoint and asserts the real
# run renders (the live profile is the opt-in; the endpoint variables decide it can run)
./mvnw -Ppoc -Plive -pl poc/poc-28-a2ui-generic-ui verify -Dit.test=ShowcaseLiveRunIT

# Or without Spring Boot: the static page plus stub endpoints that mirror the controller
cd poc/poc-28-a2ui-generic-ui/frontend && npm run serve   # http://127.0.0.1:4173/

# Live screenshots of every emitted fixture through the real renderer
cd poc/poc-28-a2ui-generic-ui/frontend && node scripts/shoot.mjs
```

The Maven build bundles the pinned renderer into `src/main/resources/static/` at
`generate-resources`, so a clean single-module build ships the assets on that one pass. The
`npm run serve` dev server reads the showcase fixture the Maven build writes
(`target/a2ui/showcase.json`), so run the Maven build first.

## Conclusion

**Claim tested: does a generic renderer present an arbitrary pack? Verdict: proven — and the
live end-to-end leg now runs a real agent.**

The three questions the change asks this POC to answer:

1. **Whether an unmodified renderer presents a pack it has never seen.** Yes. Two real packs
   from `agent-specs/` render through one code path with zero per-pack branch — the component
   graph is identical where the packs differ only in data, and the wire messages carry no pack
   provenance (an absence check with a control that trips when provenance leaks). The full Basic
   Catalog — all 18 components — mounts through the pinned `@a2ui/lit` 0.17.0 with no renderer
   change, verified both headlessly and by eye in `frontend/shots/showcase.png`.
2. **Whether fixed patterns are enough, or the layout needs a model.** Enough, for the shapes
   this protocol shows. Three fixed patterns (`detail`, `list`, `form`) plus bound follow-up
   actions cover a successful run, a list of results, a refusal that states its reason, and a
   submission that starts a new run. No pattern needed a model to lay out; the emitter is a pure
   function, so rendering adds no model call even though the run it renders is a real agent. The design named five patterns
   (`compare`, `timeline` among them); this POC exercised three and dropped none for being
   insufficient — the question of whether the other two earn a place stays open until a pack
   needs them.
3. **What the interactive leg cost in calls.** The form itself costs zero — the required-field
   check runs in the renderer with no request leaving the page (proven with a network spy and a
   control that counts a deliberate request), and the submission is dispatched as an action
   carrying the resolved value. What the submission costs is now a real run: the action starts the
   `topic-brief` spec, whose `writeBrief` step makes one LLM call to the configured model, and
   that run's real trace renders back. Rendering stays model-free; the run is what costs.

**Honest limits.**

- **The live leg records duration, not token cost.** Task 1.8 is run: a submitted topic executes
  the `topic-brief` spec against a live Qwen-instruct endpoint and the run's real trace renders in
  the surface (`frontend/shots/live-run.png`). The trace records the run and its step durations
  (`writeBrief` took ~10.9s; the whole submission ~19.5s), but `TraceRecord` does not capture
  token-level cost, so the run's token spend is not recorded here.
- **The declaration is hand-written, not yet in the format.** `Presentation` is composed beside
  each trace fixture; putting it in the pack format (the validator, the writer, the schema page)
  is group 2 of the change, gated on this verdict.
- **The pattern set is exercised, not exhausted.** Three of the design's five patterns are proven
  sufficient for the shapes shown; `compare` and `timeline` are neither proven nor dropped.

See [`docs/research/04-poc-run-results.md`](../../docs/research/04-poc-run-results.md) for the
suite's read against the theory, and the `a2ui-generic-ui` OpenSpec change for the production plan
this verdict gates.
