---
title: "LLM Role Ontology"
type: "reference"
status: "active"
language: "default"
source_paths:
  - docs/reference/llm-role-ontology.md
  - modules/runtime/runtime-common/src/main/resources/application.yml
  - modules/studio/src/main/resources/application.yml
updated_at: "2026-12-30"
---
# LLM Role Ontology

The ontology is the named vocabulary of **work kinds** that sits between call sites and deployment
configuration. A call site names a **role**; the deployment maps that name onto a model through the
`embabel.models.*` properties. A role name carries a work kind, never a model — the platform
resolves every binding at startup and refuses to boot on a role naming no registered model, so the
ontology is the contract a deployment and a spec author share. Three property families carry it:
`embabel.models.llms` (chat), `embabel.models.decision.roles` and
`embabel.models.classification.roles`, and `embabel.models.embedding-services` (embeddings).

## The chat roles

| Role | What it stands for |
| --- | --- |
| `fast` | high-volume, latency-sensitive calls |
| `reasoning` | deep-reasoning calls |
| `critic` | critique and review passes |
| `planner` | plan construction |
| `router` | routing decisions |
| `ranker` | ranking candidates |
| `extractor` | structured extraction |
| `guard` | output-guard checks |

Each module's `application.yml` scaffolds the eight roles so each follows the default LLM unless its
own `EMBABEL_MODELS_LLM_*` variable names a model — critic and planner ride `reasoning`, router,
ranker, extractor and guard ride `fast` — so a stubbed or one-model deployment wires no roles. The
roles are declared in every module where specs execute (studio, runtime-common, the six served
surfaces); builder-cli declares the chat roles only; the admin server carries no model configuration
at all — it is the fleet viewer and makes no model calls ([[admin-surface]]).

## Where the names are consumed

- **The agent spec** — a step declares the optional `llm:` block, whose `role:` or `model:` key
  says which model kind that step runs with ([[agent-spec-format]]).
- **The studio** — the run pane and the settings rail offer the eight names as the role pin's
  vocabulary, free text allowed; a pinned role stages `llm.role` onto every step of the run, and
  the step inspector edits each step's own role/model/temperature ([[embabel-smith-studio-web]]).
- **The runtime** — resolution order is `modelSelectionCriteria > model > role`: a pinned model
  outranks a pinned role, and a step's own declaration outranks the run's pins. `RuntimeCore.modelNotes`
  reports every override, so the run report names the model or role each step actually ran with
  ([[embabel-smith-runtime]]).

No code in this tree hardcodes the role names. The builder pins its own calls by model
(`AiSpecPromptCaller.pinnedTo`), not by role ([[model-calls-go-through-ai]]).

## Decision, classification and embeddings

`selector` (decision family) and `triage` (classification family) are scoped to one family each — a
binding under `decision.roles` is invisible to a `classifications().byRole(...)` call and vice
versa. No call site in this tree names them yet; the bindings are the contract those call sites
resolve against. `embabel.models.embedding-services.embedder` names the embedding model; studio
declares it and is the only module that does, and studio's retrieval is lexical today, so no consumer
uses the binding yet ([[retrieval-shadowing]]).

The model-name catalog renamed `Qwen-instruct`/`Qwen-thinking` to plain `instruct`/`thinking`
across wiki, docs, fixtures and tests (commit `33157bd9`); see [[model-endpoint]].

Full table with module coverage: `docs/reference/llm-role-ontology.md`.
