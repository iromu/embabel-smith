# AGENTS.md

Guidance for AI agents working on this project.

---
## Working Principles

### Simplicity First

**Minimum code that solves the problem. Nothing speculative.**
**(This is the principle we care about most.)**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes,
simplify.

### Comments Say Only the Non-obvious Why

**One short line, in every file type — Java, YAML, XML, workflows, Dockerfiles, shell.**

- Names, keys and values carry the meaning; never restate what the line beside the comment already says.
- Keep: a hidden constraint, an invariant, a workaround for a specific bug, a knob that turns out to be inert.
- Drop: narration, history, measured numbers and timings, log or error text, "verified on <date>",
  tutorials about a tool, and background that already has a `docs/` page.
- A paragraph inside a config file is documentation in the wrong place. It belongs in `docs/`, where it
  has one register and one owner; the config keeps the one line that stops someone making the mistake.

---

## Subagent Delegation

Use specialized subagents when they are available and the task
has independently parallelizable work.

Delegate bounded investigations or implementations with clear
ownership. Review all delegated changes before accepting them.

Do not introduce delegation overhead for simple, focused tasks.

---

## What to Read First
0. `graphify-out/graph.json` Before grepping, globbing, or reading raw source files to answer architecture, dependency, or "how does X work" questions, check if `graphify-out/graph.json` exists.
1. `README.md` — short introduction: what the project does, what ships, one command to run it
2. `.wiki/index.md` — wiki with all the knowledge you need to know
3. `docs/index.md` — the durable reference; one page per durable concern
   (architecture, spec format, sources, runtime, builder, studio, improvement loop,
   POC evidence, backlog, and the run commands). Read the README for orientation, then here:
   the README is an overview and deliberately holds no detail.
4. The OpenSpec planning trees are retired — `openspec/` holds only `config.yaml` and two
   placeholders, and every folded capability lives in `docs/`. Plain `openspec archive` refills the
   trees by design, so a purge recurs; the account and the check are in `docs/evidence/backlog.md`
   §Re-creating a planning change.

---

## graphify
This project has a knowledge graph at `graphify-out/` with god nodes, community structure, and cross-file relationships.

Rules:
- Read `graphify-out/GRAPH_REPORT.md` before reading source files, running searches, or answering codebase questions — when it exists; `graphify-out/` is gitignored, so a fresh clone has none until `graphify update .` builds one.
- Use CLI commands like `graphify query`, `graphify path`, or `graphify explain` for cross-module relationship questions.
- Update the graph with `graphify update .` after modifying code.

---

## Project organisation

The repository describes three distinct responsibilities:
1. Builder: generates, evaluates and publishes agent specifications.
2. Runtime: loads specifications and executes plans without compilation.
3. Studio: provides the interface for authoring, operating and inspecting agents.

### Internal package organisation
- Avoid organising Java packages exclusively by technical layer (controller, service, repository).
- Prefer feature-oriented packages with clear boundaries.

### Maven module organisation
Make the Maven structure reflect architectural responsibilities.

One important distinction: keep the specification format independent of the builder, studio and runtimes. All should consume the same format contracts.

### Shared contracts

When two product modules need one type, it moves down to a shared contract module — `spec`,
`trace`, `model-endpoints` — rather than becoming an edge between them; the builder and the
runtime are siblings in both directions. Details: `docs/architecture/modules.md`.

### Organise documentation around concepts
Make its navigation more explicitly task-oriented.

| Directory | Contents |
|-----------|----------|
| architecture/ | System architecture, boundaries, lifecycle |
| concepts/ | Agent specs, skills, goals, actions, planning |
| guides/ | Build an agent, compose agents, publish |
| reference/ | YAML schema, CLI, APIs, configuration |
| decisions/ | Architecture Decision Records |
| evidence/ | Backlog, blockers, what is still open |
| research/ | Design inquiry and how we got here |
