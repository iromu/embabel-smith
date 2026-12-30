# The coding-agent-change specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_coding_agent_change("coding-agent-change")
    step_patch("patch")
    type_ChangeSet("ChangeSet")
    type_RepoMap("RepoMap")
    entry_UserInput("UserInput")
    skill_repo_map("repo-map")
    skill_patch_notes("patch-notes")
    goal_codeChangeApplied("codeChangeApplied")
    agent_coding_agent_change -.-> step_patch
    step_patch --> type_ChangeSet
    type_RepoMap --> step_patch
    entry_UserInput --> step_patch
    skill_repo_map -.-> step_patch
    skill_patch_notes -.-> step_patch
    type_ChangeSet --> goal_codeChangeApplied
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_coding_agent_change agent
    class step_patch step
    class type_ChangeSet,type_RepoMap type
    class entry_UserInput entry
    class skill_repo_map,skill_patch_notes skill
    class goal_codeChangeApplied goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
    linkStyle 4 stroke:#5fe3a1
    linkStyle 5 stroke:#5fe3a1
    linkStyle 6 stroke:#ffb066
```

<!-- spec-diagram:end -->
