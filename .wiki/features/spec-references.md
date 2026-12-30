---
title: "Specification references and skill-first specifications"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ActionStepSpec.java
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ReferenceSpec.java
  - modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ReferenceAwareStepSpecRepository.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecReferences.java
  - modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/AgentSpecContentHasher.java
  - agent-specs/skill-first-agent
  - agent-specs/reference-heavy
updated_at: "2026-12-23"
---
# Specification references and skill-first specifications

A step can point at another specification's capabilities instead of restating them. This is how one specification
borrows a skill folder, a directory of documents, or a brief — without importing code.

One key carries it: the step's `references:` (`ActionStepSpec.java:28`, the 14th component). An
entry is either a **bare name** — a request for a reference the specification carries automatically, a skill
under its own `skills/` or the folder sharing it — or a **declaration** the step carries itself:
an object with a `name`, a `kind` of `skills`, `directory`, `document` or `brief`, the backing
`path` for the path-backed kinds, and the two switches `scripts` and `unfolding` (`ReferenceSpec`).
The rule for which form a reference takes: every reference the specification does not carry automatically —
every non-skill kind, and a skills folder outside the specification's own `skills/` — is declared; a skill
under the specification's own `skills/` needs no declaration, the bare name alone asks for it. At deploy,
`ReferenceAwareStepSpecRepository` resolves each name through `AgentSpecReferences.java`, which owns
the vocabulary: the two reference forms (`DIRECT` `:33`, `FACADE` for an unfolding reference
`:36`), the kinds it can construct (`KINDS` `:39`), and the path-backed subset of them (`:42`).
A separate shared container is loaded beside the specification — `AgentSpecSkills.SHARED_REFERENCE_NAME`,
`AgentSpecSkills.java:34` — so a specification can inherit a common skills folder without naming it in every
step.

## Why a wrapper exists

A deployed `AgentScope` publishes no tool list, and the scope `StepSpecAgentScopeBuilder` builds
carries an empty `availableReferences` — so upstream would resolve each declared reference against
nothing. `ReferenceAwareStepSpecRepository` exists to put the references in front of the step before
upstream looks, and its one-line header comment (`:23`) says plainly that upstream skips an unresolved
reference in silence while this wrapper makes the lookup hit and the miss visible — the assertable
thing offline is the context this class installs. A reference that names no sibling definition does not
resolve, and the miss is recorded for the run report rather than failing the run.

The wrapper carries one container the specification never declares: the runtime's own skills folder
(`embabel-smith.skills-dir`) rides every step as `runtime-skills` — a step with no `references:`
key at all is offered it just the same — unless the specification already carries that name, where the
specification's copy wins. The scan and its five location forms belong to the runtime page
([[embabel-smith-runtime]]).

The payoff is [[progressive-disclosure]] with teeth. `agent-specs/reference-heavy` no longer tells
its model in prose to "load only the part you need" — the step's `references:` key carries the
declaration itself (`name: domain-guide`, `kind: directory`, `path: references`), so the model gets
tools to list and read. The same mechanism lets a specification be **skill-first**:
`agent-specs/skill-first-agent/` holds several specifications (`act/`, `escalate/`, `select/`) whose steps
reference shared capabilities rather than embedding them — `select/steps/select.yml:7` is one such
declaration, a bare name asking for the folder's own `workspace-inventory` skill.

## What the validator knows about it

The check families in `AgentSpecValidator` that cover the surface: skill folders
(`checkSkillFolders`, `:357`), the declarations the steps carry (`checkAgentSpecReferences` `:457`, with
`checkReferenceDeclaration` `:499` building each entry), and step file keys (`:895`). The codes
worth knowing are `DANGLING_REFERENCE` (`:1059`) for a name nothing binds, `REFERENCE_UNKNOWN_KIND`
(`:515`), `REFERENCE_MISSING_PATH` (`:523`, `:528`), `REFERENCE_UNUSABLE_NAME` (`:548`),
`REFERENCE_PREFIX_COLLISION` (`:559`) when two references would hand out colliding tool prefixes,
and `REFERENCE_CONFLICT` (`:569`) when two steps declare the same name differently — the runtime
would construct one reference and let the other overwrite it in silence; the same name declared
identically by two steps is one reference, not a conflict. Two switches exist on an entry —
`scripts:` and `unfolding:` — and they are refused on kinds that cannot honour them
(`REFERENCE_SCRIPTS_UNSUPPORTED` `:535`, `REFERENCE_UNFOLDING_UNSUPPORTED` `:540`) rather than
ignored.

## The declarations are in the model

The sidecar this page used to describe — a specification's `references.yml`, read by the runtime at run time
and outside the parsed model — is retired (`da69addd`). The declarations ride in the step files,
which the model holds: `ReferenceSpec` is a component of `ActionStepSpec`, the writer emits the key
it parses, and a name-only entry serializes back as the bare name, byte-identically. A studio save
or a builder repair therefore carries every reference forward, and the preservation advisory that
used to warn about the drop (`REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE`) is gone with the file.

The drift detectors see the declarations twice over: the specification content hash hashes the step files
they ride in (`AgentSpecContentHasher.java:43`), and the builder's semantic `SpecContentHash` adds a
`|refs:` clause per declaring step (`lifecycle/SpecContentHash.java:46-49`) that now carries the
whole declaration — name, kind, path and switches — because the model holds it, so a retargeted
path changes the hash too.

`SkillFirstSpecOfflineIT` is the guard that the skill-first specifications deploy and resolve offline. The
runtime folder's reach is pinned end to end offline too: `ReferenceAwareStepSpecRepositoryTest`
reads the wrapped step's emit through the platform's own resolved-reference field, and
`RuntimeCoreIT` reports both undeclaring steps of a two-spec ingest attached to `runtime-skills`
(f9ed6976).

## Related

- [[agent-spec-format]] — the format the declarations ride in.
- [[validation-codes]] — full code list, with which ones block.
- [[progressive-disclosure]] — the context-bounding idea this implements as a declaration.
- [[skill-output-target]] — where skill folders come from.
- [[embabel-smith-runtime]] — the deploy-time resolution.
- [[spec-sources]] — hashing and drift detection.
