# Builder

`modules/builder/builder-common` turns a natural-language description into a deployable capability,
and `modules/builder/builder-cli` is the CLI surface over it — the launcher, the picocli commands
and the native binary. The output is a *target*: an `agent-spec` or an Agent `skill`.

`core/BuilderAgent` is a code-backed `@Agent` whose actions have typed pre- and postconditions. The
actions are code-backed rather than LLM-backed because downstream steps depend on the typed
`ValidationResult` contract. `core/BuilderService.build()` invokes them in the sequence the GOAP
planner would choose, so pipeline order is deterministic by construction rather than planned at run
time; the emitted prompts are model-generated.

## Pipeline

```mermaid
graph LR
    desc("natural-language\ndescription")
    tech("--technique\nsingle-shot | embabel")
    flow("--flow\njava | spec | agentic | harness")

    subgraph ingest["document ingestion — pre-stages"]
        docs("documents\n.md / folder / clone")
        load("load\nBusinessProcessDiscovery")
        assemble("assemble\nBlueprintLoader")
        extract("extract\nProcessExtractor")
        docs --> load --> assemble --> extract
    end

    extract -.->|description| desc
    desc --> s1
    tech --> s1
    flow --> s1

    s1("1 generate\nBuilderAgent drafts the spec")
    s2("2 validate\ndeterministic validator")
    s3("3 write\nspec lands on disk")
    s4("4 evaluate\ndeploy and run")
    s5("5 inspect\nskill writing guidelines")
    s6("6 security scan\nstatic scan")
    s7("7 lifecycle stamp\nhash + baseline + state")
    s8("8 publish\nrecommended candidate only")

    s1 --> s2 --> s3 --> s4 --> s5 --> s6 --> s7 --> s8

    b2("invalid draft — nothing written")
    s2 -.-> b2
    b4("unachieved goal — eval fails")
    s4 -.-> b4
    b5("blocking findings — redraft, max 2")
    s5 -.-> b5
    b6("CRITICAL blocks publication")
    s6 -.-> b6

    src("spec source\nfile:/git:")
    s8 --> src

    classDef input fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef ingestS fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef failure fill:#3d161c,stroke:#ff5d73,color:#e8edf6
    classDef source fill:#0b3221,stroke:#2fd08a,color:#e8edf6
    class desc,tech,flow input
    class docs,load,assemble,extract ingestS
    class s1,s2,s3,s4,s5,s6,s7,s8 step
    class b2,b4,b5,b6 failure
    class src source
```

| # | Stage | Rule |
| --- | --- | --- |
| 1 | generate | `core/BuilderAgent` generates a draft from the description, or from the corpus a `--docs` build assembles. |
| 2 | validate | Validate before write is mandatory: the deterministic `AgentSpecValidator` must pass the draft. An invalid draft returns a blocked result and nothing is written. |
| 3 | write | The order is validate → write → evaluate, then publish. The throwaway-platform deploy comes later, as the eval. |
| 4 | evaluate | The eval invoker runs the spec's own goal: it deploys the spec and `runAgentFrom`s the goal that spec declares. |
| 5 | inspect | The skill `inspect` gate runs the skill writing guidelines before any eval call is paid for. |
| 6 | security scan | `security/AgentSpecSecurityScanner` is the install-time static scan proven in POC 21. A `CRITICAL` finding blocks publication; `WARN` findings force review without blocking. |
| 7 | lifecycle stamp | `lifecycle/LifecycleStamper` writes a `lifecycle.yml` sidecar carrying content hash, baseline pass-rate, state `incubating`. |
| 8 | publish | A build stores both candidates and publishes only the recommended one, through the source grammar owned by [spec sources](../reference/spec-sources.md). |

An unachieved goal yields no output and fails the eval task, so the refinement loop acts rather than
the build aborting. The pass-rate that clears the gate becomes the spec's recorded **baseline**, which
[the improvement loop](self-improvement-loop.md) compares future behaviour against.

## Ingestion: documents as build input

A document set is a build input. `blueprint/` holds the stages that turn documents into the
description a build consumes, and each is callable on its own:

| Stage | Class | Bound |
| --- | --- | --- |
| load | `blueprint/BusinessProcessDiscovery` | 300K of `.md`/`.markdown`, from a folder or a `git clone --depth 1` bounded to 180 s |
| assemble | `blueprint/BlueprintLoader` | 200K corpus, every document labelled with its path relative to the root |
| extract | `blueprint/ProcessExtractor` | the `business_process_discovery` prompt through `SpecPromptCaller`; the answer is plain text, not a spec to parse |
| corpus | `blueprint/CodebaseCorpus` | 200K read from a repository's source *and* documents, the documents capped at half of it so a heavily documented project cannot crowd its own code out |
| archive | `blueprint/ZipArchive` | a repository archive extracted to a temp directory, with the wrapper directory the forge adds lifted so the labels stay the repository's own; an entry named to write outside the extraction directory is refused |
| blueprint | `blueprint/BlueprintGenerator` | fetch → corpus → extract → split, writing the seven deliverables and an index stating how much of the repository the model did not see |

- These are pre-stages, not pipeline stages: each ends in a `String`, so
  `BuilderService.build(String, PublishTarget, BuildOptions)` keeps its signature and the gate
  pipeline is untouched. An ingestion step has no gate to belong to.
- The two caps are different values: 300K is the corpus the workspace *presents*, 200K is the corpus a
  generation *runs from*.
- The repository clone runs with `GitPublisher`'s non-interactive posture
  (`GIT_TERMINAL_PROMPT=0`, `core.askpass=false`), so a private repository fails rather than waits for
  credentials on a terminal nobody is reading.
- `blueprint/ProcessExtractor` is the repository-to-blueprint step.
  `prompts/business_process_discovery.jinja` asks the model to "Analyse the entire codebase" and its
  exclusion list names classes, functions, modules and files, so running it over a blueprint
  re-summarises business prose into less detailed business prose and charges a full-context call for
  it. `examples/blueprints/TradingAgents/` — hand-written business documentation — already *is* that
  prompt's output.

## Generation technique

Two techniques, selectable, both feeding the same downstream pipeline:

| Technique | Default | Notes |
| --- | --- | --- |
| `single-shot` | **yes** | one model call; the prompt instructs it to declare every non-framework type in `types/` |
| `embabel` | no | Embabel's natural-language compiler |

- Single-shot is the default. POC 24's matrix scored the Embabel compiler at 0/6 valid specs against
  4/6 for single-shot on the same live inputs; the stable finding is `embabel` at 0/N across every run,
  while single-shot's own count moved between re-runs of the same matrix. Numbers and caveats:
  [POC run results](../research/04-poc-run-results.md).
- The technique seam returns the builder's own `CompiledDraft` (spec name + `AgentSpec` + issues), not
  an Embabel type. No `AgentCompilationResult` crosses the seam, so both techniques have one shape.
  The record preserves the issue channel, where an ambiguous description blocks at `build` with the
  draft retained.
- An unrecognized technique is refused at the CLI with a usage error. The studio falls back to
  single-shot rather than failing the request.

### Upstream limit: `embabel` cannot publish a multi-step spec

Embabel's NL compiler reports a type as *intermediate* only when **no step outputs it**, so for a
normal multi-step agent `getIntermediateTypes()` comes back empty. Every step and goal
`outputTypeName` then reaches `AgentSpecValidator` undeclared and the build blocks with one
`DANGLING_TYPE_REF` per reference. For a three-step agent the compiler logs `3 actions, 0 intermediate
types`, followed by seven dangling references.

- This is upstream compiler behaviour, not a builder bug, so retrying or prompt work on the embabel
  path cannot fix it.
- Synthesizing a `DynamicTypeDef` per undeclared output would let the build publish, but `types/` would
  carry bare names with no property definitions — a weaker spec, not a correct one. Deferred, not
  declined: the technique is verified at the generation seam only. Carried as open in the backlog.
- Dangling types are the dominant cause of the POC 24 failures, not the only one; that README also
  attributes failures to cross-agent type-name mismatches, an invented entry type and void goals.

## Who issues the generation call: `--flow`

`--flow` decides *who* asks; `--technique` decides *how* a description becomes a spec. It is a CLI flag
with one branch in `cli/BuildCommand.generators()` and nothing behind it: no `embabel-smith.builder.flow`
property, no field in `BuildOptions`.

| Flow | Default | Generation call | Who runs the deterministic checks |
| --- | --- | --- | --- |
| `java` | **yes** | the Java stages call the generator | the numbered Java stages of `BuilderService` |
| `spec` | no | `specs/builder-spec-one-shot`, one step, `validate` declared | the same Java stages; the step *may* also call the validator |
| `agentic` | no | `specs/builder-agentic-blueprint`, two steps, reading through tools | the same Java stages, **plus** the driver itself, between model calls |
| `harness` | no | `specs/builder-harness`, three steps, deciding what to read next | the same Java stages, **plus** the driver itself, between model calls |

- `--flow java` is what every build did before the flag existed and what a build does now.
- What attributes a run to a flow is its own output: the CLI stamps the flow on the `BuildResult`
  (`withFlow`, one call site) and `report()` prints a `flow:` line, so a run is read from what it
  printed. A build driven outside the CLI — the studio's `/api/build` included — stamps nothing.
- Nothing falls back: a flow that fails names the stage that stopped it.
- Asking a spec flow for `--technique embabel` is refused before any model call, for all three spec
  flows — each spec restates the single-shot prompt, and there is no spec for the NL compiler.
- Spec flows address classpath resources under
  `modules/builder/builder-common/src/main/resources/specs/` through `core/BuilderAgentSpecPaths` (`ROOT` =
  `specs`) over `spec-format`'s `SpecFolders.classpath`, which returns the class directory when
  classes are exploded and a temporary copy when they sit inside a jar, so the directory a build
  starts in decides nothing about whether its spec loads. What the native binary does with them is
  open in the backlog.
- None of the spec flows is the default because it lost on measurement: against the same three inputs
  `spec` built one of three where `java` built two of three.

### Tool surface

`--flow agentic` is the route where the builder's own capabilities are tools. Its first step surveys
the documents and the library; its second drafts the spec. `harness` shares the surface, so everything
here applies to both. The reachable set is a closed list:

| Role | Tools | Reads | Never |
| --- | --- | --- | --- |
| `validate` | `validateSpec` | the spec text a step is about to return | a verdict — findings only |
| `blueprint` | `list_docs`, `read_doc`, `assemble_corpus` | the documents `--docs` opened, `.md`/`.markdown` only | any path outside those roots, or a directory of its own choosing |
| `library` | `list_specs`, `rank_specs` | the `folder:` library the build publishes to | a `git:` source — resolving one spawns git and writes a cache |
| `security` | `scan_spec` | the spec text, statically | `recommendedTier()`, which is suppressed in the tool |
| `traces` | `trace_window`, `detect_regressions` | the trace store the driver wired, if any | a path to `~/.embabel-smith/traces` it invented — with no store it says so |
| `process` | `validateProcess` | the process document a step is about to return | a directory to guess at |

- **The driver, not the model, chooses what is read.** `tools/ToolSurface` holds the roots the command
  line was given, and a document name outside them is refused. The failure it replaces is a measured
  one: a build spent 116 `validateSpec` calls guessing directories, 92 of 93 results the same
  `LAYOUT_MISSING_MANIFEST`.
- **Every result is capped** with an explicit truncation marker (`tools/ToolOutput`, 20,000
  characters); a capped `read_doc` names the offset to ask for next rather than ending the document.
- **An identical repeat of a call is answered from the first one** (`ToolSurface#remembered`, keyed on
  tool plus arguments, cleared by `startRun()` when either file-opening flow begins a build). Every
  tool body routes through it, the three checks as much as the reads — the repeats the measured runs
  counted were validator calls: 6 on one blueprint, 19 on another that never produced an answer. Where
  a driver does not clear the memo it is still safe because the services behind those tools are pure
  functions of their argument; the file reads are the ones that need the per-build clear, which is why
  the driver that opens files calls `startRun()`.
- Excluded is a rule, not an omission: everything refused is a verdict (`GateChain`, the lifecycle
  checks, `check_tier`), a write (publish, file edit), a model call (`Refiner`, eval execution, and the
  three scoring prompts `grade_eval` / `agent_baseline` / `agent_with_skill`, which stay classpath
  resources under `skill/ScorerPromptBoundaryTest`), or the referee. Everything adopted is read-only,
  deterministic and free. A shell, filesystem-write, web, MCP, subagent or model-writable-memory tool
  would turn a blueprint document into a remote-code-execution path, and the builder's own tier check
  would not stop it.
- `todo_write` is refused beyond at most a read-only view of `ApprovalQueue#pending` and
  `InFlightSet#inFlight`: a model-writable queue lets an agent clear its own approvals, and candidates
  hold for approval by default ([self-improvement loop](self-improvement-loop.md)).
- `agent` is refused: the spec format has no delegation primitive, and POC 27's referee is a separate
  JVM precisely so a candidate cannot generate the code that grades it.
- `memory` is refused: the product's memory already exists — specs, `lifecycle.yml` and traces, all
  written by deterministic Java — so a model-writable memory file would be a mutable surface with no
  validator and no gate.
- `web_fetch`/`web_search` are refused: the bounded fetch (shallow clone, 180 s, non-interactive) stays
  a driver stage, no search backend exists under `modules/`, and neither role resolves to anything.
- The resolved set on a booted context: `availableToolGroups()` returns exactly `validate`,
  `blueprint`, `library`, `security`, `traces`, `process` and `math` — the last registered by Embabel's
  own autoconfigure. `web`, `maps`, `github`, `browser_automation`, `shell`, `file`, `search`, `agent`
  and `osx` resolve to nothing. `embabel-agent-api-1.5.5.jar` carries the same 62 tool classes on this
  module's compile classpath — the bump added none — including `tools/file/` and `tools/process/`, and
  none is reachable, because nothing here publishes them as a group: classpath presence is not reach.
- Whether a model then *calls* one of these tools is a different question, belonging to the hand-run
  scripts; a registry assertion is not evidence about model behaviour.

### Forcing

`eval/AgenticAgentSpecGenerator` runs the validator and the scanner on each draft itself and, where
they report findings, re-invokes the same spec with those findings appended to the same request —
bounded at two re-invocations, after which the draft goes on to the existing gates with what still
failed recorded as its issues. The step's own tool call is kept because self-correcting inside one call
is cheaper than a whole re-invocation. The forcing lives in Java because an invitation was not enough:
a measured run offered the drafting step `validateSpec` and the step declined it, and eval then found
sixteen dangling type references.

That deploy also refuses a declared role the platform cannot resolve, which closes the blind spot
`AgentSpecValidator` leaves open: it inspects no `toolGroups`, so a misspelled group deploys verbatim
and reaches nothing at prompt time while `TrustTierPolicy` reads the name as a declaration and moves
the tier as though it meant something. The check sits in the agentic deployer rather than in
`eval/AgentSpecInvokerFactory`, which is also the eval and improvement path. The harness flow inherits
both the forcing loop and the refusal because its generator extends that one, so declaring a role the
context does not resolve refuses the build before anything deploys or spends.

### Harness

`--flow harness` differs from `agentic` in one respect: who decides what gets read.
`specs/builder-harness` is three steps — `surveyDocumentRoots` (declares `blueprint`, `library`),
`planWhatToReadNext` (`blueprint`) and `draftAgentSpecFromRoots` (`blueprint`, `validate`, `security`) —
each with an output type the spec declares itself (`DocumentInventory`, `ReadingPlan`, `AgentSpecJson`).

- On the agentic route the driver calls `assemble_corpus` once and every step sees the same blob. Here a
  step calls `list_docs` for what exists, `read_doc` for the one it wants (with the offset a capped
  answer names), and the plan step decides what the drafting step should still go and read.
- The roots stay the driver's: the command line opens them and a step naming a path outside them is
  refused, with an inside-the-roots read as the control case (`tools/HarnessDocumentCursorTest`).
- The four names its steps declare are the whole of its capability; `list_docs` and `read_doc` are the
  `blueprint` group's own tools rather than a separate file surface, and no builder registration hands a
  step a write, a shell or a network call. The flow buys a deciding act, not a wider one.
- `eval/HarnessAgentSpecGenerator extends eval/AgenticAgentSpecGenerator`, differing only in which spec
  it deploys and the label on its failure messages, so the forcing ceiling, the identical-call memo and
  the per-build window clearing are one implementation.
- The corpus handover did not move: `BuildCommand.resolveDescription()` still assembles it for a
  `--docs` build under this flow, because `newService` wires `SingleShotMultiAgentSpecGenerator`
  unconditionally and the multi-agent candidate consumes the assembled text. The spec's prompts tell the
  steps to work the roots through the tools and treat the inline text as a capped first reading. Cutting
  the handover is a dual-candidate change with its own cost, open in the backlog.
- The flow is visible in a build's gate list: on a draft whose validation fails, the java flow logs
  `[generate, validate]` and the harness flow `[generate]`, because its validator ran inside generation
  and the defect arrived with the draft. Both stop at the same `build` stage and neither writes anything.

### Spec steps

Six specs ship under `modules/builder/builder-common/src/main/resources/specs/` and three are wired:
`builder-spec-one-shot` (1 step, `--flow spec`), `builder-agentic-blueprint` (2 steps, `--flow agentic`)
and `builder-harness` (3 steps, `--flow harness`). `builder-single-spec` (5 steps),
`builder-process-composition` (4) and `builder-skill-from-process` (3) are read by tests and by POC 27
alone.

- Four of the six name a role: `builder-spec-one-shot` and `builder-single-spec/steps/assembleAgentSpec.yml`
  declare `toolGroups: [validate]`; the agentic spec's two steps and the harness spec's three declare
  `blueprint`, `library`, `validate` and `security` between them — all inside the seven roles a booted
  context resolves, which is what makes the deploy-time refusal reachable rather than theoretical. How
  far a step can reach is therefore partly a spec declaration. The deterministic stages are unchanged by
  it.
- `src/main/resources/prompts` holds the scorer an improvement loop must not edit; `specs/` holds the
  surface it may. `skill/ScorerPromptBoundaryTest` guards that boundary by content. What a spec
  candidate may touch is in [the improvement loop](self-improvement-loop.md).
- A spec step holds a *cognitive* stage and nothing else, which is a format constraint: a step needs a
  prompt, and a step with no prompt is invalid (`PROMPT_MISSING`), so a deterministic check can enter a
  spec only as a tool the step is offered. That is why the deterministic half of the agentic route
  stayed in Java.
- A step that declares an input its prompt never interpolates is refused
  (`PROMPT_IGNORES_DECLARED_INPUT`) — a prompt is a literal template, and an input it never names is
  never sent to the model. See [spec format](../reference/spec-format.md) §Validation.

## Evaluation and refinement

`eval/RefinementLoop` rewrites **the terminal action's prompt** — the one producing the goal output —
from the failures, one prompt per round, up to a bound. A wrong prompt on a mid-pipeline step is never
rewritten, so a spec can reach the bound without the failing step ever being touched.

| Setting | Default |
| --- | --- |
| score gate | `1.0` (`BuildOptions.DEFAULT_SCORE_GATE`) |
| refinement rounds | `3` (`--max-refine`) |

Below the gate after the bound, the build reports and stops; nothing is published. The invoker deploys
the spec and `runAgentFrom`s the goal it declares — the runtime's path — rather than invoking
`AgentInvocation.create(platform, BackgroundMessage.class)`, which matched only specs whose goal output
`BackgroundMessage`, because the generation prompt asks the model for the *deliverable* type.

## Security scan and lifecycle

- The scan's scale is `INFO` / `WARN` / `CRITICAL`; there is no `HIGH`.
- It audits only what the spec *declares*, as any non-LLM pattern matcher does: a novel rephrasing
  outside its pattern set can slip through, and a capability smuggled through a bundled script is
  beyond a static YAML scan.
- `lifecycle.yml` is a sidecar rather than a manifest field because the manifest is format-owned by
  `spec-format` and shared with the frozen POCs; the sidecar carries the lifecycle contract without
  touching the format. Lifecycle state and trust tiers: [trust and lifecycle](trust-and-lifecycle.md).
- The spec name is a deterministic slug of the **whole** description — lowercased, non-alphanumerics
  collapsed to hyphens, trimmed to 40 characters, falling back to `built-spec`. No noun-phrase
  extraction is involved, so builds are reproducible but the name tracks the description's opening.

## Build targets

`--target` selects the *published* artifact, and there are exactly two values: `agent-spec` and `skill`.
`core/BuildTarget` declares nothing else, so `--target process` is a usage error. The gate differs per
target, which is why they are parallel services rather than an overloaded `build`.

Every `agent-spec` build also generates and scores a multi-agent specification candidate, whatever the caller asked
for — a second set of model calls per build, not surfaced in `--help`.

A built result carries the unit it stands behind: `BuildResult` holds `builtSpec` or
`builtMultiAgentSpec` — exactly one, the recommended candidate — so a caller can show or store what was
built without reading the scratch directory the spec was written to.

### `agent-spec` (default)

The pipeline above, publishing through the grammar in [spec sources](../reference/spec-sources.md).

### `skill`

Generates a portable Agent Skill (`SKILL.md` plus `evals.json`), gated by a **with-skill versus
no-skill eval lift** rather than an absolute score. `SkillMdValidator` enforces the frontmatter
constraints: name 1–64 lowercase alphanumeric-or-hyphen, description ≤ 1024.

- Inspection runs after the frontmatter check and *before* the model drafts the `evals.json` suite.
  `skill/SkillInspector` writes the draft to `SKILL.md` in a temp folder named after the skill and runs
  `skill-evaluator`'s `Tier1Runner` over it.
- Six checks block the build — `schema`, `version`, `quality`, `unicode`, `lint` and `license`. `pii`
  runs but never blocks: it is advisory by check name, not by severity, so a stricter PII heuristic
  cannot quietly gain blocking authority.
- Blocking findings go back to the model as a redraft request, at most `--max-inspect` times (default
  `BuildOptions.DEFAULT_MAX_INSPECT = 2`, so at most three drafts); a draft that still fails is refused
  at stage `inspect` and nothing is published.
- Inspection makes no model call, so a draft under the quality floor — 70 by default,
  `Constants.QUALITY_DEFAULT_MIN_SCORE`, failed through the validator's gate rather than through a
  finding — is refused before the benchmark spends four calls per scenario measuring it.
- Exceeding the 500-line body ceiling is not a refusal: `line_count` reports MEDIUM, which the gate
  treats as advisory, so a long draft is commented on and still published. Advisory findings are the
  MEDIUM and LOW nudges, and they are reported, never fed back — a redraft per nudge buys padding.
- Both knobs are read only by the skill gate: `--max-inspect`, `--min-lift` and `--max-refine` are
  accepted on an agent-spec build and unused there.
- The lift gate is **strictly greater than** the required minimum. `--min-lift <n>` defaults to
  `BuildOptions.DEFAULT_MIN_LIFT = 0.0` — shipped behaviour is "any lift that beats the baseline" — and
  an inclusive comparison at that default would publish a skill that changed nothing. It is a CLI knob
  only: the studio's `/api/build` pins `rest/BuildController` to `BuildTarget.AGENT_SPEC`, so no studio
  request reaches it and `BuildRequest` has no lift field.
- This is a deliberate departure from the spec path's deterministic gate: a relative lift judged by an
  LLM is a softer instrument, so the per-scenario report is published alongside the verdict to make a
  blocked build inspectable. Both eval arms go through the builder's `Ai`.
- Every drafted scenario must carry an expectation. A scenario with an empty expectation list
  contributes 0/0 to both arms and cannot move the lift, so a suite of them reports `skill lift +0.000`,
  indistinguishable from a genuinely useless skill, and a mixed suite gates silently on the scenarios
  that do measure something. Such a suite is refused at the `eval` stage, naming the offending scenario
  ids, *before* either arm runs — two model calls (the skill, the suite) rather than four more per empty
  scenario. They are refused rather than dropped: dropping is what makes a build gate on a subset nobody
  chose.

**No default skill build does secret scanning, a SkillSpector security scan, or script risk analysis.**
The checks that would — `security`, `secrets`, `code-integrity` — are not requested, because each shells
out to a third-party binary (`skillspector`, `gitleaks`, `bandit`, `semgrep`) whose absence the
evaluator records as an incomplete scan, and an absent binary sets `passed = false`: the build machine's
tool inventory would otherwise decide whether a build succeeds. They stay off even when the tools happen
to be present, so two people running the same command get the same guarantee.

- The default request is the binary-free subset, not `Tier1Runner.DEFAULT_CHECKS`, which adds
  `security`. Seven checks are requested rather than the library's original three (`schema`, `quality`,
  `unicode`), because those seven need no binary at all.
- The binary-backed checks are not enabled with their `incomplete` verdicts tolerated: that spends a
  1200 s-watchdog subprocess per skill build (`spi/SkillspectorSecurityScanner.DEFAULT_TIMEOUT_SECONDS`)
  on a result that cannot affect the verdict.
- `lint` and `license` stay in the lineup although neither can fire on a text-only skill — they cost
  microseconds, they report what they looked at, and one starts failing the day a skill ships a script.
- Every build reaching the gate prints its own limit:
  `not scanned: security, secrets, code-integrity (no secret, security or code-risk scanning; pass
  --full-inspection to request them)` beside `inspect: <n> checks run, quality <score>/100, <n>
  draft(s)`. A build refused earlier, at `generate` or `validate`, prints neither line, because no
  inspection ran.
- `--full-inspection` is the only route to those checks and an explicit human action: it is the one path
  on which the evaluator's install hints reach a terminal, and those hints name third-party release URLs
  (`spi/SkillspectorSecurityScanner.java:96` pins a SkillSpector wheel).
- The opt-in is a picocli flag rather than an environment variable in the evaluator's own idiom: a
  hidden variable that changes what a build checks is the wrong shape for a check whose absence is a
  stated product limit.
- The only security gate remains `security/AgentSpecSecurityScanner`, widened to `evals.json` by
  `builder-skill-gate-integrity` and, since the harness flow landed, over any `scripts/` folder a build
  publishes. Those script checks are the builder's own static ones and run on every skill build, unlike
  the third-party `code-integrity` analysis. The inspection gate looks for none of injection markers,
  secrets or risky code on the default path.
- The scan covers both model-authored documents: `SKILL.md` *and* `evals.json`. Both are written into the
  published folder, so an injection marker sitting in an eval expectation blocks the build at the
  `security` stage and nothing is written. The `lifecycle.yml` sidecar is not scanned — the builder
  generated it from a content hash and a pass rate.

**A skill may carry scripts, and the builder scans them without running them.** `skill/Skill` has an
optional script list, `publish/SkillPublishable` writes it to a `scripts/` folder in the published
directory, and `prompts/generate_skill.jinja` carries the authoring instructions deciding when to emit
one — so the prompt a rewrite may legitimately edit is also the text choosing what code a reader ends up
running.

- Stage 7 calls `security/AgentSpecSecurityScanner.scanSkill(name, texts, scriptsByPath)`, whose script
  half reads the sandbox's promise backwards and refuses a script reaching for the host (`require`,
  `Java.type`), for the network (`fetch`, `XMLHttpRequest`, `WebSocket`) or for a path above the skill's
  own folder (`../`), each under its own CRITICAL code — `SCRIPT_HOST_ACCESS`, `SCRIPT_NETWORK`,
  `SCRIPT_PATH_ESCAPE` — with evidence naming the file, visited in path order so two identical builds
  print the same report. A scriptless skill scans to exactly the report the text-only call produced.
- `skill/SkillFileReferences.missing(skill)` runs just after the scan and blocks at stage `references`,
  naming the path and the consequence. It compares the paths the body claims against the files the
  publisher is about to write — `SKILL.md`, `evals.json`, the `lifecycle.yml` sidecar, the skill's own
  scripts — through Embabel's own `skills.support.InstructionFileReferenceExtractor`, the object the
  reader's loader validates with, so markdown link targets count and paths inside fenced code blocks do
  not: a body that *teaches* a path is not a body that claims one. The refusal matters because the
  reader's alternative is silent — `DefaultDirectorySkillDefinitionLoader` drops the **whole skill** on a
  missing reference, logging where the builder cannot see it.
- Execution is a separate, mostly dormant surface:
  `skill/script/GraalJsSkillScriptExecutionEngine` in the shared `modules/skills/skill-scripts-js` module
  implements Embabel's `SkillScriptExecutionEngine` seam
  with an embedded GraalJS (host access denied, files confined to the skill folder, statement and time
  limits), published as a bean in the builder only under `embabel-smith.builder.skill-scripts.enabled`, **off by default**.
  Its Python sibling `skill/graalpy/GraalPySkillScriptExecutionEngine` (`modules/skills/skill-scripts-py`)
  runs `scripts/*.py` the same way; `embabel-smith.builder.skill-scripts.engine` picks `graaljs` (the
  default) or `graalpy`, one language per builder instance.
- The builder has two callers of that seam. `skill/SkillScriptHost` writes the skill *under build*
  out as an Agent Skill folder, loads it through `Skills` with the engine installed, and
  `skill/EvalRunner` hands it to the with-skill arm — which is why the arms are prompt substitution on an
  ordinary build. `skill/PublishedSkillHost` points Embabel's `withLocalSkills` at the directory
  `publish` wrote — the real folder, not a re-derived copy — installs the engine only when the
  launcher's bean provider offered one, and reports which folders loaded and which the loader refused.
  The runtime assembles its own `Skills` over a spec's skill folders through `core/AgentSpecSkills` and
  `core/AgentSpecReferences`, selecting the engine by `embabel-smith.tools.scripts.engine`
  ([`skill-scripts.md`](../concepts/skill-scripts.md) §Where this is wired).
- `cli/SkillRunCommand` (`embabel-smith skill-run --skill-dir <dir> <request>`) is the route that attaches a
  published script to a model call, so a published script does execute in `modules/`.
- Neither `embabel-smith build` nor `embabel-smith skill-run` takes a flag for the engine — it is a JVM property — and
  `examples/embabel-smith-cli.sh` passes `EMBABEL_SMITH_JAVA_OPTS` ahead of `-cp`, so
  `EMBABEL_SMITH_JAVA_OPTS=-Dembabel-smith.builder.skill-scripts.enabled=true examples/generate-skill.sh X` is the
  documented way to turn it on for an example run. The ambient `JAVA_TOOL_OPTIONS` reaches the builder
  too, and cannot be seen in the script or from `--help`.
- `security/AgentSpecSecurityScanner.scanSkill` reports `T3_PARTNER` for a skill that ships JavaScript
  and `T1_COMMUNITY` for a scriptless one. A skill that publishes code asks its reader to run it, and the
  published tier is the builder's claim about that. It stays a report, not a gate: a tier admits a
  source by the tool-group roles its specs declare, a script declares none, so no loader consults a tier
  about a script, and the spec-side `minimumTier(AgentSpec)` table is untouched.
- This closes the reader's seam for that one route only. The A2A endpoint derives its skill list from a
  spec source — `a2a/SpecSourceSkills`, in the runtime, publishes `io.a2a.spec.AgentSkill` card entries,
  which describe a capability rather than load a folder — and a run served by that endpoint still runs a
  spec without being offered a published skill's tools. On an ordinary build, with the switch off, a
  published script is a file nothing executes.

### Multi-agent specification output — not a target

`common/validation/MultiAgentSpecValidator` checks hand-offs: input-producer coverage, goal uniqueness, and
cycles. `core/MultiAgentSpecRepair` attempts a bounded reorder repair; a cycle that survives it blocks *that
candidate*, named in the report, while the build continues on the single-agent spec. Repair is
reorder-only, never branch restructuring.

- `core/CandidateRecommender` prefers the valid candidate with the higher score; a tie or an invalid spec
  recommends the single-agent spec.
- An unsound multi-agent specification is never stored, because a stored one is something someone could ingest.
- Multi-agent specification evaluation is reimplemented in the builder — the invoker generalized to a multi-agent specification —
  rather than depending on the runtime module.
- A multi-agent specification reaches the skill pipeline through one method and nothing else:
  `skill/SkillBuilderService.buildFromMultiAgentSpec(MultiAgentSpec, …)` walks the specification's member agents and calls
  the ordinary `build(…)` once per stage, handing it a description assembled from that stage's own steps
  — its name, each step's description, the types it consumes and the type it produces — so two distinct
  stages get two distinct briefs. The gates are the existing ones and the seam adds none of its own, so a
  stage of a multi-agent specification is gated as a hand-written description would be.
- The first stage a gate refuses stops the run and *is* the reported result, because a spec with an
  unpublished stage is not a built spec; a spec declaring no stages is blocked at a named `decompose`
  stage rather than publishing nothing silently.
- The seam lives in the builder, so a caller needs the builder and nothing that binds a port or opens a
  database. Its only invocations are in its own offline test: no CLI flag, studio route or
  `embabel-smith skill-run` asks for a spec-to-skill build today. Open in the backlog.

## CLI

```
embabel-smith build ("<description>" | --docs <path>) --out <file:…|git:…>
            [--extract] [--target agent-spec|skill]
            [--technique single-shot|embabel] [--flow java|spec|agentic|harness] [--max-refine <n>]
            [--min-lift <n>] [--max-inspect <n>] [--full-inspection] [--overwrite] [--push]

embabel-smith blueprint (--repo <git-url> | --zip <archive> | --path <dir>) --out <dir>
                [--subdir <directory-in-the-repo>] [--overwrite]
```

Runnable commands: [build a spec](../guides/build-a-spec.md).

- Exactly one of `<description>` and `--docs` is required; naming neither, or naming both, is a usage
  error. `--docs` reads `.md`/`.markdown`/`.txt` only, so what belongs behind it is a repository's
  documentation, never a blueprint.
- `--extract` is a modifier on `--docs`: without it the assembled corpus goes to the build as the
  description; with it the discovery prompt runs first and the build gets the extracted business-process
  description. It is opt-in because extracting costs a model call, doubling the cost of a docs build.
- `embabel-smith blueprint` ends in **documents** rather than a published capability: it reconstructs the
  business process a repository implements and writes the seven discovery deliverables plus an index,
  which is the input `--docs` reads. It shares nothing with the build pipeline — no eval, no refinement,
  no publish — because an artifact a human reads has no gate to belong to. Its one check is completeness:
  an answer that carried four of the seven deliverables writes those four, names the three it missed, and
  exits 1. The stages live in `blueprint/BlueprintGenerator` (fetch → corpus → extract → split, where a
  fetch is a shallow clone or an archive extraction), and `cli/BlueprintCommand` holds no more logic than
  `BuildCommand` does.
- `cli/EmbabelSmithBuilderCommand` is the root (`embabel-smith`); `cli/BuildCommand` is `build`; `cli/BlueprintCommand`
  is `blueprint`. As in the runtime, the CLI wraps `BuilderService` and holds no build logic — what it
  holds is the choice of input and of driver, plus the refusals it makes before anything is spent.
- `--flow spec` does not move the pipeline order either: the spec it runs has a single step, so there is
  nothing there to plan.

## Native binary

`make native` produces `modules/builder/builder-cli/target/embabel-smith`: the same CLI, AOT-processed and compiled
`--no-fallback`, so it starts without a JVM and needs no runtime on the machine.

- `scripts/native.sh` is the same command with a GraalVM JDK (with `native-image`) selected through
  sdkman at the patch `binary.yml` pins as `GRAAL_VERSION` — 25.6.5.1, the line the root pom's
  `graalvm.version` manages the polyglot pair at — falling back to the rolling `25-graalce` with a
  printed note when that candidate is not installed locally, because asking sdkman for a version it
  lacks hangs a build script with no network.
- The wiring is the `native` profile of the module's pom: `spring-boot-maven-plugin:process-aot` at
  `prepare-package`, its output folded into `target/classes`, then `native-image` at `package`. The
  profile is opt-in per shipped module rather than builder-only; the studio and runtime declare the same
  wiring for their own binaries.
- What static analysis cannot see is carried in two directories under
  `src/main/resources/META-INF/native-image/org.iromu.embabel.smith/`. `builder-native-hints/` is hand-written:
  the classpath resources Embabel opens by name (provider model catalogs, the bundled prompts) and the
  `@ConfigurationProperties` types it binds through Kotlin reflection. `builder-traced-hints/` is
  generated, and `scripts/native-hints.sh` regenerates it by running the CLI and the offline suite under
  the GraalVM tracing agent. A binary that dies with `MissingReflectionRegistrationError` names the entry
  to add, so the pair grows by failure rather than by guesswork.
- **A green native CI is not evidence a subcommand works.** `binary.yml`'s smoke step runs the
  binary with **no** subcommand and greps for the usage banner, and the root path never builds a
  subcommand's `ArgSpec`s. Proving the binary means invoking a real subcommand.
- Picocli's `ArgSpec.applyInitialValue` reads *every* `@Option` field of a subcommand whether or not the
  caller passed it, so each option field needs a reflection entry. `BuildCommand.flow` is the case that
  was open: measured on a `-Pnative` build, the binary booted its AOT context in 0.15 s and printed
  `Usage: embabel-smith`, `embabel-smith blueprint
  --help` parsed, and every `embabel-smith build` invocation died naming
  `org.iromu.embabel.smith.builder.cli.BuildCommand.flow`. The entry is the field beside the converter the
  hand-written file already registers —
  `{"type": "org.iromu.embabel.smith.builder.cli.BuildCommand", "fields": [{"name": "flow"}]}`. Proven on a
  rebuilt binary: `embabel-smith build --help` prints the banner with `--flow` listing java, spec and agentic,
  and `embabel-smith build --flow bogus` fails as a *usage* error out of `BuildCommand.FlowConverter` rather
  than a reflection error. `harness` needs
  no entry of its own — it is a value of the same enum, reached by `BuildFlow.parse` through that field
  and converter — and no binary has been rebuilt since it landed, so the standing check is unchanged.
  `builder-traced-hints` lists the other eleven `BuildCommand` option fields because the tracing run that
  produced it predates `--flow`.
- `embabel-smith skill-run` needed three entries: `skills.spec.SkillDefinition` and `SkillMetadata`, the
  deserialization target the loader hands to Jackson; then `com.embabel.agent.skills.Skills` itself,
  because `PromptRunner.withReference` calls `Skills.tools()`, which hands the reference to
  `MethodToolFactory.fromInstance`, and that enumerates its declared members — with only the first entry
  the binary loads the folder and dies one frame later; then `SkillRunCommand`'s two option fields,
  without which `addSubcommand` still registers the subcommand and the image answers
  `Unknown options: --skill-dir`, since picocli's view of a command's shape is reflective. A binary with
  all three loads a published folder, answers the request and logs no `Unresolved class` line.

## Live verification

Building against a live endpoint is a run you start by hand, not a test phase. The scripts in
`examples/` drive the product CLI, so a green run is evidence about the path a user takes rather than
about a test double of it. Cost is why this is manual: a matrix once lived in the builder's test sources
as three parameterised JUnit suites — nine cells (three blueprints × two techniques × the skill target),
about two hundred model calls and fifty minutes of
endpoint time, every cell ending blocked or errored because the gate stops or the endpoint 500s —
and a test phase that cannot go green for a reason
in the code, and charges a GPU to find that out, gets skipped until it verifies nothing. Each script
states its own cost in its header instead: the skill path is ~15–19 calls per blueprint because the eval
runner spends four calls per scenario.

| Script | Command it drives | Leaves |
| --- | --- | --- |
| `generate-blueprint.sh <codebase>` | `embabel-smith blueprint --repo\|--zip\|--path …` | `examples/blueprints/<name>/` and `examples/out/<name>/blueprint/` |
| `generate-spec.sh <blueprint>` | `embabel-smith build --docs … --target agent-spec` | `examples/out/<blueprint>/agent-spec-<technique>/` |
| `generate-skill.sh <blueprint>` | `embabel-smith build --docs … --target skill` | `examples/out/<blueprint>/skill/` |
| `embabel-smith-cli.sh` | the shared "how to start the CLI" bootstrap the three source | — |
| `parity-agentic.sh [blueprint…]` | the same build on a spec flow — `EMBABEL_SMITH_PARITY_FLOW` picks `agentic` (default) or `harness` — over `parcel-claims`, `Sentinel`, `TradingAgents` | `examples/out/<blueprint>/<flow>/`, plus a `built N of 3` line against the java arm's 2-of-3 bar |

- A blueprint is a directory. `examples/blueprints/<Name>/` holds the documents, and that is the whole
  registry: a new example is a new directory, and a script takes its slug case- and hyphen-insensitively.
  There is no `case.yml` and no cell matrix. `examples/out/` is gitignored — regenerated evidence, not
  authored content.
- No build script passes `--extract`; `generate-blueprint.sh` is the script that runs the discovery
  prompt, over a repository. Its fetch is the part an example need not pay for twice: a repository
  download yields the same corpus as the clone (measured identical on the example repository), so
  iterating on an example means pointing the script at an archive.
- `BUILD OK` is a published-candidate assertion, so the parity bar is not soft. The line prints for any
  `Status.BUILT` (`BuildResult.java:89`) and the `published:` line follows only when the field is
  non-null (`BuildResult.java:114`). Nothing in `modules/` constructs a `BUILT` carrying no publish result:
  the only production caller of `BuildResult.built` is `BuilderService.java:172`, inside the publisher's
  try-with-resources and *after* `publisher.publish(...)` returned; a same-named spec raises
  `CollisionException` and the build reports `BUILD BLOCKED at publish`; an IO failure throws rather than
  returns; and `Publisher` has exactly two implementations (`publish/FolderPublisher`,
  `publish/GitPublisher`), each of which returns a location or throws. A recorded `built N of 3` is a
  *published* N of 3.
- `make test-live` runs the endpoint-gated integration tests carrying `@Tag("live")`; the examples are
  not part of it. `LiveExampleBuildIT` is the cheap live test: one hand-written 1.5 KB blueprint
  (`src/test/resources/blueprints/parcel-claims/`) built through both targets, asserting the shape the
  document dictates rather than the text the model chose. Its one content assertion is the deliverable
  token the fixture states twice, and it bites: changing that constant fails the test on it while the
  build still publishes. Its fixture is not stylistic — the smallest
  real blueprint is 31 KB, and a live build over it took 12 minutes and 18 endpoint timeouts against 39
  seconds for this one.

## What the builder does not do

- Skill editing at runtime, a skill self-improvement loop, and a process-level improvement loop are out
  of scope for their respective targets.
- The studio's process workspace delegates generation here rather than growing its own generator.
- No CLI flag, studio route or `embabel-smith skill-run` asks for a spec-to-skill build.
- Nothing on the default path executes a skill's scripts, scans for secrets, or runs a third-party
  code-risk analyzer.
- A rejected draft is not written anywhere. `BuilderService.build` validates the single-agent candidate
  before calling `writeAgentSpec`, so a draft that fails `AgentSpecValidator` survives only inside the
  returned `BuildResult`; the CLI's report prints its name, and the run leaves `report.md` and
  `build.log` behind with no YAML on disk and none in the log. Working out *why* a draft was rejected
  means re-running the build rather than reading an artifact.
- It runs no live-endpoint test phase; the live arms are hand-started scripts that state their own cost.

## Evidence

- Pipeline order, the eight stages, and that neither write nor publish happens before validation —
  `core/BuilderService`, `FlowGateParityTest`; `BuilderPipelineStages` (POC 27) lists the same eight
  stages in the same order and asserts that each stage's wording appears in the builder documentation.
- Technique selection and the `embabel` limit — POC 24 (see [POC run results](../research/04-poc-run-results.md));
  the single-shot count is itself unstable — a re-run of the same matrix scored 3/3 where the first
  scored 1/3, so the stable finding is `embabel` at 0/N, not the single-shot figure. The
  dangling-type behaviour is upstream compiler behaviour, observed at the generation seam.
- Exposed tool groups are literals — `tools/ExposedToolGroupsIT` pins the seven; an upstream bump that
  auto-registers a file- or shell-backed group fails the build.
- Harness document roots stay the driver's — `tools/HarnessDocumentCursorTest`, with an inside-the-roots
  read as the control case.
- Scorer prompts are outside the mutable surface — `skill/ScorerPromptBoundaryTest`, by content.
- Dual-candidate publish semantics — `DualCandidateBuildTest`, `FlowGateParityTest`,
  `LiveBuildIntegrationIT`; the success paths dereference `result.published().location()`
  (`DualCandidateBuildTest:84`, `FlowGateParityTest:101`, `LiveBuildIntegrationIT:66`), and
  substituting `null` for the publish result at `BuilderService.java:172`
  turns seven of the fifteen tests in those classes red with
  `Cannot invoke "PublishResult.location()" because the return value of "BuildResult.published()" is
  null`, which is the mutation that would have made the parity bar soft.
- Security scan blocking behaviour — POC 21. Skill generation and transport independence of both eval
  arms — POC 25.
- A generator that drops a property its own prompts then reference — observed 2026-12-04 building
  `examples/embabel/embabel-examples/user-guide-validator` through `examples/generate-spec.sh`
  (`single-shot`, `instruct`): `BUILD BLOCKED at build` with
  `PROMPT_UNKNOWN_PROPERTY — prompt references property 'topic' which is not declared on type
  'UserGuideQuery'` twice, no `published/`, and no draft retained on disk. The generator's own issue
  list was empty — `compiled.hasIssues()` did not fire — so this is the deterministic validator
  catching the draft, and `BuilderService.java:128-132` shows why nothing was written: the invalid
  branch returns at 129-130 and `writeAgentSpec` is not reached until 132. The blueprint is
  not the weak link: it names the record's components in its Types paragraph and in its step table, so
  the draft's type declaration is where the fact was lost. Generation runs at `temperature=0.2`, so a
  re-run is expected to reproduce the slip rather than clear it. Check:
  `grep -n 'checkOnly' examples/embabel/embabel-examples/user-guide-validator/BLUEPRINT.md`.
- Live-only: the agentic parity arm against `http://spark.local:4000/v1` / `instruct`, 2026-11-23.
  Six attempts printed no verdict line. The clean arm (`run started 2026-11-23T13:03:42Z` at HEAD
  `a45c549`, 2700 s per build)
  returned `exit 124` on all three inputs — `answered=1 spent=94 offered=43` for `parcel-claims`,
  `answered=0 spent=94 offered=42` for `Sentinel` and for `TradingAgents` — with footer
  `built 0 of 3 against a bar of 2/3`. `TradingAgents` was then given a ninety-minute budget twice, five
  hours apart (15:59:21→16:52:26 and 21:45:35→22:38:39), each printing
  `exit 1, answered=0 spent=116 steps-offered-tools=50` with 386 and 440 tool calls. Neither was cut
  off: both stopped themselves at about 53 min on
  `RuntimeException: LLM call for interaction action:surveyBlueprint timed out after 60,000ms`
  (`Caused by: java.util.concurrent.TimeoutException`) out of `core/BuilderAgent.compileFromDescription`
  (`BuilderAgent.java:116`, via `BuilderService.build` at `BuilderService.java:119`), so no
  `EMBABEL_SMITH_PARITY_TIMEOUT` was the binding constraint, and the two runs agree to the counter across a
  window in which the endpoint's throughput moved tenfold. Each `report.md` begins
  `NO REPORT: the CLI printed no verdict line, so nothing was built or blocked at a gate.`
- Live-only: the throughput probe behind that ceiling, same endpoint and date. A 16-token completion
  took 16.7 s with `finish_reason=stop`; a 600-token cap returned 294 tokens in 99.4 s ≈ 2.96 tok/s,
  which projects 2,000 tokens to ≈676 s and 12,000 tokens to ≈4,058 s — several times the 60 s
  interaction ceiling Embabel allows, which ten retries do not change, and a drafting step that first
  spends part of that clock reading tools has less of it. The caveat rides with the number: that probe
  contended with a build, and the same endpoint measured 8.5–30.7 tok/s at other hours with nothing
  else running (16 tokens in 1.89 s, 200 tokens in 12.22 s at 21:31Z), while the build's own 60 s
  timeouts argue it degrades under a build's own load. Either reading lands in the same place.
  `/models` answering in ~20 ms and a trivial completion returning rule out the server being down: the
  *call shape* is what that endpoint cannot service.
- The agentic arm's result is **not measured**, not a measured negative; `--flow java` stays the
  default on the java arm's recorded 2-of-3 against zero agentic verdicts, not on any observed
  divergence. `parity-agentic.sh` prints `Output parity does not hold on this run` for an arm that
  printed neither `BUILD OK:` nor `BUILD BLOCKED at`, which leaves the bar nothing to count.
  The `answered` column counts responses Embabel logs for an action, not the per-round
  responses inside a tool loop, so the same logs record 386 and 440 tool calls — each one an answered
  completion that column never sees.
- Live-only: one harness run, `parcel-claims` (19:34:56→20:20:01, `exit 124`,
  `answered=2 spent=92 offered=43`). `surveyDocumentRoots` answered in 30.409 s and
  `planWhatToReadNext` in 59.332 s — 0.668 s inside the 60 s interaction ceiling — after which
  `draftAgentSpecFromRoots` spent 40 timeouts across 43 tool loops and 89 tool calls before the
  script's own 2700 s cap, printing no verdict line. The same input under `--flow agentic`, on
  code-identical classes, answered one step and made 124 to 179 calls in two passes, also with no
  verdict. Its measured delta over `--flow agentic` on that input is therefore **one extra landing
  step, no extra verdict**; the other two inputs were not run, by decision,
  because the harness flow spends strictly more calls per build. Other inputs and endpoints are unmeasured.
- Live-only: the switch-on skill-script lift. One live build reported
  `skill lift: -0.125`, 0.688 against a baseline of 0.813 — two lost checks out of sixteen — with all
  27 calls of the arm returning `Skill not found`, because the reader's loader had refused the folder
  the host wrote. It measures the refusals, not the skill. Also unmeasured: a callable script tool
  inside a native binary, whose image holds no engine.
- Advisory: `pii` inspection findings, `line_count` MEDIUM, the per-scenario lift report, and the
  `T3_PARTNER` skill tier are reported and never gate.
- Open in the backlog: the `embabel` multi-step limit, the spec-flow corpus handover, the spec folders'
  handling in the native binary, the readers that remain without a skill seam, the spec-to-skill caller,
  and the write- and web-capable tools the surface refuses.
