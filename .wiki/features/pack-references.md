---
title: "Pack references and skill-first packs"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ActionStepSpec.java
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ReferenceAwareStepSpecRepository.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/PackReferences.java
  - modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/PackContentHasher.java
  - agent-specs/skill-first-agent
  - agent-specs/reference-heavy
updated_at: "2026-12-21"
---
# Pack references and skill-first packs

A step can point at another pack's capabilities instead of restating them. This is how one pack
borrows a skill folder, a directory of documents, or a brief — without importing code.

Two pieces carry it. A step declares `references:` by name (`ActionStepSpec.java:28`, the 14th
component; a compatibility constructor keeps the earlier call sites compiling). The pack's
`references.yml` says what each name means, with a kind of `skills`, `directory`, `document` or
`brief`. At deploy, `ReferenceAwareStepSpecRepository` resolves each name through `PackReferences.java`,
which owns the vocabulary: the file name (`REFERENCES_FILE`, `:33`), the two reference forms
(`DIRECT` `:36`, `FACADE` for an unfolding reference `:39`), and the legal kinds (`KINDS`, `:42`).
A separate shared container is loaded beside the pack — `PackSkills.SHARED_REFERENCE_NAME`,
`PackSkills.java:65` — so a pack can inherit a common skills folder without naming it in every step.

## Why a wrapper exists

A deployed `AgentScope` publishes no tool list, and the scope `StepSpecAgentScopeBuilder` builds
carries an empty `availableReferences` — so upstream would resolve each declared reference against
nothing. `ReferenceAwareStepSpecRepository` exists to put the references in front of the step before
upstream looks, and its one-line header comment (`:23`) says plainly that upstream skips an unresolved
reference in silence while this wrapper makes the lookup hit and the miss visible — the assertable
thing offline is the context this class installs. A reference that names no sibling definition does not
resolve, and the miss is recorded for the run report rather than failing the run.

The wrapper carries one container the pack never declares: the runtime's own skills folder
(`embabel-smith.skills-dir`) rides every step as `runtime-skills`, declared or not, unless the pack
already carries that name — the scan and its five location forms belong to the runtime page
([[embabel-smith-runtime]]).

The payoff is [[progressive-disclosure]] with teeth. `agent-specs/reference-heavy` no longer tells
its model in prose to "load only the part you need" — the step declares `references: [domain-guide]`
and `references.yml` binds that name to a directory, so the model gets tools to list and read. The
same mechanism lets a pack be **skill-first**: `agent-specs/skill-first-agent/` holds several packs
(`act/`, `escalate/`, `select/`) whose steps reference shared capabilities rather than embedding
them — `select/steps/select.yml:7` is one such declaration.

## What the validator knows about it

Four check families in `AgentSpecValidator` cover the surface: skill folders (`:324`), pack
references (`:415`), references-file preservation (`:541`), and step file keys (`:830`). The codes
worth knowing are `DANGLING_REFERENCE` (`:970`) for a name nothing binds, `REFERENCE_UNKNOWN_KIND`
(`:454`), `REFERENCE_MISSING_PATH` (`:462`, `:467`), `REFERENCE_UNUSABLE_NAME` (`:486`) and
`REFERENCE_PREFIX_COLLISION` (`:492`) when two references would hand out colliding tool prefixes.
Two switches exist on an entry — `scripts:` and `unfolding:` — and they are refused on kinds that
cannot honour them (`REFERENCE_SCRIPTS_UNSUPPORTED` `:473`, `REFERENCE_UNFOLDING_UNSUPPORTED` `:478`)
rather than ignored.

## The trap: it is not in the model

`references.yml` has no representation in the parsed `AgentSpec`. Nothing reads it into an object,
so the first round-trip that rewrites the pack can drop it. The validator notices and reports the
advisory `REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` (`:545`) — advisory, so it will not stop a
build. Builder-side rewrites do carry it forward deliberately (`AgentSpecNormalizer`,
`DraftToAgentSpec`, the refinement loop and the refiner each pass it through), which is exactly the
kind of thing that silently regresses when a rewrite path is added and forgotten.

Because the model never holds the file, the content hash is the only drift detector that can see it —
so `PackContentHasher.java:43-44` hashes `references.yml`, `tool-groups.yml` and `mcp.json` alongside
the manifest, goal, the optional `a2ui.yml`, steps and types, and the builder's own `SpecContentHash` adds a `|refs:` clause per declaring step
(`lifecycle/SpecContentHash.java:45-48`). A pack whose references changed but whose steps did not is
still a changed pack.

`SkillFirstPackOfflineIT` is the guard that the skill-first packs deploy and resolve offline. The
runtime folder's reach is pinned end to end offline too: `ReferenceAwareStepSpecRepositoryTest`
reads the wrapped step's emit through the platform's own resolved-reference field, and
`RuntimeCoreIT` reports both undeclaring steps of a two-pack ingest attached to `runtime-skills`
(f9ed6976).

## Related

- [[agent-spec-format]] — the directory layout `references.yml` sits in.
- [[validation-codes]] — full code list, with which ones block.
- [[progressive-disclosure]] — the context-bounding idea this implements as a declaration.
- [[skill-output-target]] — where skill folders come from.
- [[embabel-smith-runtime]] — the deploy-time resolution.
- [[spec-sources]] — hashing and drift detection.
