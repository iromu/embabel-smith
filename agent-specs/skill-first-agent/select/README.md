# The skill-first-select specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_select("skill-first-select")
    step_select("select")
    type_RunBrief("RunBrief")
    type_SkillDirective("SkillDirective")
    skill_workspace_inventory("workspace-inventory")
    goal_skillChosen("skillChosen")
    agent_skill_first_select -.-> step_select
    type_RunBrief --> step_select
    step_select --> type_SkillDirective
    skill_workspace_inventory -.-> step_select
    type_SkillDirective --> goal_skillChosen
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_select agent
    class step_select step
    class type_RunBrief,type_SkillDirective type
    class skill_workspace_inventory skill
    class goal_skillChosen goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#5fe3a1
    linkStyle 4 stroke:#ffb066
```

<!-- spec-diagram:end -->
