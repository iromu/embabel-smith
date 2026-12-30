# The skill-first-plan specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_plan("skill-first-plan")
    step_plan("plan")
    type_ActionPlan("ActionPlan")
    type_SkillDirective("SkillDirective")
    goal_intentionsPlanned("intentionsPlanned")
    agent_skill_first_plan -.-> step_plan
    step_plan --> type_ActionPlan
    type_SkillDirective --> step_plan
    type_ActionPlan --> goal_intentionsPlanned
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_plan agent
    class step_plan step
    class type_ActionPlan,type_SkillDirective type
    class goal_intentionsPlanned goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
