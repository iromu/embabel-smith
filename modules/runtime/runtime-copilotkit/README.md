# runtime-copilotkit

A CopilotKit chat surface over the runtime engine. Like the other surfaces it adds no engine of
its own: the chat's runs leave the browser for a Node Copilot Runtime, which forwards them through
`HttpAgent` to the AG-UI endpoint [`runtime-a2ui`](../runtime-a2ui/README.md) serves, and that
endpoint drives the same gated `AgentSpecRunService` every surface uses. No model is called from
this module and no agent is redefined here.

The module has no Java sources; its pom exists so the module sits in the runtime family and the
reactor skips it. Two processes serve it, both dev-mode:

| Process | Port | What it is |
| --- | --- | --- |
| `npm run dev` (Vite) | 5173 | the Vue chat — `CopilotKitProvider` wrapping `CopilotChat` |
| `npm run dev:runtime` (tsx) | 8200 | the Copilot Runtime at `/api/copilotkit`, agent `default` pointed at the engine's AG-UI endpoint |

The engine leg is [`runtime-a2ui`](../runtime-a2ui/README.md) booted on its default port 18029;
`AGENT_URL` overrides where the Copilot Runtime sends runs.

```bash
cd modules/runtime/runtime-copilotkit
npm install
npm run dev:runtime   # terminal 1
npm run dev           # terminal 2 — http://localhost:5173
```

**Read this before starting it.** Both legs are local development surfaces: no authentication, no
TLS. Anyone who can reach the ports can start a real GOAP run through the chat and pay for its
model calls.

## Configuration

| Variable | Where | Purpose |
| --- | --- | --- |
| `CPK_INTELLIGENCE_API_KEY` | `.env` | the CopilotKit Intelligence key the runtime loads; provisioned by `copilotkit project select`, never committed |
| `AGENT_URL` | shell | the AG-UI run endpoint the Copilot Runtime forwards to; defaults to `http://localhost:18029/api/agui/agent/default/run` |

The model endpoint the engine calls is configured on the `runtime-a2ui` leg, not here — see that
module's README for `OPENAI_CUSTOM_*` and the trust tier.
