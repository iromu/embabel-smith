# Embabel example repositories, as agent specs

One folder per agent example from an Embabel organisation repository, converted under the authoring
contract in [`embabel-examples/AUTHORING.md`](embabel-examples/AUTHORING.md): a `BLUEPRINT.md`
recording what the source does and what the conversion loses, and a pack the no-code runtime
ingests without compiling.

`embabel-examples/` is the corpus from
[`embabel/embabel-agent-examples`](https://github.com/embabel/embabel-agent-examples) — 15 packs,
one per example, with its own tracking table in its README. The folders beside it are repositories
outside that one:

| Folder | Source | What the pack is |
| --- | --- | --- |
| `decker/` | [`embabel/decker`](https://github.com/embabel/decker) at `71ad073` — the Presentation Maker Agent | `decker/decker/` — five steps from `UserInput` to `presentationProduced` → `SlideDeck`; the GraphViz diagram expansion and the Marp CLI conversion are deterministic and not carried, so the goal ends at the deck |
| `prepper/` | [`embabel/prepper`](https://github.com/embabel/prepper) at `a2f9dd8` — the Meeting Prep Agent | `prepper/prepper/` — five steps from `UserInput` to `briefingProduced` → `Briefing`, with three script skills (`web-search`, `wikipedia`, `linkedin`) in place of the upstream MCP gateway tools |

## Running and checking

A folder source names the folder that *contains* the packs, so one pack is
`--source folder:examples/embabel/prepper` — pointing at `prepper/prepper` itself resolves zero
packs. Run commands are in [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md).

Script skills execute only where a script engine is selected:
`embabel-smith.tools.scripts.engine=process` runs them as a spawned `node`; the default `none` offers no
script tool, and the research step's prompt says what to record when none is offered.

Validate with the examples tree's checker, which takes any tree:

```bash
./examples/embabel/embabel-examples/check-specs.sh examples/embabel
```
