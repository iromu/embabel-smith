# The skill-first-act specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_act("skill-first-act")
    step_act("act")
    type_ActionPlan("ActionPlan")
    type_WorkLog("WorkLog")
    goal_workPerformed("workPerformed")
    agent_skill_first_act -.-> step_act
    type_ActionPlan --> step_act
    step_act --> type_WorkLog
    type_WorkLog --> goal_workPerformed
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_act agent
    class step_act step
    class type_ActionPlan,type_WorkLog type
    class goal_workPerformed goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
