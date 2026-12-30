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
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecToolGroupsTest.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecMcpJsonTest.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecSubagentTest.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecFormStepTest.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/validation/AgentSpecTypeDuplicationTest.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/SubagentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/FormStepSpec.java"
  - "docs/concepts/presentation-declaration.md"
updated_at: "2026-12-30"
---

# Validation issue codes

`AgentSpecValidator` (in `spec-format`) is the format's structural gate. Every POC that touches an
agent spec runs it before ingesting, building, or writing one. See [[agent-spec-format]] for what
the checks mean and [[validate-before-write]] for why the builder depends on it.

## What it checks

`validate(Path)` runs the check groups — the sequence is the method body itself
(`validate(Path)` at `AgentSpecValidator.java:282`, `validate(AgentSpec)` at `:325`; the class
javadoc is one line, and the checks are what the two `validate` overloads hold):

1. **Layout** — `manifest.yml`, `goal.yml`, a non-empty `steps/`, and a `types/` directory.
2. **Skill folders** — an optional `skills/`, each entry a folder carrying `SKILL.md`.
3. **Exported goal** — exactly one goal, and it is `export: true`.
4. **Prompt references resolve** — every `{{var}}` / `{{var.prop}}` is bound by a declared input type.
5. **Type references resolve** — every type name used is framework-provided or in `types/`.
6. **Declared references resolve** — a step's `references` entries name a carried skill or a
   declaration one of the specification's steps carries inline, and each declaration is buildable: known
   kind, present path, a name that sanitizes to a usable tool prefix, and one way of being declared
   across the specification.
7. **Step keys are keys the format has** — step files are read as written, so a key the format does
   not implement is named rather than silently dropped.
8. **The optional declaration files outlive a deploy, not a rewrite** — `tool-groups.yml` and
   `mcp.json` each fire a preservation advisory: the writer emits `manifest.yml`, `goal.yml`, the
   optional `a2ui.yml`, `steps/` and `types/` only. Reference declarations are not in this group —
   they ride in the step files, which the writer emits.
9. **A `tool-groups.yml` declares what the runtime registers** — only keys the format implements,
   every group naming a role and listing at least one tool, every value the shape the runtime
   registers groups from.
10. **An `mcp.json` declares what the runtime connects** — only keys the format implements, every
    server named, carrying a transport the format connects (`stdio` or `http`) and that transport's
    required field, with keys of the other transport refused.
11. **Declared inputs reach the model** — an action must interpolate at least one declared input.
12. **A guardrail declaration names owned values, and the manifest's keys are owned** — every
    `guardrails` entry at both scopes names a `kind`, `target`, `concern` and (when declared)
    `severity` the format owns, carries no key the format does not implement, and `manifest.yml`
    carries only the keys the format writes.
13. **A name is a single safe segment** — the manifest, process, step, form or type `name` becomes
    a file or directory name on disk, so a name carrying a path separator or spelling `.`/`..` is
    refused (`UNSAFE_NAME`) — the name is model output or an unauthenticated HTTP body.

## Severity: what blocks and what only reports

A `ValidationIssue` is a 4-component record `(code, message, location, severity)`
(`ValidationIssue.java:13`); `Severity` is `ERROR` or `ADVISORY` (`:18`), with `advisory(...)` the
factory for the soft kind (`:59`) and `isError()` the discriminator (`:67`).
`ValidationResult.isValid()` is the **absence of errors**, not the absence of findings (`:25`), with
`errors()` at `:37` and `advisories()` at `:45`. An advisory does not block a build: the specification deploys
unchanged and the statement is there for a reader asking why something did not happen.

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
| `PROMPT_IGNORES_DECLARED_INPUT` | error | declared inputs, none interpolated (`:1573`) |
| `PARSE_ERROR` | error | the specification, `tool-groups.yml` or `mcp.json` failed to parse (`:300`, `:712`, `:841`); a `guardrails` entry missing `kind`, `target` or `concern` fails the parse into a `GuardrailSpec` the same way |
| `SKILL_MISSING_DEFINITION` | error | a `skills/` folder carries no `SKILL.md` (`:457`) |
| `UNSAFE_NAME` | error | a name the specification gives itself — manifest, process, step, form or type — is not a single safe segment: it carries a path separator or spells `.`/`..`, and the name becomes a directory entry on disk (`:372`) |
| `REFERENCE_UNNAMED` | error | a declared `references:` entry has no name, so no step can ask for it (`:571`) |
| `REFERENCE_UNKNOWN_KIND` | error | kind outside `skills` \| `directory` \| `document` \| `brief` (`:582`) |
| `REFERENCE_MISSING_PATH` | error | a path-backed kind declares no path, or points at one the specification lacks (`:590`, `:595`) |
| `REFERENCE_SCRIPTS_UNSUPPORTED` | error | `scripts: true` on a kind that hands out no script tools (`:602`) |
| `REFERENCE_UNFOLDING_UNSUPPORTED` | error | `unfolding: true` on a kind that lists no tools to fold (`:607`) |
| `REFERENCE_UNUSABLE_NAME` | error | the name sanitizes to something that cannot be a tool prefix (`:615`) |
| `REFERENCE_PREFIX_COLLISION` | error | two references sanitize to one prefix, so tools would overwrite (`:626`) |
| `REFERENCE_CONFLICT` | error | one name declared differently by two steps, so the runtime would construct one reference and let the other overwrite it in silence (`:636`) |
| `DANGLING_REFERENCE` | error | a step's `references` names nothing the specification carries (`:1210`) |
| `SUBAGENT_UNNAMED` | error | an action declares a subagent with no name, so no agent can answer it (`:1238`) |
| `DANGLING_SUBAGENT` | error | an action names a subagent no agent the deploy answers; the message lists the names it knows (`:1270`) |
| `DANGLING_TOOL` | error | an action names a tool the deploy offers none under (`:1281`) |
| `FORM_OUTPUT_TYPE_MISSING` | error | a form step declares no output type; a form renders the controls of the type it declares (`:1353`) |
| `UNKNOWN_STEP_KEY` | error | a step key the format does not implement — including a `presentation` key left in `goal.yml` or a step file (`:1074`) |
| `PRESENTATION_UNKNOWN_FLOW` | error | the specification's `a2ui.yml` declares no flow, or one outside the owned set `{detail, list, compare, form, timeline}` (`:1378`, `:1383`) |
| `PRESENTATION_DANGLING_BINDING` | error | a presentation binding names a type that is neither framework-provided nor declared in `types/` (`:1391`) |
| `PRESENTATION_UNKNOWN_KEY` | error | a top-level key beyond `flow`, `bindings` and `response` written in `a2ui.yml` (`:1110`) |
| `PRESENTATION_UNKNOWN_WIDGET` | error | a `response` mapping names a widget outside `{text, code, graph}` (`:1424`) |
| `PRESENTATION_UNKNOWN_CHART_KIND` | error | a `response` entry names a chart `kind` outside `{auto, bar, line, pie}`, or sets `kind` on a non-graph widget (`:1432`) |
| `PRESENTATION_DANGLING_RESPONSE_FIELD` | error | a `response` key is not a property of the goal's output type when that type is declared in `types/` (`:1441`) |
| `TOOL_GROUPS_UNKNOWN_KEY` | error | a `tool-groups.yml` key outside the implemented set — `includes`/`excludes`/`version`/`lazyInit` at the root, `description`/`provider`/`tools` in a group (`:722`, `:779`) |
| `TOOL_GROUPS_MALFORMED` | error | a `tool-groups.yml` value not the shape the runtime registers groups from (`:736` ff.) |
| `TOOL_GROUPS_GROUP_UNNAMED` | error | a group carries no role, so no step can name it (`:766`) |
| `TOOL_GROUPS_NO_TOOLS` | error | a group lists no tools — it would answer its role with nothing for a step to call (`:804`) |
| `MCP_SERVERS_UNKNOWN_KEY` | error | an `mcp.json` key outside the implemented set, root or server entry (`:851`, `:888`) |
| `MCP_SERVERS_SERVER_UNNAMED` | error | a server carries no name, so no client can name it (`:875`) |
| `MCP_SERVERS_UNKNOWN_TYPE` | error | a server's `type` is outside the transports the format connects, `stdio` and `http` (`:897`) |
| `MCP_SERVERS_NO_COMMAND` / `_NO_URL` | error | the transport's required field is missing — `command` for `stdio`, `url` for `http` (`:907`) |
| `MCP_SERVERS_MALFORMED` | error | a value not the shape the runtime builds transports from, or a key of the other transport declared on a server (`:865`, `:912` ff.) |
| `MANIFEST_UNKNOWN_KEY` | error | `manifest.yml` carries a key the format does not write — a misspelled `guardrail:` would be databound away in silence while reading as configured (`:1146`) |
| `GUARDRAIL_UNKNOWN_KEY` | error | a `guardrails` entry carries a key the format does not implement, at either scope — the parsed model cannot answer this, so the declaration is inspected as written (`:1177`) |
| `GUARDRAIL_UNKNOWN_KIND` / `_TARGET` / `_CONCERN` / `_SEVERITY` | error | a `guardrails` entry's `kind`, `target`, `concern` or declared `severity` is outside the owned sets — severities matched case-sensitively, so a lowercase `critical` is refused rather than read as non-blocking (`:1463`–`:1480`) |
| `KEY_NOT_PRESERVED_ON_REWRITE` | **advisory** | `export` on an action step: honored at deploy through verbatim staging, dropped by the writer (`:1069`) — `llm`, `tools` and `subagents` are model fields the writer emits now, so they no longer fire it |
| `TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE` | **advisory** | the specification carries `tool-groups.yml`, which a rewrite drops (`:813`) |
| `MCP_FILE_NOT_PRESERVED_ON_REWRITE` | **advisory** | the specification carries `mcp.json`, which a rewrite drops (`:962`) |
| `KEY_INERT_ON_GOAL`, `REFERENCES_INERT_ON_GOAL` | **advisory** | `goal.yml` carries an action-only key (`:1061`) |

## Subagents, tools and form steps

The handoff-gap wave added three composition kinds to the format: an action step's `subagents` list
(`SubagentSpec`: a `name` the deploy resolves the agent by and an optional `consuming` input type),
its `tools` list (names the deploy must offer under), and the specification-level `formSteps` (`FormStepSpec`:
`stepType`, `name`, `description`, `instruction`, `outputTypeName` — a smith kind the upstream reader
does not know, so its declared key set is also its upstream set). The checks: a subagent with no name
(`SUBAGENT_UNNAMED`); a subagent or tool name no agent the deploy answers (`DANGLING_SUBAGENT`,
`DANGLING_TOOL` — both silent where no vocabulary was given, since a single-agent spec names neither);
a form step with no output type (`FORM_OUTPUT_TYPE_MISSING`) or one nothing declares
(`DANGLING_TYPE_REF`). A form step is exempt from the prompt checks — it declares an instruction, not
a prompt — and an action key written on a form step is refused as `UNKNOWN_STEP_KEY`. All three are
model fields the writer emits (`ActionStepSpec` carries `llm`, `tools`, `subagents`; `AgentSpec`
carries `formSteps`), which is why `KEY_NOT_PRESERVED_ON_REWRITE` now fires on `export` alone.
`AgentSpecSubagentTest`, `AgentSpecFormStepTest` and `AgentSpecTypeDuplicationTest` pin the groups;
the last walks the repository's own `agent-specs/types/` trees and requires every type declared twice
to be declared identically.

## Framework types

These built-in Embabel types need not be declared in `types/` (from
`AgentSpecValidator.defaultFrameworkTypes()`): `UserInput`, `SystemInput`, `BackgroundMessage`,
`AssistantMessage` — each accepted by short name or fully-qualified name
(e.g. `com.embabel.agent.domain.io.UserInput`).

## The presentation declaration

The six `PRESENTATION_*` error codes above check the specification's optional `a2ui.yml` (the declaration
the A2UI surface renders — [[a2ui-surface]]; the format's statement is
`docs/concepts/presentation-declaration.md`). The properties of the checks worth knowing beyond the
code list:

- **The accepted flow set is the set the surface renders.** `PRESENTATION_FLOWS`
  (`AgentSpecValidator.java:183`) is `{detail, list, compare, form, timeline}` — a specification naming a
  flow the emitter does not render is refused at validation instead of deploying into a run-time
  failure. The set is centrally owned: a specification names one and never defines one.
- **`a2ui.yml` is read as written for the unknown-key check.** The databind layer drops an unknown
  key in silence while the declaration still takes effect — so the file is read as a plain map and
  its top-level keys compared against `{flow, bindings, response}` (`PRESENTATION_UNKNOWN_KEY`,
  the set at `:207`). Keys under `bindings` and `response` are checked by their own rules, so the
  top-level check never looks inside them. A specification without the file declares nothing and renders
  through the default, so nothing fires for it.
- **A binding resolves like a prompt variable.** Every binding value must resolve to a
  framework-provided type or a type declared in `types/`
  (`PRESENTATION_DANGLING_BINDING`).
- **The response mapping resolves like the bindings.** Its widget names come from the owned set
  `{text, code, graph}` (`:191`) and its chart kinds from `{auto, bar, line, pie}` (`:199`); a
  `kind` on a non-graph widget is refused with the same code as an unknown kind. A response key
  must be a property of the goal's output type when that type is declared in `types/`
  (`PRESENTATION_DANGLING_RESPONSE_FIELD`) — the mapping is checked against the answer it presents,
  not against free text.

The writer owns the file the way it owns `steps/`: it writes `a2ui.yml` when the specification carries a
declaration and deletes it when the specification carries none, so a rewrite states exactly what the model
holds and no advisory is needed. A `presentation` key written in `goal.yml` or in any step file is
refused as `UNKNOWN_STEP_KEY` — the format has no presentation key anywhere.

`AgentSpecPresentationTest` pins the group end to end: the round-trip with and without a declaration,
the rewrite dropping a declaration the specification no longer carries, each refusal with its own code
(including `compare` and `timeline` by name), the unknown-key refusal against the file, and the
refusal of a `presentation` key left in `goal.yml` or written on a step.

## The two declaration files

The `TOOL_GROUPS_*` codes check the optional `tool-groups.yml` and the `MCP_SERVERS_*` codes the
optional `mcp.json` ([[agent-spec-format]]). Both files are read as plain maps for the unknown-key
check, so a key the format does not implement is named rather than databound away.

- **`tool-groups.yml`** may carry `includes`, `excludes`, `version`, `lazyInit` at the root
  (`TOOL_GROUP_FILE_KEYS`), and a group declaration may carry `description`, `provider`, `tools`.
  A group without a role cannot be named by a step (`TOOL_GROUPS_GROUP_UNNAMED`); a group without
  tools would answer its role with nothing (`TOOL_GROUPS_NO_TOOLS`).
- **`mcp.json`** carries the one root key `mcpServers`; a server entry may carry `type`, `command`,
  `args`, `env`, `url`, `headers`, `enabled`. The transports are `stdio` (taking `command`, `args`,
  `env`) and `http` (taking `url`, `headers`); a key declared on the wrong transport is refused with
  `MCP_SERVERS_MALFORMED`. `cwd` — which the community proposal carries — is deliberately outside
  the implemented set: the runtime's stdio transport takes command, args and env and has no
  working-directory knob, so the key would read as a control configured while doing nothing.

`AgentSpecToolGroupsTest` and `AgentSpecMcpJsonTest` pin the two groups; the boot side is pinned by
`ResolvedToolGroupsIT` and `DeclaredMcpServersIT` in `runtime-common`.

## Guardrails and safe names

The `GUARDRAIL_*` and `MANIFEST_UNKNOWN_KEY` codes check the `guardrails` declarations at both
scopes and the manifest's own keys ([[agent-spec-format]] §Guardrails, [[output-guardrails]]). The
parsed model cannot answer the unknown-key question — the databind layer dropped the misspelled key
in silence — so `manifest.yml` and each `guardrails` entry are inspected as written, the way the
declaration-file checks inspect their files: `DECLARED_MANIFEST_KEYS` (`:174`) and
`DECLARED_GUARDRAIL_KEYS` (`:233`) are the owned sets, and `checkGuardrailFileKeys` (`:1164`) names
every key outside them. Severities are matched case-sensitively, so a lowercase `critical` is
refused rather than read as non-blocking. `UNSAFE_NAME` is the name-side sibling: the manifest,
process, step, form or type `name` becomes a file or directory name on disk, and a spec-declared
name is model output or an unauthenticated HTTP body, so a name that is not a single safe segment —
no path separator, not `.` or `..` — is refused at the build gate before any writer can act on it
(`SpecPaths` in `specformat/io` carries the containment rule the writers enforce). `AgentSpecValidatorTest`
and `AgentSpecStepKeyTest` pin the group; the runtime seams that enforce what these codes let
through are in [[output-guardrails]].

Note: `GUARDRAIL_UNKNOWN_KEY` is emitted by the validator but not yet listed in
`docs/reference/spec-format.md`'s issue-code list — a documentation gap in the repo, reported as
ingest follow-up, not a wiki invention.

## Type names are compared by short name

Wherever a type is resolved — a step's input/output, a goal's output, a presentation binding — the
validator accepts the **short name** as well as the fully-qualified one: `resolves()`
(`AgentSpecValidator.java:1489`, with `shortName()` at `:1581`) matches a declared type by its
simple name, so a binding or step written `TopicBrief` resolves the specification's declared `TopicBrief`,
and the two spellings of a framework type — `UserInput` and
`com.embabel.agent.domain.io.UserInput` — are the same framework type. A specification that names its entry
type by the simple name validates —
`CompositionWiringTest` in `poc/poc-6-agent-spec-composition` asserts the wiring on exactly that
spelling, and `AgentSpecPresentationTest.acceptsABindingToADeclaredTypeAndAFrameworkType` pins the
binding side.

## How to read a failure

When a POC throws "agent specification '<name>' failed validation: …", the `ValidationIssue` list names the `code` and
the offending value/file. Fix the specification (data) first; only change the format contract if the specification is
genuinely well-formed. A specification that is *valid but carries advisories* is a different question — read
the advisory text, because it says something about the specification that no error will. Behaviour is pinned
by `AgentSpecValidatorTest`, plus `AgentSpecSpecReferenceTest`, `AgentSpecSkillReferenceTest`,
`AgentSpecStepKeyTest`, `AgentSpecPresentationTest`, `AgentSpecToolGroupsTest`, `AgentSpecMcpJsonTest`,
`AgentSpecSubagentTest`, `AgentSpecFormStepTest` and `MultiAgentSpecValidatorTest` for the newer groups,
and `AgentSpecValidatorTest` for the guardrail and safe-name groups.
The response-field check resolves a goal output declared only by its **short name** through the same
retry (`refusesAResponseFieldWhenTheGoalOutputIsDeclaredOnlyByItsShortName`), the MCP malformation
check names four shapes — args, env value, enabled, and a headers value that is not a string — and
the shared-type count reads the **production** side of a hand-off: a type produced by one agent's step
and consumed by a sibling counts as shared even when the producer never takes it as an input.
