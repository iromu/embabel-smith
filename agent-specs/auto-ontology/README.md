# The auto-ontology spec

The catalog's first spec to declare what its step's `toolGroups` name itself, and the
only flat spec whose goal ends at a domain type rather than `BackgroundMessage`.

## What the spec declares

- `steps/answerQuestion.yml`: `UserInput → OntologyAnswer`, with
  `toolGroups: [auto-ontology]`. The prompt walks the run through the semantic layer's
  nine read-only tools in the order the layer asks for them, and tells it to fill the
  answer record from what the tools returned.
- `tool-groups.yml`: declares the `auto-ontology` role itself, exposing the server's
  nine read-only tools under that name.
- `mcp.json`: declares the streamable-http server behind the role,
  `${AUTO_ONTOLOGY_URL:-http://localhost:3003}`, so a boot over this catalog needs no
  property wiring to connect the server and answer the role.
- `types/OntologyAnswer.yml`: the question verbatim, the answer, the SQL, the rows, the
  pre-truncation row count, the truncation flag, the agent's reasoning and the glossary
  terms the answer stands on.
- `a2ui.yml`: a `response` mapping for the type's attributes, the SQL as collapsible
  code and the rows as a graph whose chart kind is inferred.
- The goal `ontologyQuestionAnswered`, exported.

## The trust tier

The default tier forbids `auto-ontology` as it forbids `math` and `shell`, so a
default-tier run over this catalog is refused before it plans. `--trust-tier high` is
the documented way through.

## Where the detail lives

- Presentation declarations, including this spec's `response` mapping:
  `docs/concepts/presentation-declaration.md`.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_auto_ontology("auto-ontology")
    step_answerQuestion("answerQuestion")
    type_OntologyAnswer("OntologyAnswer")
    entry_UserInput("UserInput")
    goal_ontologyQuestionAnswered("ontologyQuestionAnswered")
    agent_auto_ontology -.-> step_answerQuestion
    step_answerQuestion --> type_OntologyAnswer
    entry_UserInput --> step_answerQuestion
    type_OntologyAnswer --> goal_ontologyQuestionAnswered
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_auto_ontology agent
    class step_answerQuestion step
    class type_OntologyAnswer type
    class entry_UserInput entry
    class goal_ontologyQuestionAnswered goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
