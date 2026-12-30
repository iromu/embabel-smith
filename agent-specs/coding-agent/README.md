# The coding-agent folder

A folder of definitions, not a spec: no manifest at its own top level, three specs
beneath it, and an `agents.yml` grouping the three as one multi-agent specification. What is
interesting is not the prompts but the skill layout and the type the definitions hand
to each other.

## The three definitions

- `survey/` (`coding-agent-survey`, goal `codebaseMapped`): one step, `locate`,
  `UserInput → RepoMap` with `toolGroups: [file]` and the shared `repo-map` skill as a
  reference. Locates the files the request bears on and changes nothing.
- `change/` (`coding-agent-change`, goal `codeChangeApplied`): one step, `patch`,
  `UserInput + RepoMap → ChangeSet`, declaring both skills at once: `repo-map` from the
  folder's `skills/` and `patch-notes` from its own `skills/`. This is the layout the
  local-wins-on-a-name-clash rule is written against, though no pair here collides.
- `verify/` (`coding-agent-verify`, goal `buildVerified`): one step, `check`,
  `UserInput → BuildReport` with `toolGroups: [shell]`. Runs the working directory's
  own check once and reports the verdict.

Each definition carries its own `types/` copies: `RepoMap` in both `survey/` and
`change/`, `ChangeSet` in `change/`, `BuildReport` in `verify/`.

## The agents.yml

`agents.yml` names the three as one multi-agent specification, which is what the studio imports. The
runtime's folder source does not read the file, so
`--source folder:agent-specs/coding-agent` gives the three definitions as independent
specs.

## Running it

`--source folder:agent-specs/coding-agent`. The catalog folder source skips this folder
without a word, because folder sources keep only immediate subdirectories holding a
`manifest.yml`. The trust tier bites here too: `verify` declares `shell`, so a
default-tier run over this folder is refused before it plans, and `--trust-tier high`
is the documented way through.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_coding_agent_survey("coding-agent-survey")
    step_coding_agent_survey_locate("locate")
    agent_coding_agent_change("coding-agent-change")
    step_coding_agent_change_patch("patch")
    agent_coding_agent_verify("coding-agent-verify")
    step_coding_agent_verify_check("check")
    type_RepoMap("RepoMap")
    entry_UserInput("UserInput")
    type_ChangeSet("ChangeSet")
    type_BuildReport("BuildReport")
    skill_repo_map("repo-map")
    skill_patch_notes("patch-notes")
    goal_codebaseMapped("codebaseMapped")
    goal_codeChangeApplied("codeChangeApplied")
    goal_buildVerified("buildVerified")
    agent_coding_agent_survey -.-> step_coding_agent_survey_locate
    agent_coding_agent_change -.-> step_coding_agent_change_patch
    agent_coding_agent_verify -.-> step_coding_agent_verify_check
    step_coding_agent_survey_locate --> type_RepoMap
    type_RepoMap --> step_coding_agent_change_patch
    entry_UserInput --> step_coding_agent_survey_locate
    entry_UserInput --> step_coding_agent_change_patch
    entry_UserInput --> step_coding_agent_verify_check
    step_coding_agent_change_patch --> type_ChangeSet
    step_coding_agent_verify_check --> type_BuildReport
    skill_repo_map -.-> step_coding_agent_survey_locate
    skill_repo_map -.-> step_coding_agent_change_patch
    skill_patch_notes -.-> step_coding_agent_change_patch
    type_RepoMap --> goal_codebaseMapped
    type_ChangeSet --> goal_codeChangeApplied
    type_BuildReport --> goal_buildVerified
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_coding_agent_survey,agent_coding_agent_change,agent_coding_agent_verify agent
    class step_coding_agent_survey_locate,step_coding_agent_change_patch,step_coding_agent_verify_check step
    class type_RepoMap,type_ChangeSet,type_BuildReport type
    class entry_UserInput entry
    class skill_repo_map,skill_patch_notes skill
    class goal_codebaseMapped,goal_codeChangeApplied,goal_buildVerified goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#b493ff
    linkStyle 2 stroke:#b493ff
    linkStyle 3 stroke:#ffb066
    linkStyle 4 stroke:#ffb066
    linkStyle 5 stroke:#ffb066
    linkStyle 6 stroke:#ffb066
    linkStyle 7 stroke:#ffb066
    linkStyle 8 stroke:#ffb066
    linkStyle 9 stroke:#ffb066
    linkStyle 10 stroke:#5fe3a1
    linkStyle 11 stroke:#5fe3a1
    linkStyle 12 stroke:#5fe3a1
    linkStyle 13 stroke:#ffb066
    linkStyle 14 stroke:#ffb066
    linkStyle 15 stroke:#ffb066
```

<!-- spec-diagram:end -->
