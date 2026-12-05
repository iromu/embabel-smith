---
title: "Validation issue codes"
type: "reference"
status: "active"
language: "default"
source_paths:
  - "smith-common/src/main/java/com/embabel/smith/common/validation/AgentSpecValidator.java"
  - "smith-common/src/main/java/com/embabel/smith/common/validation/ValidationIssue.java"
  - "smith-common/src/main/java/com/embabel/smith/common/validation/ValidationResult.java"
  - "smith-common/src/test/java/com/embabel/smith/common/validation/AgentSpecValidatorTest.java"
updated_at: "2026-12-04"
---

# Validation issue codes

`AgentSpecValidator` (in `smith-common`) is the format's structural gate. Every POC that touches an
agent spec runs it before ingesting, building, or writing one. See [[agent-spec-format]] for what
the checks mean and [[validate-before-write]] for why the builder depends on it.

## What it checks

`validate(Path)` runs nine check groups — the list is the class javadoc
(`AgentSpecValidator.java:38-66`):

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
   `goal.yml`, `steps/` and `types/` only.
9. **Declared inputs reach the model** — an action must interpolate at least one declared input.

## Severity: what blocks and what only reports

A `ValidationIssue` is a 4-component record `(code, message, location, severity)`
(`ValidationIssue.java:21-38`); `Severity` is `ERROR` or `ADVISORY`, defaulting to `ERROR`.
`ValidationResult.isValid()` is the **absence of errors**, not the absence of findings
(`ValidationResult.java:16,33-35`), with `errors()` and `advisories()` at `:45-57`. An advisory does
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
| `PROMPT_IGNORES_DECLARED_INPUT` | error | declared inputs, none interpolated (`:828`) |
| `PARSE_ERROR` | error | the pack, or `references.yml`, failed to parse (`:421`) |
| `SKILL_MISSING_DEFINITION` | error | a `skills/` folder carries no `SKILL.md` (`:326`) |
| `REFERENCE_UNNAMED` | error | a `references.yml` entry has no name, so no step can ask for it (`:432`) |
| `REFERENCE_UNKNOWN_KIND` | error | kind outside `skills` \| `directory` \| `document` \| `brief` (`:439`) |
| `REFERENCE_MISSING_PATH` | error | a path-backed kind declares no path, or points at one the pack lacks (`:447`, `:452`) |
| `REFERENCE_SCRIPTS_UNSUPPORTED` | error | `scripts: true` on a kind that hands out no script tools (`:458`) |
| `REFERENCE_UNFOLDING_UNSUPPORTED` | error | `unfolding: true` on a kind that lists no tools to fold (`:463`) |
| `REFERENCE_UNUSABLE_NAME` | error | the name sanitizes to something that cannot be a tool prefix (`:471`) |
| `REFERENCE_PREFIX_COLLISION` | error | two references sanitize to one prefix, so tools would overwrite (`:477`) |
| `DANGLING_REFERENCE` | error | a step's `references` names nothing the pack carries (`:696`) |
| `UNKNOWN_STEP_KEY` | error | a step key the format does not implement (`:657`) |
| `KEY_NOT_PRESERVED_ON_REWRITE` | **advisory** | `llm`, `tools`, `export`: honored at deploy, dropped by the writer (`:652`) |
| `REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` | **advisory** | the pack carries `references.yml`, which a rewrite drops (`:554`) |
| `KEY_INERT_ON_GOAL`, `REFERENCES_INERT_ON_GOAL` | **advisory** | `goal.yml` carries an action-only key (`:644`) |

## Framework types

These built-in Embabel types need not be declared in `types/` (from
`AgentSpecValidator.defaultFrameworkTypes()`): `UserInput`, `SystemInput`, `BackgroundMessage`,
`AssistantMessage` — each accepted by short name or fully-qualified name
(e.g. `com.embabel.agent.domain.io.UserInput`).

## How to read a failure

When a POC throws "Spec-pack failed validation: …", the `ValidationIssue` list names the `code` and
the offending value/file. Fix the pack (data) first; only change the format contract if the pack is
genuinely well-formed. A pack that is *valid but carries advisories* is a different question — read
the advisory text, because it says something about the pack that no error will. Behaviour is pinned
by `AgentSpecValidatorTest`, plus `AgentSpecPackReferenceTest`, `AgentSpecSkillReferenceTest` and
`AgentSpecStepKeyTest` for the newer groups.
