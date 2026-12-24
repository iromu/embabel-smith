# a2ui/

The A2UI family: the shared presentation contract that turns a run into A2UI v1.0 wire messages.

`a2ui/` is an aggregator POM with one submodule, [`a2ui-render`](a2ui-render) — the emitter, its
flow templates, the built-in layout and the golden fixtures that pin the wire shape. The family
exists so the contract has one home outside the runtime: the surfaces that render a run
(`runtime-a2ui`, `runtime-copilotkit`, and the studio when it lands) depend on it, while the engine
(`runtime-common`) stays flow-agnostic — an enforcer rule on its POM bans the family, so no engine
consumer carries jinjava or the flow templates.

The package is `org.iromu.embabel.smith.a2uirender`, deliberately unlike
`org.iromu.embabel.smith.a2ui`, which `runtime-a2ui` component-scans.
