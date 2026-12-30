# Agent spec format

The agent-spec format contract: the on-disk YAML format the builder emits and the no-code
runtime ingests with zero compilation. A spec is a directory of pure YAML — plus one optional
JSON file, `mcp.json` — no compiled code, no build step. This module (`spec-format`) owns every
piece of it, and it is framework-free: the only compile dependencies are Jackson's databind and
YAML dataformat, with no Embabel and no Spring. Both producer and consumer depend on this module,
so the format has exactly one owner and one schema both sides check against, and the module's
tests boot nothing and call no model.

| Package | Owns |
|---|---|
| `org.iromu.embabel.smith.specformat.model` | the data model — every record the format carries |
| `org.iromu.embabel.smith.specformat.io` | YAML and JSON (de)serialization |
| `org.iromu.embabel.smith.specformat.validation` | the structural checks |

## The single source of truth

[`docs/reference/spec-format.md`](../../../docs/reference/spec-format.md) is the canonical
reference for the format. It documents every file and every key — its required marker, default,
description and example — every validation code, and the helper files: `tool-groups.yml`,
`mcp.json`, `a2ui.yml`, inline references, guardrails and skills. **This README is a summary;
read that document to author a spec.** It is kept as the single source so the format is described
once, not duplicated here and left to drift.

## The spec on disk

```
<spec>/
  manifest.yml          name, version; optional planner, model, sample-input, guardrails
  goal.yml              the exported goal — the spec's one callable entry point
  steps/<name>.yml      one action or form step per file
  types/<name>.yml      one intermediate pure-data type per file
  a2ui.yml              optional presentation declaration (flow, bindings, response)
  tool-groups.yml       optional MCP-backed tool groups, keyed by role
  mcp.json              optional MCP server declarations — the format's one JSON file
  skills/<name>/        optional Agent Skills, each a folder holding a SKILL.md
```

`types/` may be empty (a `.gitkeep` keeps the directory); `skills/` is optional and adds no
requirement elsewhere — a spec carrying none is a complete agent spec.

## See also

- [`docs/reference/spec-format.md`](../../../docs/reference/spec-format.md) — the full format reference (single source of truth)
- [`docs/concepts/presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md) — the a2ui presentation schema
- [`docs/concepts/output-guardrails.md`](../../../docs/concepts/output-guardrails.md) — the guardrail taxonomy and enforcement seams
- [`docs/architecture/runtime.md`](../../../docs/architecture/runtime.md) — ingest and run behaviour
- [`docs/architecture/builder.md`](../../../docs/architecture/builder.md) — generation
