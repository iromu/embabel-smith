# The skill-first-orient specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_orient("skill-first-orient")
    step_orient("orient")
    type_RunBrief("RunBrief")
    entry_UserInput("UserInput")
    goal_runBriefEstablished("runBriefEstablished")
    agent_skill_first_orient -.-> step_orient
    step_orient --> type_RunBrief
    entry_UserInput --> step_orient
    type_RunBrief --> goal_runBriefEstablished
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_orient agent
    class step_orient step
    class type_RunBrief type
    class entry_UserInput entry
    class goal_runBriefEstablished goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
