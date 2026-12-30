# The skill-first-verify specification

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_verify("skill-first-verify")
    step_composeTaskReport("composeTaskReport")
    step_verifyAgainstCriteria("verifyAgainstCriteria")
    type_ActionPlan("ActionPlan")
    type_ScriptEvidence("ScriptEvidence")
    type_TaskReport("TaskReport")
    type_Verification("Verification")
    type_WorkLog("WorkLog")
    goal_taskReported("taskReported")
    agent_skill_first_verify -.-> step_composeTaskReport
    agent_skill_first_verify -.-> step_verifyAgainstCriteria
    type_ActionPlan --> step_verifyAgainstCriteria
    type_ScriptEvidence --> step_verifyAgainstCriteria
    step_composeTaskReport --> type_TaskReport
    step_verifyAgainstCriteria --> type_Verification
    type_Verification --> step_composeTaskReport
    type_WorkLog --> step_verifyAgainstCriteria
    type_TaskReport --> goal_taskReported
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_verify agent
    class step_composeTaskReport,step_verifyAgainstCriteria step
    class type_ActionPlan,type_ScriptEvidence,type_TaskReport,type_Verification,type_WorkLog type
    class goal_taskReported goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#b493ff
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
    linkStyle 4 stroke:#ffb066
    linkStyle 5 stroke:#ffb066
    linkStyle 6 stroke:#ffb066
    linkStyle 7 stroke:#ffb066
    linkStyle 8 stroke:#ffb066
```

<!-- spec-diagram:end -->
