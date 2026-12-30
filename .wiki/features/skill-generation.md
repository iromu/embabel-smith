---
title: "Blueprint to Agent Skills, validated with and without the skill"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "poc/poc-25-skill-generation/README.md"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/SkillDecomposer.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/SkillGenerator.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/SkillMdValidator.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/EvalSource.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/EvalRunner.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/SkillGrader.java"
  - "poc/poc-25-skill-generation/src/main/java/org/iromu/embabel/smith/skillgen/Benchmark.java"
  - "poc/poc-25-skill-generation/results"
  - "examples/blueprints"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/skill/SkillBuilderService.java"
  - "modules/builder/builder-cli/src/main/java/org/iromu/embabel/smith/builder/cli/BuildCommand.java"
  - "modules/builder/builder-common/src/test/java/org/iromu/embabel/smith/builder/skill/SkillBuilderServiceFromMultiAgentSpecTest.java"
  - "modules/builder/builder-common/src/main/resources/skills/skill-card-generator/scripts/discover_assets.js"
  - "docs/concepts/skill-scripts.md"
  - "docs/architecture/builder.md"
  - "docs/architecture/modules.md"
updated_at: "2026-12-21"
---

# Blueprint → Agent Skills (POC 25)

POC 24 asked which *generator* produces the better Embabel agent spec ([[generation-approaches]]).
POC 25 asks a different question: can the portable unit of capability be an **Agent Skill** — the
Anthropic `SKILL.md` format, not this project's YAML agent spec
([[agent-spec-format]]) — and does loading the right skill measurably improve a general agent on that
slice of a business process?

The acceptance metric is the answer to "is this skill worth its context cost?": run each eval **with
the skill loaded** and **without it**, and compare pass rates.

## The pipeline

Per blueprint, every model-backed step is labelled with the prompt file it uses (under
`src/main/resources/`):

1. **Decompose** — `SkillDecomposer` + `skill_decomposition.jinja`, **one** LLM call, decides *how
   many* skills the process needs and what each owns. The POC's central claim, and the model's
   heuristic judgment rather than a fixed partition.
2. **Generate** — `SkillGenerator` + `generate_skill.jinja` writes one `SKILL.md` per scope
   (frontmatter `name` + `description`, then the body).
3. **Validate** — `SkillMdValidator` enforces the frontmatter contract: `name` is 1–64 characters of
   `[a-z0-9-]` with no leading or trailing hyphen; `description` checked likewise.
4. **Draft evals** — `EvalSource` + `generate_evals.jinja` produces a per-skill `evals.json` in the
   skill-creator format.
5. **Run both arms** — `EvalRunner` runs every eval twice: skill text in the system prompt
   (`agent_with_skill.jinja`) versus the plain baseline (`agent_baseline.jinja`).
6. **Grade** — `SkillGrader` marks each expectation pass/fail — by **LLM judge**, not a deterministic
   check.
7. **Benchmark** — `Benchmark` reduces the two pass rates to a per-skill lift.

Output: `results/<blueprint>/<skill>/SKILL.md` + `evals.json`, and `results/comparison.md`. Offline it is
`mvn -Ppoc -pl poc/poc-25-skill-generation test`; the endpoint-gated arm runs the module directly. The
`-Ppoc` switch is required because the POC reactor sits behind that profile
(`docs/architecture/modules.md` records the mechanics); the general run book was deleted at HEAD, so
the per-POC run commands are orphaned rather than re-homed — the module's own `README.md` is the
surviving guide — and the per-POC write-up is `docs/research/04-poc-run-results.md` §8. All runs
use `instruct` at the same temperature, so the delta is the skill's presence, not the model.

## What it measured

Aurora decomposed into **9** stages, Sentinel into **8** specialist functions, TradingAgents into a
**16-role firm** (analysts → research debate → trader → risk debate → portfolio manager →
settlement/learning). Across **27 measured skills** the mean lift was **+16.4%**, positive on 19.

Every number on this page is a **prompt-substitution** lift: the with-skill arm was the skill's text in
the model's context and nothing else, which is what a build does by default. `modules/` now has an
off-by-default switch, `embabel-smith.builder.skill-scripts.enabled`, that additionally offers the with-skill
arm a tool per script the skill carries — so a lift measured with it on is measuring "a skill you can
execute" against "no skill", and is **not** comparable with the figures here. The interpreter is a second key,
`embabel-smith.builder.skill-scripts.engine`, `graaljs` or the wave's new `graalpy`
([[skill-scripts-graalpy]]) — one language per builder instance, and a native binary refuses
`graalpy` (`skill/script/SkillScriptEngineConfiguration.java:68`). See
[[skill-scripts-graaljs]] for the engine and `docs/architecture/builder.md` for the switch's reach.

The lift concentrates exactly where it should — on non-obvious domain facts a general model does not
know: **decision-recording-and-reporting +75%** (provenance headers, snapshot-cleanup rules),
**fundamentals-analysis +54%** (point-in-time accuracy), **run-resumption-management +46%**
(snapshot-identity matching).

**Read a small negative lift as redundancy, not damage.** Four skills went slightly backwards
(TradingAgents research-manager-verdict −13%, Sentinel orchestration-and-coordination −10%,
threat-intelligence-enrichment −6%, instrument-identity-resolution −6%) — slices the capable baseline
already handles, or whose scope overlaps a sibling skill.

## The finding that matters most

The decomposed picture is **smaller and noisier than the monolithic baseline it replaces** — and that
is the real result. The single-skill flow reported +25% to +58% per blueprint; decomposed, the range
is −13% to +75% around a +16.4% mean. A narrow skill measured against a *narrow, auto-generated* eval
suite has far less headroom, because the capable baseline already answers most of one skill's
scenarios. Ceiling compression, not weak skills.

## From a built process, not from prose

POC 25 asks the model how many skills a process needs (*The pipeline* above); the builder's seam asks
nothing. `SkillBuilderService.buildFromMultiAgentSpec(MultiAgentSpec, PublishTarget, BuildOptions)`
(`skill/SkillBuilderService.java:87`) takes a decomposed multi-agent specification and reads each member `AgentSpec` as
one stage — the only place `MultiAgentSpec` reaches `skill/` at all (import `:30`, signature `:87`). Each
brief is assembled in Java at `:109` from fields the specification already declares: `Stage <name>`, then per
step its name, its description, the types it consumes and the type it produces — no model call. Each
brief then runs the same `build(String, …)` (`:130`) that a typed description takes, so the frontmatter,
inspection and lift gates of [[skill-output-target]] apply and the seam adds none of its own. The first
stage a gate refuses ends the run and is the report, with no aggregate.

What it does **not** do: no shortlisting — every stage buys a skill (`:87`) — and no caller. The CLI's
`--target skill` still hands `build` free text (`cli/BuildCommand.java:238,248`), so the only caller is the
offline test with a stand-in `SpecPromptCaller` (`skill/SkillBuilderServiceFromMultiAgentSpecTest`). The
`builder-skill-from-process` specification named after the seam is inventory-only: no builder main source names
it, no JVM code parses its `SkillBriefs`. **Status: implemented, offline-tested, unwired** —
`docs/architecture/builder.md` §Multi-agent specification output — not a target records the missing half as a caller ("what is not done is a
caller"), and `docs/evidence/backlog.md` carries that half as open.

## Limits to keep in view

- **Grader fragility is the dominant data loss**, not skill quality: 6 of 33 skills returned
  malformed grading JSON three times in a row and were never scored. Hardening the grader to repair
  truncated JSON would recover them.
- **Auto-generated evals are not fixed** — the same model drafts the expectations each run, so a
  skill's measured lift partly tracks how discriminative its suite happened to be. Use a **fixed,
  hand-checked** suite before trusting a number.
- **Decomposition is non-deterministic.** A separate run produced 15 TradingAgents skills, not 16;
  an earlier run collapsed Aurora to 1–2. Per-skill numbers are only comparable across runs once the
  decomposition is pinned (temperature 0 / caching).
- **A skill is a description, not an executable spec** — as measured here. It improves understanding and
  decisions, not execution. Execution came afterwards and off by default: `modules/` runs a skill's
  `scripts/*.js` in-JVM under `embabel-smith.builder.skill-scripts.enabled` ([[skill-scripts-graaljs]]), and the
  runtime offers the same shared engines over a specification's own skill folders under its own switch,
  `embabel-smith.tools.scripts.engine=graaljs|graalpy` ([[skill-scripts-graalpy]]); the one
  scripted skill shipped inside the builder's own jar — `skills/skill-card-generator/`, ported off Python —
  carries three written to run under that engine and under Node alike ([[skill-script-javascript]]). No
  figure on this page was taken with the switch on.
- **New direction:** this is outside the `docs/research/04-poc-run-results.md` C1–C18 claim set, not one
  of the original hypotheses.
- **Productized 2026-11-14:** the builder emits a skill itself now — `embabel-smith build --target skill` —
  so this POC's mechanism is a shipped output target, not just a probe ([[skill-output-target]]).

See [[what-the-pocs-prove]].
