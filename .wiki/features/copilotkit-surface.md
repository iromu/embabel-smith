---
title: "The CopilotKit surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-copilotkit/package.json"
  - "modules/runtime/runtime-copilotkit/server/copilotkit.ts"
  - "modules/runtime/runtime-copilotkit/src/App.vue"
  - "modules/runtime/runtime-copilotkit/pom.xml"
  - "modules/runtime/runtime-copilotkit/README.md"
  - "modules/runtime/pom.xml"
updated_at: "2026-12-18"
---

# The CopilotKit surface

`modules/runtime/runtime-copilotkit` is a CopilotKit chat surface over the runtime-a2ui agent —
a Vue 3 frontend plus a standalone Copilot Runtime process that mounts the agent's AG-UI endpoint.
It adds no engine and no model path of its own: the chat's runs are forwarded to the engine through
the AG-UI SSE endpoint the a2ui surface already serves ([[a2ui-surface]]), so a CopilotKit client
sees exactly what the product's own shell sees.

## The three legs

- **Node Copilot Runtime** (`server/copilotkit.ts`): a raw `node:http` server on port **8200**
  (`PORT` overrides) serving `/api/copilotkit`, CORS on because the node listener is CORS-off by
  default. It uses `@copilotkit/runtime/v2` with CopilotKit Intelligence — the API key comes from
  `CPK_INTELLIGENCE_API_KEY` and the process fails without it; `identifyUser` is a local
  single-user placeholder. The agent is an `HttpAgent` named `default` pointed at
  `AGENT_URL ?? http://localhost:18029/api/agui/agent/default/run` — runtime-a2ui's
  `AguiController` endpoint. The same listener serves `GET /api/goals` as a CORS-enabled proxy of the
  engine's goal list — the engine sends no CORS headers, so the chat reads its goals through it —
  from `ENGINE_URL ?? the agent's own origin`, answering 502 when the engine is unreachable.
- **Vue frontend** (`src/App.vue`): `<CopilotKitProvider runtime-url="http://localhost:8200/api/copilotkit">`
  wrapping `<CopilotChat />`, built by Vite (5173 is Vite's default port, configured nowhere). Above
  the chat sits a goal selector — "Auto — engine picks" by default, or a goal from the proxied list,
  fetched on mount. A pick rides every run as `forwardedProps.goal` through the provider's
  `properties` binding; with nothing picked the goal key is absent entirely, so the message goes to
  the engine as-is and the engine ranks the goals itself.
- **The engine**: runtime-a2ui, running in-process over its own `runtime-common` dependency.

## Running it and the Maven role

Two commands from the module dir: `npm run dev:runtime` (`tsx --env-file=.env server/copilotkit.ts`)
and `npm run dev` (Vite); the `.env` holds the CopilotKit Intelligence key and is gitignored by the
root `.gitignore`. The module's own `README.md` is the map of all of it: the two dev processes and
their ports, the AG-UI leg runs forward to (`AGENT_URL` overrides), and the key it reads — with the
same **read this before starting it** warning the served surfaces carry: both legs are local
development surfaces, no authentication, no TLS; anyone who can reach the ports can start a real
run and pay for its model calls. The module's `pom.xml` is a **placeholder, not a build**: no Java sources, the
reactor skips it, and it exists so the module sits in the runtime family as a sibling surface
(registered in `modules/runtime/pom.xml`) — the ruled placement for surfaces that drive the engine
rather than own one.

See [[a2ui-surface]] — the surface this one mounts — and [[embabel-smith-runtime]] for the engine
all three legs ride.
