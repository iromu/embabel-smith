# The coding-agent-survey specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_coding_agent_survey("coding-agent-survey")
    step_locate("locate")
    type_RepoMap("RepoMap")
    entry_UserInput("UserInput")
    skill_repo_map("repo-map")
    goal_codebaseMapped("codebaseMapped")
    agent_coding_agent_survey -.-> step_locate
    step_locate --> type_RepoMap
    entry_UserInput --> step_locate
    skill_repo_map -.-> step_locate
    type_RepoMap --> goal_codebaseMapped
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_coding_agent_survey agent
    class step_locate step
    class type_RepoMap type
    class entry_UserInput entry
    class skill_repo_map skill
    class goal_codebaseMapped goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#5fe3a1
    linkStyle 4 stroke:#ffb066
```

<!-- spec-diagram:end -->
