# The compose-explain spec

The second half of the catalog's composition pair. One step, `writeExplainer`,
`TopicBrief → BackgroundMessage`, and the goal `explainerDone`. Its manifest carries no
`sampleInput`, because a run starting here begins from a topic that was already
extracted.

## What the spec declares

- `steps/writeExplainer.yml`: the one step, reading `{{topicBrief.topic}}`,
  `{{topicBrief.audience}}` and `{{topicBrief.tone}}` out of its input.
- `types/TopicBrief.yml`: its own copy of the join type that `compose-extract/`
  produces.

Neither half is a chain on its own. Loaded together in one source the two steps chain
into `UserInput → TopicBrief → BackgroundMessage`; alone, this spec declares a step
whose input nothing here produces.

## Running it

Name this folder beside `compose-extract/` in one source. The catalog folder source gets
both as two of its nine flat specs.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_compose_explain("compose-explain")
    step_writeExplainer("writeExplainer")
    type_TopicBrief("TopicBrief")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    goal_explainerDone("explainerDone")
    agent_compose_explain -.-> step_writeExplainer
    type_TopicBrief --> step_writeExplainer
    step_writeExplainer --> type_com_embabel_agent_spec_model_BackgroundMessage
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_explainerDone
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_compose_explain agent
    class step_writeExplainer step
    class type_TopicBrief,type_com_embabel_agent_spec_model_BackgroundMessage type
    class goal_explainerDone goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
