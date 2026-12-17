# The presentation declaration

A pack declares how its goal's result is presented to a person — which flow renders the run, and which of
the pack's data the flow presents — in the pack itself, in `a2ui.yml`, the file beside `goal.yml`. The
declaration is not a step kind, and it does not ride the goal file: a submission starts a new run, so
presentation never enters the planner's search space, produces no type, and never participates in
connectivity.

`spec-format` owns the declaration: `Presentation` is the record, `AgentSpec` carries it as an optional
component read from the pack's `a2ui.yml`, and `AgentSpecValidator` refuses what the system does not
implement. The set of flows is fixed by the system — a pack names one and never defines one — and a pack
that declares none is valid: the surface renders it through its own default, the `detail` flow,
which presents the exported goal, the executed steps and the goal output.

## The declaration

```yaml
# a2ui.yml
flow: form
bindings:
  topic: TopicBrief
```

| Field | Type | Allowed values | Default | Refused by | Writer preserves |
| --- | --- | --- | --- | --- | --- |
| `flow` | string | `detail`, `list`, `compare`, `form`, `timeline` | `detail` — the surface's own default; a pack without the file is valid | `PRESENTATION_UNKNOWN_FLOW` | yes |
| `bindings` | map of string to string | binding name to a type reference, framework-provided or declared in `types/` | empty | `PRESENTATION_DANGLING_BINDING` | yes |
| `response` | map of field name to widget declaration | a bare widget kind (`text`, `code`, `graph`), or an object carrying `widget` (required), `kind` (`auto`, `bar`, `line`, `pie`, on a `graph` widget only) and `collapsible` (boolean) | none — a declaration without `response` writes no such key | `PRESENTATION_UNKNOWN_WIDGET`, `PRESENTATION_UNKNOWN_CHART_KIND`, `PRESENTATION_DANGLING_RESPONSE_FIELD` | yes |

The five flows are the patterns the system owns, and the accepted set is the set the surface renders:
POC 28 rendered `detail`, `list` and `form` against real traces, and `compare` and `timeline` complete
the set the design named. Each flow renders one shape of a run:

- `detail` — the compact run report: the goal, the asked-for input, the steps with their status and
  duration, and the output.
- `list` — one row per goal-output entry, columns from the bindings.
- `compare` — the bindings as rows against the goal-output entries as columns.
- `form` — one text field per binding with a required check and a submit button.
- `timeline` — the run as a sequence of step cards, each carrying the step's output excerpt.

A flow the emitter does not render is refused at validation rather than failing at run time. A new flow
is added to the interpreter once, centrally, rather than per pack; a pack that names a flow outside the
set is refused.

## The rules

- **One declaration per pack, and the file is the declaration.** A pack carries at most one
  `a2ui.yml`, and it is the whole declaration — there is no second declaration to collide with, so no
  count is checked. The file is optional: a pack without it declares nothing, and the surface renders
  it through its own default, `detail`.
- **The file carries `flow`, `bindings`, `response` and nothing else.** A top-level key of `a2ui.yml`
  the format does not implement is refused with `PRESENTATION_UNKNOWN_KEY`; the databind layer drops an
  unknown key in silence while the declaration still takes effect, so the file is read as written and
  the key is named rather than dropped. `bindings` holds free-form binding names, so the check never
  looks inside it.
- **A `presentation` key is not a format key anywhere.** A `presentation` key written in `goal.yml` or
  in a step file is refused as `UNKNOWN_STEP_KEY` — the declaration lives in its own file now, and a key
  that reads as configured while doing nothing is exactly what that code exists to refuse.
- **A binding resolves like a prompt variable.** Every binding value must resolve to a framework-provided
  type or a type declared in `types/`; a binding that names nothing is refused with
  `PRESENTATION_DANGLING_BINDING`.
- **The widget set is closed and system-owned.** A `response` entry names a widget the format owns —
  `text`, `code`, `graph` — and nothing else; a chart `kind` rides a `graph` widget only, and `auto`
  asks the surface to infer the chart from the data. A widget or chart kind outside the set is refused
  with `PRESENTATION_UNKNOWN_WIDGET` or `PRESENTATION_UNKNOWN_CHART_KIND`.
- **A response field resolves against the goal's output type.** Every key of `response` must be a
  property of the type the goal declares as its `outputTypeName`, checked only when that type is
  declared in `types/` — a framework output type has no own-property list to resolve against. A field
  the type does not carry is refused with `PRESENTATION_DANGLING_RESPONSE_FIELD`.
- **The emitter renders the mapping on `detail`, and nowhere else.** A response mapping names fields
  of one structured output, so it renders through the `detail` flow; the emitter refuses the pairing
  with any other flow. On `detail` each declared field becomes a label and a widget bound through the
  data model, in declaration order, replacing the flow's output section: `text` reads the value as
  itself — a structured value reads as its JSON, never its class's `toString` — `code` renders a
  monospace block, collapsible on declaration, and `graph` renders a chart whose rows decide its
  shape. The first textual column labels the axis and the numeric columns are the series; a declared
  kind overrides the inference, and `auto` infers a timeline-shaped label column as `line`, a single
  series of at most twelve rows as `pie`, and anything else numeric as `bar`. A row set with nothing
  numeric has no chart, and the graph degrades to its text form. A run that produced no structured
  output is not a refusal: the flow's own text or reason renders, and the widgets have nothing to
  bind.
- **A declaration grants no capability.** It is not a tool group; the trust tier and the lifecycle gates
  continue to apply unchanged to whatever a run may reach.

## The version floor

`a2ui.yml` is a file, not a goal key: upstream's reader opens `goal.yml`, `steps/` and `types/` and never
the file, so a declaring pack deploys through `YmlStepSpecRepository` on any runtime, old or new, and an
implementation that does not know the file simply renders such a pack through the default presentation.
There is no key for an older runtime to refuse, so a declaring pack stays portable.

## The writer

`AgentSpecWriter` owns `a2ui.yml` the way it owns `steps/`: it writes the file whenever the pack carries
a declaration and deletes it when the pack carries none, so a rewrite states what the model carries — a
studio save or a builder repair of a pack whose declaration was removed does not leave the file behind to
resurrect it on the next read. The builder's reconstruct paths (normalization, refinement, repair) carry
the declaration through, so a rewrite of a declaring pack preserves it. A pack carrying a declaration
reads back unchanged; a pack carrying none writes no file.

## Evidence

- The declaration record and the pack field — `Presentation`, `AgentSpec`.
- Flow ownership, binding resolution, the unknown-key refusal and the refusal of a stray `presentation`
  key — `AgentSpecValidator`, pinned by `AgentSpecPresentationTest`: the round-trip with and without a
  declaration, the rewrite dropping a removed declaration, the refusals each with its own code.
- The `response` mapping — `ResponseWidget` (bare string or object), its three format refusals and
  the emitter's rendering — pinned by `AgentSpecPresentationTest`, the runtime-a2ui emitter suite with
  its golden fixture `response-detail.json`, and the headless surface test that renders the
  auto-ontology answer shape as labels, text, a collapsible code block and a chart. The first
  declaring pack is `agent-specs/auto-ontology`.
- Writer preservation — `AgentSpecWriter`, pinned by the round-trip tests above.
- The flow set and what the POC rendered — [`poc-28-a2ui-generic-ui`](../../poc/poc-28-a2ui-generic-ui/README.md).
