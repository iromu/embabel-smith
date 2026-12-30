# Notes on the skill-first specs

Nothing here iterates. The spec format has no loop construct — `docs/reference/spec-format.md` lists a
step's fields and none of them repeat a step — so a run of these specs that visits the same step
twice got there by re-planning: a step reported something the plan did not anticipate, the platform
was asked for a new plan, and the next step was chosen against the new state. Two things decide
whether a step runs again, and only one of them belongs to the spec.

- **`canRerun` is the spec's say-so, and these specs give none.** It is a step field, listed among
  the optional and nullable ones in the `docs/reference/spec-format.md` action-step field table, and it
  decides whether a step may execute a second time at all. No step in this folder sets it, so nothing
  here repeats by permission:
  a run that revisits `orient` or `verify` did it because the planner rebuilt the plan, not because a
  step asked to be run again.
- **The platform's guard against rebuilding into the same step immediately is the replan blacklist,
  and it lasts one planning cycle.** `SimpleAgentProcess.handleReplanRequest` adds the name of the
  action that asked to a set, and the plan built next is built against a planning system that will not
  offer an action whose name is in it; the same machinery clears the set when it finds no plan, so the
  bar expires rather than accumulating. A run therefore cannot spin on the step that asked for the
  re-plan, and a run that does stall ends as a stalled process with the goal's unmet preconditions
  named rather than as a loop.

`docs/architecture/runtime.md` carries the receipts: the `javap`-level reading of Embabel 1.5.5 that the
blacklist claim rests on — including why it is read off the platform rather than asserted by a test,
which is that the blacklist getter is `protected` on the process implementation and absent from the
public `AgentProcess` interface — and the run-report line a re-plan request becomes.

## Pointing the spec at a different skill

Which skill the spec follows is step data, and two files hold a name: `select/steps/select.yml`
declares one at lines 7-8 (`references:` / `- workspace-inventory`) and `script/steps/script.yml` at
lines 9-10. No step prompt names a skill, and no production code names this one.

**Adding a skill needs no edit to either file.** The declared name is not a per-skill switch: it is a
handle on the container that holds it. `AgentSpecSkills.at()` builds two containers for a definition — its
own `skills/` folder and the folder one level up's `skills/` folder, the second named
`shared-skills` — and the wrapper attaches the container that answers the declared name. Because the
spec's shipped skill sits in the folder's `skills/`, the declaration resolves to that whole-folder
container, and its `activate` / `listResources` / `readResource` tools see every sibling in it. So
dropping a new skill beside `workspace-inventory` makes it reachable as it stands: measured 2026-11-29
with a skill the spec has never seen, `select` activated it by name and read both its reference file and
its script, with the step files byte-identical to the shipped ones.

The name does become the thing to change in one case: pointing a definition at a skill that lives
*elsewhere* — a definition-local `skills/` folder it does not already share, or a location no container
covers. Then the `references:` entry is the edit, still data and still no rebuild, because the name is
resolved by the source when the spec is ingested. A name nothing carries resolves to nothing, and the
source then refuses the definitions that asked for it, naming it.

## What this folder is called

The folder is `skill-first-agent`, and the seven manifests carry the shorter stem `skill-first-`, so a run
report names `skill-first-verify` for the definition authored at `verify/`: the deployed name is the
manifest's, not the folder's. The folder was `skill-interpreter` until 2026-11-29, which is why dated
receipts older than that name the old path.
