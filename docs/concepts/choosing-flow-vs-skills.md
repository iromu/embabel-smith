# Choosing between skills and an authored flow

A capability reaches this system one of two ways: as a skill an agent reads at run time, or as steps someone
wrote down and ordered. The default is settled — the runtime is a single general-purpose agent that loads specs
on demand, with no multi-agent orchestration required ([`../research/03-embabel-spec-agent-builder-design.md`](../research/03-embabel-spec-agent-builder-design.md)),
on the survey in [`../research/02-skill-research.md`](../research/02-skill-research.md). What remains to decide
is where the default stops paying.

| Axis | Skills an agent reads | Authored flow |
| --- | --- | --- |
| Where the behaviour lives | a skill folder — `SKILL.md`, its `scripts/`, its `references/` | a spec's `steps/`, or a multi-agent specification's `agents.yml` and its member specs |
| What chooses the next step | the planner, over every step the deployed source offered | the order the file records: `agents.yml`'s `agents`, or a step chain typed by its named types |
| Cost of one more capability | a folder added to a source, no rebuild | a spec authored, validated and published |
| What limits a tool | the trust tier, which is a set of tool-group role names | the same tier, plus the roles each step names for itself |

## The flow alternative is a multi-agent specification

The second column is not a different framework. The multi-agent artifact on this tree is a **multi-agent specification** —
`agents.yml` beside N unchanged agent specs (format: [`spec-format.md`](../reference/spec-format.md) §Process specs) — and
the builder generates one for every `agent-spec` build and takes it only when it validates *and* strictly
out-scores the single-agent spec ([`builder.md`](../architecture/builder.md) §Multi-agent specification output). Graduating to a flow is a
scoring outcome here, not a rewrite in another language or an orchestration library.

## Where the skill route holds

A capability arrives as data. `agent-specs/skill-first-agent/` is seven definitions whose prompts name no subject
matter at all; it carried out a task using a skill it was never written for — `select` activated the skill by
name, read its reference file and its script, and the run terminated, with the step files byte-identical to the
shipped ones (leg dated in [`runtime.md`](../architecture/runtime.md) §Evidence).

That generalises without an edit because a step's `references:` entry attaches the *container* that answers the
declared name, and that container sees every skill beside it. Adding a skill is an addition to the source rather
than a change to the spec, and nothing is compiled either way, so a running source can hold a capability it did
not have a minute ago.

## Where it stops

- **Order is not enforced.** The spec format has no loop or branch construct, so a chain advances through named
  types and a step runs a second time only because the platform rebuilt the plan. The one guard is the re-plan
  blacklist, which bars the requesting step for a single planning cycle
  (`agent-specs/skill-first-agent/NOTES.md`). Where the sequence itself is the requirement, a file that records it
  says more than a prompt that hopes for it.
- **Authority is source-wide.** `--trust-tier` gates on tool-group role names, so it cannot restrict one step's
  reach, and one spec declaring a forbidden role aborts a run whose goal never touches it
  ([`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) §Trust tiers). An authored flow buys nothing here: the tier is the same mechanism on
  both routes, and the boundary that matters is which roles a deployment registers.
- **Planning sees the whole source**, so a broad source can route an unrelated spec's step into a run asked for
  something else. Run one spec when that is the run you mean.
- **Convergence belongs to the prompt.** The same spec and the same staging can terminate on one leg and hit the
  cap inside `select`'s tool loop on another. The attribution rule in
  [`runtime.md`](../architecture/runtime.md) §Evidence keeps that reading off the channel's
  account: the channel reached an unseen skill, the prompt failed to converge on that endpoint.

## Deciding

Take skills when the capability is knowledge plus a script and the task set is whatever is asked. Author the flow
when the order is the requirement — a recorded sequence, a gate that must not be skipped, a hand-off a reviewer
has to read off a file. Neither route is the security boundary; both are bounded by the same tier and the same
planner. The flow side is not automatically deterministic either: determinism arrives once a planner can plan, not
from the choice of shape.

## Outside this repo

[Agent Skills](https://agentskills.io/) states the folder shape and the claim that any skills-compatible agent can
load it. Anthropic's
[Equipping agents with Agent Skills](https://www.anthropic.com/engineering/equipping-agents-for-the-real-world-with-agent-skills)
is where progressive disclosure is set out — metadata first, then the skill body, then the files it references.
Both are statements about the format; every claim above is about this tree and is checkable against it.

## Evidence

- Skill-first spec carrying a task through a skill it was not written for, step files byte-identical — live leg in
  [`runtime.md`](../architecture/runtime.md) §Evidence; spec at `agent-specs/skill-first-agent/`.
- Non-convergence on one leg: the same spec and staging terminated in 149 s on one leg and hit a 420 s cap inside
  `select`'s tool loop on another — live-only, same section.
- Flow-side determinism: two of the four planner legs in [`runtime.md`](../architecture/runtime.md) §Evidence form no plan at
  all offline and end `STUCK` in seconds — live-only.
- Multi-agent specification taken only on a strict out-score — [`builder.md`](../architecture/builder.md) §Multi-agent specification output.
