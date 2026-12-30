# The reference-heavy spec

The reference channel with no skill folder involved. One step, `answerFromDomain`,
declaring `references:` inline in the step itself: `domain-guide`, a `kind: directory`
reference over the spec's own `references/` folder.

## What the spec declares

- `steps/answerFromDomain.yml`: `UserInput → BackgroundMessage`, carrying
  `references: [{name: domain-guide, kind: directory, path: references}]`. The prompt
  tells the run to list what the reference holds, read only the part it needs, and
  answer in two or three plain-language sentences.
- `references/domain.md`: the bundled domain material, the directory reference's whole
  content.
- The goal `domainAnswer`, exported.

## Running it

`--source folder:agent-specs/reference-heavy`. No tool group is declared, so no trust
tier refuses it. The surface to watch is the reference: a directory over the spec's own
files, reachable through the reference tools with no `skills/` folder in sight.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_reference_heavy("reference-heavy")
    step_answerFromDomain("answerFromDomain")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    entry_UserInput("UserInput")
    skill_domain_guide("domain-guide")
    goal_domainAnswer("domainAnswer")
    agent_reference_heavy -.-> step_answerFromDomain
    step_answerFromDomain --> type_com_embabel_agent_spec_model_BackgroundMessage
    entry_UserInput --> step_answerFromDomain
    skill_domain_guide -.-> step_answerFromDomain
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_domainAnswer
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_reference_heavy agent
    class step_answerFromDomain step
    class type_com_embabel_agent_spec_model_BackgroundMessage type
    class entry_UserInput entry
    class skill_domain_guide skill
    class goal_domainAnswer goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#5fe3a1
    linkStyle 4 stroke:#ffb066
```

<!-- spec-diagram:end -->
