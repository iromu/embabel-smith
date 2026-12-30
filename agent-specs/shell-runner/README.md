# The shell-runner spec

The spec that shows a run naming a role that was not there. One step, `runCli`,
declaring `toolGroups: [shell]`, and `shell` is a role no deployment registers by
default.

## What the spec declares

- `steps/runCli.yml`: `UserInput → BackgroundMessage`, with `toolGroups: [shell]` and a
  prompt pointing the run at the `runCommand` tool.
- The goal `cliDone`, exported.

## The trust tier

`shell` is forbidden at the default tier, and the tier is checked source-wide once
before execution, so a default-tier run over this catalog is refused before it plans.
`--trust-tier high` is the documented way through, and
`docs/guides/quickstart-runtime.md` shows both sides. With the tier open and no
deployment registering the role, the run names what it asked for and reports the
role's absence rather than quietly offering nothing.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_shell_runner("shell-runner")
    step_runCli("runCli")
    type_com_embabel_agent_spec_model_BackgroundMessage("com.embabel.agent.spec.model.BackgroundMessage")
    entry_UserInput("UserInput")
    goal_cliDone("cliDone")
    agent_shell_runner -.-> step_runCli
    step_runCli --> type_com_embabel_agent_spec_model_BackgroundMessage
    entry_UserInput --> step_runCli
    type_com_embabel_agent_spec_model_BackgroundMessage --> goal_cliDone
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_shell_runner agent
    class step_runCli step
    class type_com_embabel_agent_spec_model_BackgroundMessage type
    class entry_UserInput entry
    class goal_cliDone goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#ffb066
    linkStyle 2 stroke:#ffb066
    linkStyle 3 stroke:#ffb066
```

<!-- spec-diagram:end -->
