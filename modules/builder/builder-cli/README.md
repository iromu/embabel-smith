# builder-cli

The standalone builder product's CLI surface: the launcher, the picocli commands and the native
binary over the builder machinery in [`builder-common`](../builder-common/README.md), the library
that takes a natural-language description and produces a published, validated capability. Two output
targets share the CLI — an executable agent spec (the default) and
a portable Agent Skill (`SKILL.md`) — selected with `--target`; see
[Output targets](#output-targets). The spec build is a deterministic pipeline — generate both
candidates → validate → write, then score both → bounded refine, then recommend, then a static
security gate, then lifecycle metadata — ending in a publish to a `folder:` or `git:` source (local
commit, no push by default). One description is built twice, into a single-agent spec and into an
multi-agent-spec; both are scored on the same eval tasks and only the better one is published. See
[The two candidates](#the-two-candidates). Generation is
technique-selectable (single-shot by default, Embabel's NL compiler on request) and both techniques
emit the same agent-spec format, so every later stage is identical whichever one is used. Exposes a
picocli `embabel-smith build` CLI.

The pipeline lives in the `builder-common` library rather than in this module, so the studio
product (change 05) can reuse the `BuilderService` and the pipeline stages directly. The product
extracts proven POC logic
(POC 2/3 builder, POC 5 eval, POC 9 refiner, POC 21 security, POC 18 lifecycle, POC 25 skill
generation and its with/without-skill eval) and never depends on a `poc-*` artifact (enforced by the
`ban-poc-dependencies` enforcer rule).

## Usage

```
embabel-smith build ("<description>" | --docs <path>) --out <source-uri>
                            [--extract] [--target <agent-spec|skill>]
                            [--technique <single-shot|embabel>]
                            [--flow <java|spec|agentic|harness>]
                            [--max-refine <n>] [--min-lift <x>] [--max-inspect <n>] [--full-inspection]
                            [--overwrite] [--push]
```

- `<description>` — the natural-language description of the spec to build. Mutually exclusive with
  `--docs`; exactly one of the two is required, and naming neither or both is a usage error
  (exit **2**).
- `--docs` — a directory of business-process documents to build from. The `.md`, `.markdown` and
  `.txt` files under it are read, sorted and concatenated into one corpus, each labelled with its
  path relative to the directory, capped at 200K characters so an oversized tree cannot exceed the
  model's context.
- `--extract` — run the `business_process_discovery` prompt over `--docs` first and build the
  business-process description it extracts, rather than the documents as written. Requires `--docs`
  (usage error, exit **2**, without it). Opt-in because it costs a model call. Note what the prompt
  asks for: a **codebase** ("Analyse the entire codebase", "Do not describe classes, functions,
  modules or files"), so it earns its keep in front of source code, not in front of documents that
  are already a business-process description — over those it re-summarises and loses detail. Nothing
  in `modules/` feeds it source yet: `--docs` reads `.md`, `.markdown` and `.txt` only.
- `--out` (required) — source URI to publish to: `folder:<path>` or `git:<url>[#ref]`.
- `--target` — the artifact to produce: `agent-spec` (default, an executable spec) or `skill`
  (a `SKILL.md` validated by the with/without-skill lift; see
  [Output targets](#output-targets)). An unknown value is a usage error (exit **2**).
- `--technique` — how the description is generated: `single-shot` (default) or `embabel`
  (see [Generation techniques](#generation-techniques)). An unknown value is a usage error
  (exit **2**). Applies to the `agent-spec` target.
- `--flow` — who issues the generation call: `java` (default), `spec`, `agentic` or `harness`. The three
  spec flows deploy one of the builder's own specs under `builder-common`'s `src/main/resources/specs/` instead of calling the Java
  generator; `agentic` and `harness` also run the validator and the security scanner from the driver between
  model calls. An unknown value is a usage error (exit **2**), and any spec flow combined with
  `--technique embabel` is refused before anything is spent, because no spec exists for the NL compiler. The
  build report prints the flow that ran. See [`docs/architecture/builder.md`](../../../docs/architecture/builder.md) §Who issues
  the generation call.
- `--max-refine` — maximum refinement rounds (default **3**). Applies to the `agent-spec` target.
- `--min-lift` — the skill lift the with/without-skill gate requires (default **0**, so any positive
  lift publishes). Accepted on an `agent-spec` build and unused there.
- `--max-inspect` — how many skill-inspection redrafts the gate is allowed to ask for (default **2**).
  Accepted on an `agent-spec` build and unused there.
- `--full-inspection` — also run the skill checks that need an external scanner (skillspector,
  gitleaks, bandit, semgrep); only useful where those tools are installed.
- `--overwrite` — replace an existing same-named spec or skill in the target instead of colliding.
- `--push` — push the git commit to the remote. **Required for git targets**: a publish without it is
  refused, because a no-push commit would die with the publisher's temporary clone. Folder targets ignore it.

The build report goes to **stdout** and the exit code is **0** when the spec or skill is published. A
blocked build prints the stage and the reasons it stopped to stdout and exits **1**. Usage errors
(missing `--out`, unknown option) exit **2** (picocli default).

Example:

```
embabel-smith build "explain how a coffee machine works" --out folder:./agent-specs
```

### Model endpoint (env-driven)

The model endpoint is fully environment-driven — nothing is hardcoded (same convention as the
runtime, see `application.yml`):

| Variable | Purpose |
|---|---|
| `OPENAI_CUSTOM_BASE_URL` | OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, ...) |
| `OPENAI_CUSTOM_API_KEY` | API key |
| `OPENAI_CUSTOM_MODELS` | Comma-separated model list exposed to the platform |

The CLI boots even with no endpoint configured — `application.yml` feeds each provider an inert but
well-formed placeholder, so the app always boots — but a build needs a real endpoint to generate, so
without one it fails when it reaches the first model call.

## Output targets

`--target` picks the artifact the build produces. The two targets share the publish, security and
lifecycle stages — so a published skill carries the same collision and no-push-by-default semantics as
a published spec — but differ in what they generate and in what gates them.

| Target | Flag | Produces | Gate |
|---|---|---|---|
| `agent-spec` (**default**) | `--target agent-spec` | The better of two candidates — a single-agent spec or a multi-agent specification (see [The two candidates](#the-two-candidates)) — published as `<out>/<name>/`; both candidates stay in the build's output directory. | The **recommended** candidate's deterministic eval score must reach the score gate (default **1.0**, every task passing). |
| `skill` | `--target skill` | An Agent Skill folder: `SKILL.md`, the `evals.json` it was validated against, and the `lifecycle.yml` sidecar. | The **skill lift** — with-skill pass rate minus the no-skill baseline — must strictly exceed `BuildOptions.minLift()` (default **0**, so any positive lift publishes). |

### The skill pipeline

`SkillBuilderService` runs alongside `BuilderService`; the spec pipeline is untouched. A stage that
stops the build names itself in the report and publishes nothing.

1. **Generate** (`SkillGenerator`). One model call turns the description into the skill's description
   and body. The skill *name* is fixed by the description, not by the model, so a rebuild targets the
   same source location — which is what the collision gate detects.
2. **Validate** (`SkillMdValidator`). The Agent Skills frontmatter constraints: name 1–64
   lowercase-alphanumeric-or-hyphen with no leading, trailing or consecutive hyphens; description
   non-empty and at most 1024 characters. Every violation in one skill is reported together, and no
   eval is run for a skill that could not be published.
3. **Inspect** (`SkillInspector`). Before any eval scenario is drafted, the skill is materialised to a
   temp folder and run through the evaluator's checks — binary-free by default (schema, version,
   quality, unicode, lint, license, pii); `--full-inspection` adds the binary-backed ones (security,
   secrets, code-integrity) and only pays off where those tools are installed. Blocking findings send
   the skill back to generation for a redraft, up to `--max-inspect` rounds, so stages 1–2 repeat until
   the inspection passes or the rounds run out. The inspection itself costs no model calls.
4. **Draft the suite** (`EvalSource`). The model drafts the `evals.json` scenarios from the
   description, each with verifiable expectations. An empty suite blocks the build — there is nothing
   to validate the skill against.
5. **Run both arms** (`EvalRunner`). Every scenario runs twice through the builder's model layer: once
   with the skill in the system prompt, once without it (the baseline). That is the whole difference
   between them on an ordinary build. With `embabel-smith.builder.skill-scripts.enabled` on — off by default —
   the with-skill arm is additionally offered a tool per script the skill carries, which the baseline
   arm is not, so a lift measured with the switch on is not comparable with one measured with it off.
6. **Grade and compare** (`SkillGrader`, `Benchmark`). An LLM judge grades each answer against that
   scenario's expectations; the two pass rates and the lift between them are the gate.
7. **Security → references → lifecycle → publish.** The security stage scans the two model-authored
   documents and the skill's scripts (`scanSkill`) — a script is the one part of a published skill that
   executes, so it is scanned as code, not as text alone. Then the reference gate: a `SKILL.md` that
   names a file the published folder does not contain blocks at `references`, because a reader's loader
   refuses the whole skill on a missing reference. Finally the lifecycle stamp whose baseline is the
   with-skill pass rate and whose initial state is `incubating`, then the collision-gated publisher.

Because the judge is a model, this gate is deliberately **not** deterministic the way the spec path's
eval is. It is relative — a lift over the same model's own baseline — and a build blocked on it
reports the per-scenario grading for both arms so the decision can be inspected:

```
SKILL BUILD OK: explain-how-a-coffee-machine-brews-a-cup
  skill lift:  +0.500 (with 0.750 vs baseline 0.250)
  security:    SAFE (0 critical, 0 warning) at T1_COMMUNITY
  lifecycle:   INCUBATING (hash 9f2c1a…, baseline 0.750)
  published:   /path/to/skills/explain-how-a-coffee-machine-brews-a-cup
```

```
SKILL BUILD BLOCKED at eval (receive-chilled-goods-into-the-cold-store)
  skill lift:  +0.000 (with 1.000 vs baseline 1.000)
  - skill lift +0.000 does not exceed the required +0.000 (with-skill 1.000 vs no-skill baseline 1.000)
  - eval 1 did not improve with the skill: with 2/2 vs without 2/2
  eval 1 "receive a chilled pallet": with 2/2 vs without 2/2
```

A skill is a description that improves a general agent's handling of a process (POC 25 measured
+25% to +58% pass-rate lifts); it does not itself execute one.

```
embabel-smith build "receive chilled goods into the cold store and reject a temperature breach" \
            --target skill --out folder:./skills
```

## Generation techniques

`AgentSpecGenerator` is the seam; `GenerationTechnique` names its two implementations, and the
build's `technique` option (or the studio's technique selector) picks one. Both produce the same
shared agent spec, so every stage after generation is identical whichever one ran.

| Technique | Flag | How it generates |
|---|---|---|
| `single-shot` (**default**) | `--technique single-shot` | One model call with the bundled `process_to_flow` prompt returns the whole spec as JSON. The answer is fence-stripped, parsed, and normalized: manifest filled in when absent, goal exported, and prompt vars canonicalized to the names the runtime binds. POC 24 measured this as the stronger technique for the single-spec path, which is why it is the default. |
| `embabel` | `--technique embabel` | Embabel's NL compiler compiles the description into a draft, which `DraftToAgentSpec` maps to the shared format — including the goal-output normalization that keeps the goal's output a returnable type. |

Both call through the same `Ai` model layer, so switching technique never changes the endpoint
configuration. Offline tests substitute a fake `AgentSpecGenerator` (or a canned
`SpecPromptCaller` answer for the single-shot prompt), so the whole pipeline stays verifiable with
no endpoint configured.

### Known limitation of the `embabel` technique

Embabel's NL compiler returns its actions with **no intermediate types** — it omits any type a step
already outputs. `DraftToAgentSpec` maps only the compiler's intermediate types into the spec's
`types/`, so those step and goal output types reach the validator undeclared and the build blocks
at `build` with `DANGLING_TYPE_REF` on every one of them. POC 24 measured this technique at **0/6
valid** on the live matrix, which is why single-shot is the default.

The technique remains selectable and its output is the shared agent-spec format, but a build with
`--technique embabel` should be expected to block rather than publish. Synthesizing a type
declaration for each undeclared output would let such a build publish, but the emitted `types/`
would carry names with no properties, so this is left as a known limitation rather than papered
over. The `single-shot` prompt avoids it by instructing the model to list every non-framework type
in `types`.

## Build pipeline

For the `agent-spec` target, `BuilderService` drives the stages in order; a block at any stage stops
the build and names the stage in the report. One description yields **two** candidates, and the build
publishes the better of them.

1. **Generate → validate → write the single-agent spec** (`BuilderAgent`). The description is
   generated into a draft by the selected technique (see
   [Generation techniques](#generation-techniques)), validated for type bindings and prompt
   references, and — only if valid — written to a scratch directory and re-validated. An invalid
   draft is **never** written (design D5). A draft with generator issues (e.g. an ambiguous
   description) blocks at `build`.
2. **Generate the multi-agent-spec** — the multi-agent candidate (`MultiAgentSpecGenerator` →
   `MultiAgentSpecValidator` → `MultiAgentSpecRepair`). A second model call decomposes the same description into
   an ordered set of specs that hand off to each other, validates its cross-agent hand-offs, and
   reorders a detected cycle within a bound. See [The two candidates](#the-two-candidates).
3. **Score both candidates.** The spec runs the eval task set through the refinement loop
   (`RefinementLoop`): the score is the fraction of passing tasks, and below the gate the terminal
   action's prompt is rewritten and the loop repeats, up to `--max-refine` rounds (a rewrite that
   fails validation is discarded). The multi-agent-spec is scored the same way — every spec deployed into
   one scope with its entry goal run against the same tasks (`MultiAgentSpecInvokerFactory`). An
   multi-agent-spec that did not validate is not worth a model call and is left unscored.
4. **Recommend** (`CandidateRecommender`). The multi-agent-spec is recommended only when it is valid
   *and* strictly out-scores the spec; a tie, an invalid multi-agent-spec, or one the model failed to
   produce recommends the spec.
5. **Score gate**, on the recommended candidate. What must not publish below the gate (default
   **1.0**, i.e. every task passing) is what the build ships — so a strong multi-agent-spec is never vetoed by
   a weak spec, and nothing below the gate publishes either way. Both candidates below it → block at
   `eval`.
6. **Store both candidates.** The spec was written at stage 1; the multi-agent-spec is written beside it —
   but only if it is valid, because a stored multi-agent-spec is one someone could ingest. The rejected candidate
   stays on disk to be inspected; only one is ever published.
7. **Security gate** (`AgentSpecSecurityScanner`). A static scan over the specs the build is about to
   publish — for a multi-agent specification, every one of its specs merged into a single report taking the highest
   tier. A high-severity (critical) finding — e.g. a prompt-injection marker — blocks at `security`.
8. **Lifecycle** (`LifecycleStamper`). The recommended candidate is stamped with a content hash, the
   baseline eval pass-rate, the initial state `incubating` (the `incubating → active` promotion is a
   later transition owned by change 05), and a timestamp, written as a `lifecycle.yml` sidecar next to
   it.
9. **Publish** (`FolderPublisher` / `GitPublisher`). Only the recommended candidate, plus its
   `lifecycle.yml`, is written to the target source and committed (git) or written (folder).

### The two candidates

The same description is sent out twice and the build decides between the results on evidence, not on
a flag — there is no `--multi-agent` option to remember.

| Candidate | Generated by | Scored by | Published when |
|---|---|---|---|
| **Single-agent spec** | the selected generation technique | its spec deployed and run against the eval tasks | it is the only candidate, or it does not lose |
| **Agents-spec** (multi-agent) | one `single-shot` call returning the multi-agent-spec JSON (`process_to_flow_multi`) | every spec deployed into one scope, its entry goal run against the same eval tasks | it validates **and** strictly out-scores the spec |

The multi-agent-spec is the candidate that has to earn its keep, because it is the one that can fail in ways a
lone spec cannot. `MultiAgentSpecValidator` checks that each agent's exported goal is produced by that
agent's own steps, that every agent is reachable from `UserInput`, that each agent's inputs are fed by
another agent's output (the shared types), that goal names are unique across the multi-agent-spec — and that the
resulting dependency graph has no cycle. Cycles are read over the union of the data edges and the
declared agent order, which keeps the two failure shapes distinct:

- **An ordering mistake** — a producer listed after the agent it feeds — is a cycle the reorder
  settles: `MultiAgentSpecRepair` topologically reorders the specs and re-validates, bounded at
  `MultiAgentSpecRepair.MAX_ATTEMPTS`.
- **A genuine mutual dependency** — two agents each needing the other's output — is a cycle in the
  data graph itself. No order settles it, so the multi-agent-spec is blocked and the single-agent spec stands
  on its own.

A multi-agent specification that cannot be made sound is named in the report rather than hidden, while the spec goes on
publishing — and its specs are held to the same structural validation a lone spec is, so a multi-agent specification
whose spec consumes an undeclared type loses too. An answer naming fewer than two agents never becomes
a multi-agent specification at all: one spec is the other candidate, so it is refused at generation and reported as a
failed candidate.

```
BUILD OK: receive-chilled-goods
  candidate:   single-agent spec chosen; the multi-agent-spec 'cold-store' did not validate
               (Circular dependency between agents: market -> risk -> market)
  candidates:  single 1.000, multi-agent-spec not scored
  eval score:  1.000
  security:    SAFE (0 critical, 0 warning) at T1_COMMUNITY
  lifecycle:   INCUBATING (hash 9f2c1a…, baseline 1.000)
  published:   /path/to/agent-specs/receive-chilled-goods
```

A published multi-agent-spec is a directory holding `agents.yml` (the named, ordered spec list) and one spec
directory per agent — which is also a source the runtime ingests directly, since each spec keeps the
layout a standalone spec has.

### Build report

On success:

```
BUILD OK: trading-desk-briefing
  candidate:   multi-agent-spec out-scored the single-agent spec (1.000 vs 0.500)
  candidates:  single 0.500, multi-agent-spec 1.000
  eval score:  1.000
  security:    SAFE (0 critical, 0 warning) at T1_COMMUNITY
  lifecycle:   INCUBATING (hash 9f2c1a…, baseline 1.000)
  published:   /path/to/agent-specs/trading-desk-briefing
```

When blocked:

```
BUILD BLOCKED at security (malicious-spec)
  - INJECTION — prompt-injection marker in action 'say'
```

## Publish semantics

Both targets publish through the same `Publishable` seam — a name, a baseline pass rate and a
`writeTo(Path)` — so the collision gate and the no-push default are shared code rather than a second
copy: `AgentSpecPublishable` writes the spec directory, `MultiAgentSpecPublishable` the multi-agent-spec directory,
`SkillPublishable` the skill directory.

The target is a `folder:` or `git:` source URI (same grammar as the runtime's sources, see
`spec-sources`):

- **`folder:<path>`** — the artifact is written to `<path>/<name>/`. A spec carries manifest, goal,
  steps and types; a multi-agent specification carries `agents.yml` and one spec directory per agent; a skill carries
  `SKILL.md` and the `evals.json` it was validated against; all carry the `lifecycle.yml` sidecar. A
  same-named artifact already in the folder is a collision unless `--overwrite` replaces it.
- **`git:<url>[#ref]`** — the source is cloned into a scratch work tree, the artifact is written as
  a subdirectory named after it, and committed (author `Embabel Smith Builder`). `--push` pushes
  to the remote; without it the commit stays local. A same-named artifact already in the repository
  is a collision unless `--overwrite` replaces it. Re-publishing an unchanged artifact stages
  nothing and skips the commit (the push still delivers the existing commit).

All git operations run non-interactively against the system `git` CLI
(`GIT_TERMINAL_PROMPT=0`, `core.askpass=false`).
