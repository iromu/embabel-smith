# The explainer spec

The spec the rest of `docs/` uses as its example, and the catalog's two-step chain:
`UserInput → TopicBrief → BackgroundMessage`. What is interesting is not the prompts,
which extract a topic and then write about it, but the named type that carries the
middle of the chain.

## What the spec declares

- `steps/extractTopic.yml`: `UserInput → TopicBrief`, pulling the topic, the audience
  and the tone out of the request and choosing defaults where the request names none.
- `steps/writeExplainer.yml`: `TopicBrief → BackgroundMessage`, its prompt reading the
  brief back through `{{topicBrief.topic}}`, `{{topicBrief.audience}}` and
  `{{topicBrief.tone}}`.
- `types/TopicBrief.yml`: the join, one named type declared once and consumed as the
  second step's input.

The goal `explainerComplete` is exported, and the manifest's `sampleInput` feeds the
first step.

## Running it

`--source folder:agent-specs/explainer`. The chain plans inside one run because both
steps belong to one source. The same chain split across two specs is what
`compose-extract/` and `compose-explain/` exist to show.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_explainer("explainer")
    step_extractTopic("extractTopic")
    step_writeExplainer("writeExplainer")
    type_TopicBrief("TopicBrief")
    entry_UserInput("UserInput")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    goal_explainerComplete("explainerComplete")
    agent_explainer -.-> step_extractTopic
    agent_explainer -.-> step_writeExplainer
    step_extractTopic --> type_TopicBrief
    type_TopicBrief --> step_writeExplainer
    entry_UserInput --> step_extractTopic
    step_writeExplainer --> type_com_embabel_agent_spec_model_BackgroundMessage
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_explainerComplete
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_explainer agent
    class step_extractTopic,step_writeExplainer step
    class type_TopicBrief,type_com_embabel_agent_spec_model_BackgroundMessage type
    class entry_UserInput entry
    class goal_explainerComplete goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#b493ff
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
    linkStyle 4 stroke:#ffb066
    linkStyle 5 stroke:#ffb066
    linkStyle 6 stroke:#ffb066
```

<!-- spec-diagram:end -->
