# The arithmetic spec

The cheapest look at the trust tier there is. One step, `compute`, declaring
`toolGroups: [math]` and nothing beside it: no references, no named types beyond the
platform's `BackgroundMessage`. `math` is upstream's own tool group, not one this
repository declares.

## What the spec declares

- `steps/compute.yml`: `UserInput → BackgroundMessage`, with `toolGroups: [math]`.
- The goal `arithmeticAnswered`, exported.

## The trust tier

The default tier does not name `math`, and the tier is checked source-wide once before
execution, so a default-tier run over this catalog is refused before it plans because of
this spec alone. `--trust-tier high` is the documented way through; the commands that
show both sides are in `docs/guides/quickstart-runtime.md`.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_arithmetic("arithmetic")
    step_compute("compute")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    entry_UserInput("UserInput")
    goal_arithmeticAnswered("arithmeticAnswered")
    agent_arithmetic -.-> step_compute
    step_compute --> type_com_embabel_agent_spec_model_BackgroundMessage
    entry_UserInput --> step_compute
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_arithmeticAnswered
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_arithmetic agent
    class step_compute step
    class type_com_embabel_agent_spec_model_BackgroundMessage type
    class entry_UserInput entry
    class goal_arithmeticAnswered goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
