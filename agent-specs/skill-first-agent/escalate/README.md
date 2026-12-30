# The skill-first-escalate specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_escalate("skill-first-escalate")
    step_escalate("escalate")
    type_OpenQuestion("OpenQuestion")
    type_WorkLog("WorkLog")
    goal_decisionEscalated("decisionEscalated")
    agent_skill_first_escalate -.-> step_escalate
    step_escalate --> type_OpenQuestion
    type_WorkLog --> step_escalate
    type_OpenQuestion --> goal_decisionEscalated
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_escalate agent
    class step_escalate step
    class type_OpenQuestion,type_WorkLog type
    class goal_decisionEscalated goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
