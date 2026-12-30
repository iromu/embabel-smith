# The topic-brief spec

The spec POC 28's live leg runs for real, and one of the catalog's two declaring specs,
alongside `auto-ontology/`: its goal declares a presentation flow through `a2ui.yml`,
rendered through the same surface path as every undeclared spec.

## What the spec declares

- `steps/writeBrief.yml`: one LLM-prompted step, `UserInput → BackgroundMessage`,
  taking the submitted topic as `UserInput` and writing the brief for the stated
  audience, with a general technical reader as the default.
- `types/BriefRequest.yml`: the named type a form submission carries into the run, the
  topic and the audience.
- `a2ui.yml`: the `detail` presentation flow declaration.
- The goal `topicBriefProduced`, exported.

## Where the detail lives

- Presentation declarations: `docs/concepts/presentation-declaration.md`.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_topic_brief("topic-brief")
    step_writeBrief("writeBrief")
    type_BriefRequest("BriefRequest")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    entry_UserInput("UserInput")
    goal_topicBriefProduced("topicBriefProduced")
    agent_topic_brief -.-> step_writeBrief
    step_writeBrief --> type_com_embabel_agent_spec_model_BackgroundMessage
    entry_UserInput --> step_writeBrief
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_topicBriefProduced
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_topic_brief agent
    class step_writeBrief step
    class type_BriefRequest,type_com_embabel_agent_spec_model_BackgroundMessage type
    class entry_UserInput entry
    class goal_topicBriefProduced goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
