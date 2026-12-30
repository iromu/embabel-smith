# The coding-agent-verify specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_coding_agent_verify("coding-agent-verify")
    step_check("check")
    type_BuildReport("BuildReport")
    entry_UserInput("UserInput")
    goal_buildVerified("buildVerified")
    agent_coding_agent_verify -.-> step_check
    step_check --> type_BuildReport
    entry_UserInput --> step_check
    type_BuildReport --> goal_buildVerified
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_coding_agent_verify agent
    class step_check step
    class type_BuildReport type
    class entry_UserInput entry
    class goal_buildVerified goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
