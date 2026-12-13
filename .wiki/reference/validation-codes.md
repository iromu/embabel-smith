---
title: "Validation issue codes"
type: "reference"
status: "active"
language: "default"
source_paths:
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/ValidationIssue.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/ValidationResult.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidatorTest.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecPresentationTest.java"
  - "docs/concepts/presentation-declaration.md"
updated_at: "2026-12-12"
---

# Validation issue codes

`AgentSpecValidator` (in `spec-format`) is the format's structural gate. Every POC that touches an
agent spec runs it before ingesting, building, or writing one. See [[agent-spec-format]] for what
the checks mean and [[validate-before-write]] for why the builder depends on it.

## What it checks

`validate(Path)` runs nine check groups — the sequence is the method body itself
(`AgentSpecValidator.java:163-184`; the class javadoc was condensed to one line by the
comment-hygiene sweep, but the checks it named are what the two `validate` overloads hold):

1. **Layout** — `manifest.yml`, `goal.yml`, a non-empty `steps/`, and a `types/` directory.
2. **Skill folders** — an optional `skills/`, each entry a folder carrying `SKILL.md`.
3. **Exported goal** — exactly one goal, and it is `export: true`.
4. **Prompt references resolve** — every `{{var}}` / `{{var.prop}}` is bound by a declared input type.
5. **Type references resolve** — every type name used is framework-provided or in `types/`.
6. **Declared references resolve** — a step's `references` name a carried skill or a
   `references.yml` entry, and each declaration is buildable: known kind, present path, a name that
   sanitizes to a usable tool prefix.
7. **Step keys are keys the format has** — step files are read as written, so a key the format does
   not implement is named rather than silently dropped.
8. **A `references.yml` outlives a deploy, not a rewrite** — the writer emits `manifest.yml`,
   `goal.yml`, the optional `a2ui.yml`, `steps/` and `types/` only.
9. **Declared inputs reach the model** — an action must interpolate at least one declared input.

## Severity: what blocks and what only reports

A `ValidationIssue` is a 4-component record `(code, message, location, severity)`
(`ValidationIssue.java:13-30`); `Severity` is `ERROR` or `ADVISORY`, defaulting to `ERROR`.
`ValidationResult.isValid()` is the **absence of errors**, not the absence of findings
(`ValidationResult.java:15,25-27`), with `errors()` and `advisories()` at `:37-47`. An advisory does
not block a build: the pack deploys unchanged and the statement is there for a reader asking why
something did not happen.

## Issue codes

| Code | Severity | Meaning |
| --- | --- | --- |
| `LAYOUT_MISSING_MANIFEST` / `_GOAL` / `_STEPS` / `_TYPES`, `LAYOUT_EMPTY_STEPS` | error | layout group |
| `GOAL_MISSING` | error | no goal; an agent spec must expose a goal |
| `GOAL_NOT_EXPORTED` | error | `goal.yml` does not declare `export: true` — no callable spec |
| `DANGLING_TYPE_REF` | error | a type is neither framework-provided nor in `types/` |
| `PROMPT_MISSING` | error | an action has no prompt |
| `PROMPT_UNDECLARED_INPUT` | error | a prompt reference is bound by no declared input type |
| `PROMPT_UNKNOWN_PROPERTY` | error | a prompt names a property the dynamic type lacks |
| `PROMPT_IGNORES_DECLARED_INPUT` | error | declared inputs, none interpolated (`:927`) |
| `PARSE_ERROR` | error | the pack, or `references.yml`, failed to parse (`:211`, `:448`) |
| `SKILL_MISSING_DEFINITION` | error | a `skills/` folder carries no `SKILL.md` (`:353`) |
| `REFERENCE_UNNAMED` | error | a `references.yml` entry has no name, so no step can ask for it (`:459`) |
| `REFERENCE_UNKNOWN_KIND` | error | kind outside `skills` \| `directory` \| `document` \| `brief` (`:466`) |
| `REFERENCE_MISSING_PATH` | error | a path-backed kind declares no path, or points at one the pack lacks (`:474`, `:479`) |
| `REFERENCE_SCRIPTS_UNSUPPORTED` | error | `scripts: true` on a kind that hands out no script tools (`:485`) |
| `REFERENCE_UNFOLDING_UNSUPPORTED` | error | `unfolding: true` on a kind that lists no tools to fold (`:490`) |
| `REFERENCE_UNUSABLE_NAME` | error | the name sanitizes to something that cannot be a tool prefix (`:498`) |
| `REFERENCE_PREFIX_COLLISION` | error | two references sanitize to one prefix, so tools would overwrite (`:504`) |
| `DANGLING_REFERENCE` | error | a step's `references` names nothing the pack carries (`:761`) |
| `UNKNOWN_STEP_KEY` | error | a step key the format does not implement — including a `presentation` key left in `goal.yml` or a step file (`:684`) |
| `PRESENTATION_UNKNOWN_FLOW` | error | the pack's `a2ui.yml` declares no flow, or one outside the owned set `{detail, list, compare, form, timeline}` (`:821`, `:826`) |
| `PRESENTATION_DANGLING_BINDING` | error | a presentation binding names a type that is neither framework-provided nor declared in `types/` (`:834`) |
| `PRESENTATION_UNKNOWN_KEY` | error | a top-level key beyond `flow` and `bindings` written in `a2ui.yml` (`:720`) |
| `KEY_NOT_PRESERVED_ON_REWRITE` | **advisory** | `llm`, `tools`, `export`: honored at deploy, dropped by the writer (`:679`) |
| `REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` | **advisory** | the pack carries `references.yml`, which a rewrite drops (`:582`) |
| `KEY_INERT_ON_GOAL`, `REFERENCES_INERT_ON_GOAL` | **advisory** | `goal.yml` carries an action-only key (`:671`) |

## Framework types

These built-in Embabel types need not be declared in `types/` (from
`AgentSpecValidator.defaultFrameworkTypes()`): `UserInput`, `SystemInput`, `BackgroundMessage`,
`AssistantMessage` — each accepted by short name or fully-qualified name
(e.g. `com.embabel.agent.domain.io.UserInput`).

## The presentation declaration

The three `PRESENTATION_*` error codes above check the pack's optional `a2ui.yml` (the declaration
the A2UI surface renders — [[a2ui-surface]]; the format's statement is
`docs/concepts/presentation-declaration.md`). Three properties of the checks are worth knowing
beyond the code list:

- **The accepted flow set is the set the surface renders.** `PRESENTATION_FLOWS`
  (`AgentSpecValidator.java:125`) is `{detail, list, compare, form, timeline}` — a pack naming a
  flow the emitter does not render is refused at validation instead of deploying into a run-time
  failure. The set is centrally owned: a pack names one and never defines one.
- **`a2ui.yml` is read as written for the unknown-key check.** The databind layer drops an unknown
  key in silence while the declaration still takes effect — so the file is read as a plain map and
  its top-level keys compared against `{flow, bindings}` (`PRESENTATION_UNKNOWN_KEY`). Keys under
  `bindings` are free-form binding names, so the check never looks inside them. A pack without the
  file declares nothing and renders through the default, so nothing fires for it.
- **A binding resolves like a prompt variable.** Every binding value must resolve to a
  framework-provided type or a type declared in `types/`
  (`PRESENTATION_DANGLING_BINDING`).

The writer owns the file the way it owns `steps/`: it writes `a2ui.yml` when the pack carries a
declaration and deletes it when the pack carries none, so a rewrite states exactly what the model
holds and no advisory is needed. A `presentation` key written in `goal.yml` or in any step file is
refused as `UNKNOWN_STEP_KEY` — the format has no presentation key anywhere.

`AgentSpecPresentationTest` pins the group end to end: the round-trip with and without a declaration,
the rewrite dropping a declaration the pack no longer carries, each refusal with its own code
(including `compare` and `timeline` by name), the unknown-key refusal against the file, and the
refusal of a `presentation` key left in `goal.yml` or written on a step. Note that the validator's
class javadoc still lists nine check groups and does not name the presentation check — the group's
durable statement is `docs/reference/spec-format.md` §Validation.

## Type names are compared by short name

Wherever a type is resolved — a step's input/output, a goal's output, a presentation binding — the
validator accepts the **short name** as well as the fully-qualified one: `resolves()`
(`AgentSpecValidator.java:716`, with `shortName()` at `:808`) matches a declared type by its
simple name, so a binding or step written `TopicBrief` resolves the pack's declared `TopicBrief`,
and the two spellings of a framework type — `UserInput` and
`com.embabel.agent.domain.io.UserInput` — are the same framework type. A pack that names its entry
type by the simple name validates —
`CompositionWiringTest` in `poc/poc-6-agent-spec-composition` asserts the wiring on exactly that
spelling, and `AgentSpecPresentationTest.acceptsABindingToADeclaredTypeAndAFrameworkType` pins the
binding side.

## How to read a failure

When a POC throws "Spec-pack failed validation: …", the `ValidationIssue` list names the `code` and
the offending value/file. Fix the pack (data) first; only change the format contract if the pack is
genuinely well-formed. A pack that is *valid but carries advisories* is a different question — read
the advisory text, because it says something about the pack that no error will. Behaviour is pinned
by `AgentSpecValidatorTest`, plus `AgentSpecPackReferenceTest`, `AgentSpecSkillReferenceTest`,
`AgentSpecStepKeyTest` and `AgentSpecPresentationTest` for the newer groups.
