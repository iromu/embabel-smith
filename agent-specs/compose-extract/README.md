# The compose-extract spec

The first half of the catalog's composition pair. One step, `extractTopic`,
`UserInput → TopicBrief`, and nothing else: no explainer is written here, so the spec
is not a chain on its own. Loaded together with `compose-explain/` the two specs become
`UserInput → TopicBrief → BackgroundMessage`, which is several specs becoming one plan.

## What the spec declares

- `steps/extractTopic.yml`: the one step, writing the named type `TopicBrief` from the
  request, with defaults chosen where the request names none.
- `types/TopicBrief.yml`: its own copy of the join type. Each half of the pair declares
  the type it produces or consumes, and the planner chains the two steps on the shared
  name.
- No `references:` and no `toolGroups:`. The interesting part is the type at the seam.

The goal `topicExtracted` is exported, and it is the extraction, not the explainer: a
run of this spec alone ends at the brief.

## Running it

Name this folder beside `compose-explain/` in one source to see the pair compose; the
catalog folder source gets both as two of its nine flat specs.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_compose_extract("compose-extract")
    step_extractTopic("extractTopic")
    type_TopicBrief("TopicBrief")
    entry_UserInput("UserInput")
    goal_topicExtracted("topicExtracted")
    agent_compose_extract -.-> step_extractTopic
    step_extractTopic --> type_TopicBrief
    entry_UserInput --> step_extractTopic
    type_TopicBrief --> goal_topicExtracted
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_compose_extract agent
    class step_extractTopic step
    class type_TopicBrief type
    class entry_UserInput entry
    class goal_topicExtracted goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
