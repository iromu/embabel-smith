# Deployable agent definitions

The spec catalog. Every directory here is an agent spec or a skill folder — YAML and Markdown, nothing
compiled, nothing generated at build time — and it is what a `folder:` spec source points at: the builder
reads it, the runtime deploys it with zero compilation, and the studio lists it. The format itself, and
its eleven invariants, are in [`docs/reference/spec-format.md`](../docs/reference/spec-format.md); the run commands
are in [`docs/architecture/runtime.md`](../docs/architecture/runtime.md).

## Two shapes, and one thing that is not a spec

Most of these are a single spec: `manifest.yml`, `goal.yml`, `steps/`, `types/` at its own top level.
Two are a **folder of definitions** — `coding-agent/` and `skill-first-agent/` hold no manifest of their
own; each of their children is a spec, which is what lets a planner chain one definition into the next
inside one source. `coding-agent/` additionally carries an `agents.yml`, which groups its three
definitions as a **multi-agent specification** — the format is in
[`docs/reference/spec-format.md`](../docs/reference/spec-format.md) §Process specs, and the studio
imports an `agents.yml` folder as one multi-agent specification. The runtime's folder source does not read the file,
so `folder:agent-specs/coding-agent` still gives the three definitions as independent specs. And
`throwaway/` is not a spec at all: it is a skill folder, with a script and a
reference file, which is the shape you drop into a running source to hand it a capability it has never
seen.

The shape costs something when you name a source. A folder source lists the root's *immediate*
subdirectories and keeps the ones holding a `manifest.yml`; deeper nesting is not scanned, and nothing
warns about what that skips. So `--source folder:agent-specs` gets the nine flat specs and passes
`coding-agent/` and `skill-first-agent/` by without a word — name the folder of definitions itself
(`folder:agent-specs/coding-agent`) to get those. Pointing *at* a spec rather than at the folder that
contains it resolves zero specs, and the error is the generic
`spec source '…' contains no agent specs`.

## The specs, and what each one is for

Each exists to exercise one feature, so what a step declares is the interesting part, not its prompt.
Every goal below is exported, and every spec asks for `defaultPlanner: GOAP`.

- [`explainer`](explainer/) — `explainerComplete`. Two steps, `UserInput → TopicBrief →
  BackgroundMessage`, and the spec the rest of `docs/` uses as its example.
- [`compose-extract`](compose-extract/) (`topicExtracted`) and
  [`compose-explain`](compose-explain/) (`explainerDone`) — one step each, and neither is a chain on its
  own. Loaded together they are `UserInput → TopicBrief → BackgroundMessage`, which is several specs
  becoming one plan.
- [`arithmetic`](arithmetic/) — `arithmeticAnswered`. One step declaring `toolGroups: [math]` and no
  references at all: the cheapest look at the trust tier there is, because `math` is upstream's own group
  and the default tier does not name it.
- [`reference-heavy`](reference-heavy/) — `domainAnswer`. Declares `domain-guide` inline in its step's
  `references:` as a *directory* over `references/`, so the reference channel appears with no skill folder
  involved.
- [`shell-runner`](shell-runner/) — `cliDone`. Declares `toolGroups: [shell]`, a role no deployment
  registers by default, so it is the spec that shows a run naming a role that was not there rather than
  quietly offering nothing.
- [`auto-ontology`](auto-ontology/) — `ontologyQuestionAnswered`. One step declaring
  `toolGroups: [auto-ontology]`. The catalog's first spec to declare what its step's `toolGroups`
  name itself: `tool-groups.yml` declares the role, exposing the nine read-only tools of an Auto
  Ontology MCP server under that name, and `mcp.json` declares the streamable-http server behind
  it, so a boot over this catalog needs no property wiring to connect the server and answer the
  role. Its goal carries a named `OntologyAnswer` type — the answer, the SQL, the rows and the
  terms behind it — where the other flat specs end at `BackgroundMessage`. The default tier
  forbids the role as it forbids `math` and `shell`. Its `a2ui.yml` declares a `response` mapping
  for `OntologyAnswer`'s attributes — the SQL as collapsible code, the rows as a graph whose chart
  kind is inferred — documented in
  [`docs/concepts/presentation-declaration.md`](../docs/concepts/presentation-declaration.md).
- [`topic-brief`](topic-brief/) — `topicBriefProduced`. One LLM-prompted step, `writeBrief`, taking the
  submitted topic as `UserInput` and writing the brief, plus the named type `BriefRequest` — topic and
  audience — that a form submission carries into the run. The spec POC 28's live leg runs for real, and
  it is one of the catalog's two declaring specs, alongside `auto-ontology`: its goal declares the
  `detail` presentation flow documented in
  [`docs/concepts/presentation-declaration.md`](../docs/concepts/presentation-declaration.md),
  rendered through the same surface path as every undeclared spec.
- [`guardrails`](guardrails/) — `guardedSummaryProduced`. One step writing a `GuardedSummary` from the
  `UserInput`, and the catalog's only spec whose manifest declares `guardrails:`: a deterministic
  secrets rail on the reply at CRITICAL, a deterministic secrets rail on the converted summary at the
  default WARNING, and a step-level model-based policy declaration carried with enforcement deferred —
  the seams and the current enforcement state are in
  [`docs/concepts/output-guardrails.md`](../docs/concepts/output-guardrails.md).
- [`coding-agent`](coding-agent/) — `codebaseMapped`, `codeChangeApplied`, `buildVerified`. Three
  definitions in one folder, with a `skills/` folder shared by the folder and a second skill local to one
  definition — a step references both, which is the layout the local-wins-on-a-name-clash rule is written
  against, though no pair here actually collides.
- [`skill-first-agent`](skill-first-agent/) — seven definitions, `runBriefEstablished` through
  `taskReported` plus `decisionEscalated`, that follow a skill the spec has never seen. Their progression
  is carried by named types, because the format has no loop or branch construct, and no prompt in the
  folder names a subject matter. The `first` in the name is an ordering inside one run, not a method: the
  run reads the skill before it decides anything, and what it does is derived from that skill's folder
  rather than authored in this one.
- [`throwaway`](throwaway/) — not a spec: one skill, its script, and the reference file the skill's
  workflow reads.

## Two ways a run here refuses before it starts

Both are properties of the *source* rather than of the goal you named, which is what makes them surprising
once and documented twice:

- **The trust tier is checked source-wide, once before execution.** A single spec declaring a role the tier
  forbids aborts a run of a goal that would never have touched it. Here that is `math` in `arithmetic`,
  `shell` in `shell-runner` and `auto-ontology` in the spec of that name — and `shell` in
  `coding-agent/verify` and `skill-first-agent/act` once you name those folders — so a default-tier run
  over this catalog is refused before it plans. `--trust-tier high` is
  the documented way through, and the two commands that show both sides are in `docs/guides/quickstart-runtime.md`.
- **Planning is source-wide too.** The planner sees every step the source deployed, so a broad source can
  route an unrelated spec's step into a run that was asked for something else. Run one spec when that is the
  run you mean.

No `lifecycle.yml` ships in this directory, so nothing here is retired and every spec is deployable as it
stands; a lifecycle file is something a builder publish writes into a *published* copy, not into these
sources.
