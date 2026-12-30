# LLM role ontology

The ontology is the named vocabulary of work kinds that sits between call sites and deployment
configuration. A call site names a **role**; the deployment maps that name onto a model through the
`embabel.models.*` properties. Each role can name a different model, or the same model with different
options, so a role name carries a work kind, never a model. The platform resolves every binding at
startup and refuses to boot on a role that names no registered model, which makes the ontology the
contract a deployment and a spec author share.

Three property families carry it: `embabel.models.llms` (chat), `embabel.models.decision.roles` and
`embabel.models.classification.roles` (decisions), and `embabel.models.embedding-services`
(embeddings).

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

### Where they are used

- **The agent spec.** A step declares the `llm:` block only when the user wants one: the block is
  optional, and its `role:` or `model:` key says which model kind that step runs with. The format side
  is §Model options and tools in `spec-format.md`.
- **The studio.** The run pane and the settings rail offer the eight names as the role pin's
  vocabulary, free text allowed. A pinned role stages `llm.role` onto every step of the run.
- **The runtime.** A run executes its steps and the platform resolves each step's `llm.role` or
  `llm.model` at execution time. A run may pin a role, a model, or both, and resolution order is
  `modelSelectionCriteria > model > role`: a pinned model outranks a pinned role, and a step's own
  declaration outranks the run's pins. `RuntimeCore.modelNotes` reports every such override, so the
  run report names the model or role each step actually ran with.

No code in this tree hardcodes these names. The builder pins its own calls by model
(`AiSpecPromptCaller.pinnedTo`), not by role; the roles are the contract the deployment configures and
the spec author references.

## The decision and classification roles

| Role | Family | What it stands for |
| --- | --- | --- |
| `selector` | decision | closed-set selection decisions |
| `triage` | classification | category routing |

Roles are scoped to one family: a binding under `decision.roles` is invisible to a
`classifications().byRole(...)` call and vice versa, so each binding names its own family's terminal.

They are declared in every module where specs execute (studio, runtime-common, the six surfaces), so a
call site such as `ai.decisions().byRole("selector")` resolves against the deployment's models. No call
site in this tree names them yet; the bindings are the contract those call sites resolve against.
builder-cli declares the chat roles only.

## The embedder

`embabel.models.embedding-services.embedder` names the embedding model for embedding consumers. It must
name an embedding model a registered provider serves: the binding is validated when `ModelProvider` is
built, so an unavailable name fails the boot. Studio declares it, and studio is the only module that
does. Studio's retrieval is lexical today (`LexicalScorer`), so no consumer in the tree uses the binding
yet.

## Module coverage

| Module | Chat roles | Decision / classification | Embedder |
| --- | --- | --- | --- |
| studio | ✓ | ✓ | ✓ |
| builder-cli | ✓ | — | — |
| runtime-common | ✓ | ✓ | — |
| runtime-a2a, runtime-a2ui, runtime-cli, runtime-copilotkit, runtime-msteams, runtime-tui | ✓ | ✓ | — |
| admin-server | — | — | — |

The admin server carries no model configuration at all: it is the fleet viewer and makes no model calls
of its own.

## Evidence

- The ontology block in each module's `application.yml` (nine modules; admin-server carries none).
- The optional `llm:` step block and its `role:` key, `spec-format.md` §Model options and tools.
- Role pin staging, `StepSpecAssemblerTest` (`aPinnedRoleReachesTheStepSpecEmabelLoads`,
  `pinningModelAndRoleTogetherCarriesBothOntoTheStep`).
- Override reporting, `RuntimeCore.modelNotes`.
- Catalog and resolved default, `ModelsController` (`/api/models`).
- Role resolution at boot is upstream platform behaviour (Embabel), not a check in this tree.
