---
name: spec-diagram
description: >-
  Renders an agent specification — or a multi-agent specification, merged across its agents —
  as a mermaid flowchart in the studio's graph language: agent, step, type, entry, skill and
  goal nodes wired by type name, with the kind-hue palette as classDefs. Use when a README or
  doc page needs to show a specification the way the studio canvas draws it. Do NOT use for
  live run graphs.
metadata:
  author: "Iván Rodríguez Murillo <wantez@gmail.com>"
  version: 1.0.0
  tags: [mermaid, agent-spec, diagram, readme]
---

# spec-diagram

The script `scripts/render-spec-diagram.js` turns one agent specification into a mermaid
`flowchart LR` block. It mirrors the studio's `specToGraph`: the spec's agent node plans each
step over a dashed plan edge, domain types are their own nodes wired by type name, a framework
type a step reads and no step produces is an entry node, referenced skills hang off the steps
that read them, and the goal hangs off the type carrying its output type. Node colours are the
studio's kind hues (`--k-agent`, `--k-step`, `--k-type`, `--k-entry`, `--k-skill`, `--k-goal`)
as `classDef` fills and strokes, each fill a dark tint of its border; edge strokes follow the
port colours. An input carrying an `agents` array is a multi-agent specification and is drawn
merged, mirroring the studio's `multiAgentSpecToGraph`: every member's agent and its steps,
type names shared across agent boundaries so a hand-off type is one node fed by one member and
read by another, and each member's goal hanging off the type carrying its output.

## Instructions

- Read the specification directory: `manifest.yml`, `goal.yml`, `steps/*.yml`, `types/*.yml`
  for one agent specification; `agents.yml` plus one directory per agent for a multi-agent
  specification.
- Build the stdin JSON named below — the names the graph draws and nothing else, so a prompt or
  a type body never reaches the guest. A multi-agent input carries its agents under `agents`.
- Run `scripts/render-spec-diagram.js` with that JSON on stdin; the mermaid block leaves on
  stdout. On GraalJS the JSON arrives as the `stdin` binding, on Node as fd 0.
- Insert the block between the `<!-- spec-diagram:start -->` and `<!-- spec-diagram:end -->`
  markers of the spec's `README.md`; create the README when the directory has none. For a
  multi-agent specification the merged block goes in the directory's own README and each agent's
  own graph in that agent directory's README, created when it has none.
- On a non-zero exit or an empty stdout, report the script's stderr and write nothing — a half
  diagram in a README is worse than none.

## Examples

```console
$ printf '%s' "$SPEC_JSON" | node scripts/render-spec-diagram.js
flowchart LR
    agent_autoOntology("auto-ontology")
    step_answerQuestion("answerQuestion")
    entry_UserInput("UserInput")
    type_OntologyAnswer("OntologyAnswer")
    goal_ontologyQuestionAnswered("ontologyQuestionAnswered")
    agent_autoOntology -.-> step_answerQuestion
    entry_UserInput --> step_answerQuestion
    step_answerQuestion --> type_OntologyAnswer
    type_OntologyAnswer --> goal_ontologyQuestionAnswered
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    ...
```

The stdin shape:

```json
{
  "name": "auto-ontology",
  "version": "1.0.0",
  "defaultPlanner": "GOAP",
  "sampleInput": "…",
  "goal": { "name": "…", "description": "…", "outputTypeName": "OntologyAnswer", "export": true },
  "steps": [
    { "name": "…", "description": "…", "inputTypeNames": ["UserInput"],
      "outputTypeName": "OntologyAnswer", "references": [], "toolGroups": ["auto-ontology"] }
  ],
  "types": [{ "name": "OntologyAnswer", "description": "…" }]
}
```

## Available Scripts

| Script | What it does |
| --- | --- |
| `scripts/render-spec-diagram.js` | Reads the specification JSON on stdin and prints the mermaid `flowchart LR` block with the kind-hue classDefs; plain JavaScript, no host APIs beyond the `stdin` binding, so GraalJS and Node run it alike |

## Limitations

- A directory carrying neither `manifest.yml` nor `agents.yml` — a skills-only folder — is
  refused: there is no specification to draw.
- Node labels are the spec's own names — descriptions stay in the README prose, not on the
  graph.
