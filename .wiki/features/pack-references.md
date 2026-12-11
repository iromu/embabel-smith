---
title: "Pack references and skill-first packs"
type: "feature"
status: "active"
language: "default"
source_paths:
  - embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/model/ActionStepSpec.java
  - embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/validation/AgentSpecValidator.java
  - modules/runtime/embabel-smith-runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ReferenceAwareStepSpecRepository.java
  - modules/runtime/embabel-smith-runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/PackReferences.java
  - modules/builder/embabel-smith-specsource/src/main/java/org/iromu/embabel/smith/specsource/PackContentHasher.java
  - agent-specs/skill-first-agent
  - agent-specs/reference-heavy
updated_at: "2026-12-09"
---
# Pack references and skill-first packs

A step can point at another pack's capabilities instead of restating them. This is how one pack
borrows a skill folder, a directory of documents, or a brief — without importing code.

Two pieces carry it. A step declares `references:` by name (`ActionStepSpec.java:51`, the 14th
component; a compatibility constructor keeps the earlier call sites compiling). The pack's
`references.yml` says what each name means, with a kind of `skills`, `directory`, `document` or
`brief`. At deploy, `ReferenceAwareStepSpecRepository` resolves each name through `PackReferences.java`,
which owns the vocabulary: the file name (`REFERENCES_FILE`, `:87`), the two reference forms
(`DIRECT` `:90`, `FACADE` for an unfolding reference `:93`), and the legal kinds (`KINDS`, `:96`).
A separate shared container is loaded beside the pack — `PackSkills.SHARED_REFERENCE_NAME`,
`PackSkills.java:65` — so a pack can inherit a common skills folder without naming it in every step.

## Why a wrapper exists

A deployed `AgentScope` publishes no tool list, and the scope `StepSpecAgentScopeBuilder` builds
carries an empty `availableReferences` — so upstream would resolve each declared reference against
nothing. `ReferenceAwareStepSpecRepository` exists to put the references in front of the step before
upstream looks, and its javadoc (`:29-48`) says plainly that the wrapper is also the only honest
surface: a deployed scope cannot be asked what it offers, so the assertable thing offline is the
context this class installs. A reference that names no sibling definition does not resolve, and the
miss is recorded for the run report rather than failing the run.

The payoff is [[progressive-disclosure]] with teeth. `agent-specs/reference-heavy` no longer tells
its model in prose to "load only the part you need" — the step declares `references: [domain-guide]`
and `references.yml` binds that name to a directory, so the model gets tools to list and read. The
same mechanism lets a pack be **skill-first**: `agent-specs/skill-first-agent/` holds several packs
(`act/`, `escalate/`, `select/`) whose steps reference shared capabilities rather than embedding
them — `select/steps/select.yml:7` is one such declaration.

## What the validator knows about it

Four check families in `AgentSpecValidator` cover the surface: skill folders (`:283`), pack
references (`:400`), references-file preservation (`:550`), and step file keys (`:579`). The codes
worth knowing are `DANGLING_REFERENCE` (`:696`) for a name nothing binds, `REFERENCE_UNKNOWN_KIND`
(`:439`), `REFERENCE_MISSING_PATH` (`:447`, `:452`), `REFERENCE_UNUSABLE_NAME` (`:471`) and
`REFERENCE_PREFIX_COLLISION` (`:477`) when two references would hand out colliding tool prefixes.
Two switches exist on an entry — `scripts:` and `unfolding:` — and they are refused on kinds that
cannot honour them (`REFERENCE_SCRIPTS_UNSUPPORTED` `:458`, `REFERENCE_UNFOLDING_UNSUPPORTED` `:463`)
rather than ignored.

## The trap: it is not in the model

`references.yml` has no representation in the parsed `AgentSpec`. Nothing reads it into an object,
so the first round-trip that rewrites the pack can drop it. The validator notices and reports the
advisory `REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` (`:554`) — advisory, so it will not stop a
build. Builder-side rewrites do carry it forward deliberately (`AgentSpecNormalizer`,
`DraftToAgentSpec`, the refinement loop and the refiner each pass it through), which is exactly the
kind of thing that silently regresses when a rewrite path is added and forgotten.

Because the model never holds the file, the content hash is the only drift detector that can see it —
so `PackContentHasher.java:61` hashes `references.yml` alongside the manifest, goal, the optional
`a2ui.yml`, steps and types, and the builder's own `SpecContentHash` adds a `|refs:` clause per declaring step
(`lifecycle/SpecContentHash.java:58-72`). A pack whose references changed but whose steps did not is
still a changed pack.

`SkillFirstPackOfflineIT` is the guard that the skill-first packs deploy and resolve offline.

## Related

- [[agent-spec-format]] — the directory layout `references.yml` sits in.
- [[validation-codes]] — full code list, with which ones block.
- [[progressive-disclosure]] — the context-bounding idea this implements as a declaration.
- [[skill-output-target]] — where skill folders come from.
- [[embabel-smith-runtime]] — the deploy-time resolution.
- [[spec-sources]] — hashing and drift detection.
