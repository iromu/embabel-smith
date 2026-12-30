# The skill-first-script specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_script("skill-first-script")
    step_script("script")
    type_ActionPlan("ActionPlan")
    type_ScriptEvidence("ScriptEvidence")
    skill_workspace_inventory("workspace-inventory")
    goal_figuresFromScript("figuresFromScript")
    agent_skill_first_script -.-> step_script
    type_ActionPlan --> step_script
    step_script --> type_ScriptEvidence
    skill_workspace_inventory -.-> step_script
    type_ScriptEvidence --> goal_figuresFromScript
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_script agent
    class step_script step
    class type_ActionPlan,type_ScriptEvidence type
    class skill_workspace_inventory skill
    class goal_figuresFromScript goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#5fe3a1
    linkStyle 4 stroke:#ffb066
```

<!-- spec-diagram:end -->
