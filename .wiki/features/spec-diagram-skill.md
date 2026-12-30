---
title: "The spec-diagram skill: every specification README carries its own graph"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/builder/builder-common/src/main/resources/skills/spec-diagram/SKILL.md"
  - "modules/builder/builder-common/src/main/resources/skills/spec-diagram/scripts/render-spec-diagram.js"
  - "modules/builder/builder-common/src/main/resources/skills/spec-diagram/spec-diagram-skill-card.md"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/specdiagram/SpecDiagramRenderer.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/specdiagram/SpecDiagramRefresh.java"
  - "modules/builder/builder-cli/src/main/java/org/iromu/embabel/smith/builder/cli/SpecDiagramCommand.java"
  - "agent-specs/explainer/README.md"
  - "agent-specs/coding-agent/README.md"
updated_at: "2026-12-30"
---

# The spec-diagram skill

A specification's README can show the specification the way the studio canvas draws it. The
`spec-diagram` skill — one of the two skills the builder ships in its own resources, beside
[[skill-script-javascript]]'s `skill-card-generator` — renders an agent specification as a mermaid
`flowchart LR`: agent, step, type, entry, skill and goal nodes wired by type name, in the studio's
graph language with the studio's kind hues (`--k-agent`, `--k-step`, `--k-type`, `--k-entry`,
`--k-skill`, `--k-goal`) as `classDef` fills and strokes. A type a step reads and no step produces
becomes an entry node, referenced skills hang off the steps that read them, and the goal hangs off
the type carrying its output type.

**The renderer is a GraalJS script, not Java.** `SpecDiagramRenderer` runs
`scripts/render-spec-diagram.js` through the shared engine ([[skill-scripts-graaljs]]) with the
specification's compact JSON on stdin and takes the mermaid block off stdout. The JSON names the
graph's nodes and nothing else — a prompt or a type body never reaches the guest.

**A multi-agent specification draws merged.** An input carrying an `agents` array mirrors the
studio's `multiAgentSpecToGraph`: every member's agent and its steps, type names shared across
agent boundaries so a hand-off type is one node fed by one member and read by another, each
member's goal hanging off the type carrying its output. `SpecDiagramRefresh` writes the merged
block into the directory's own README and each agent directory's own graph, creating an agent's
README when its directory has none — a composed process gains a README per agent without anyone
writing one by hand.

## The `diagram` command and the README markers

The builder CLI's `diagram` subcommand (`SpecDiagramCommand`, registered in
`EmbabelSmithBuilderApplication`) dispatches on the directory it is given: `manifest.yml` → one
agent specification, `agents.yml` → a multi-agent specification, neither → a usage error, exit 2.
The block lands between `<!-- spec-diagram:start -->` and `<!-- spec-diagram:end -->` markers in the
README, so a refresh replaces the graph and never the prose beside it. Every flat specification in
`agent-specs/` carries one — `explainer/README.md` the single-agent shape, `coding-agent/README.md`
the merged multi-agent graph beside its members' own. On a non-zero exit or an empty stdout the
script's stderr is reported and nothing is written: a half diagram in a README is worse than none.

The skill folder carries a distributable skill card (`spec-diagram-skill-card.md`) — description,
use case, licence, known risks, output shape and version — in the shape
[[skill-script-javascript]]'s `skill-card-generator` renders; the corpus's own skill folders carry
the same card beside them. The format the graph reads is [[agent-spec-format]]; the builder that
publishes the specifications is [[embabel-smith-builder]].
