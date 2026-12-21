# runtime-copilotkit

A CopilotKit chat surface over the runtime engine. Like the other surfaces it adds no engine of
its own: it runs runtime-common in-process and serves the Vue chat plus the endpoint surface the
`@copilotkit/vue` client speaks — the `/api/copilotkit` info handshake and the agent's AG-UI run
route — from one process, so the page needs no cross-origin grant and no second service. A chat
turn becomes a run of the gated `AgentSpecRunService` every surface uses. A run answers through
the pack's presentation declaration: a pack that declares one answers with its widget — the
emitter's operations ride an `ACTIVITY_SNAPSHOT` the page draws as a generated interface beside
the chat bubbles — and a pack that declares none answers with the engine's text reply as one
assistant message. The rendering machinery is shared from runtime-common: the same emitter,
layout documents and flow templates the a2ui surface speaks. No model is called from this module
and no agent is redefined here.

The Vue frontend lives in `frontend/`; the Maven build bundles it into `src/main/resources/static`
(frontend-maven-plugin), so the same process serves the page and the protocol.

```bash
cd modules/runtime/runtime-copilotkit
./mvnw -pl modules/runtime/runtime-copilotkit spring-boot:run   # from the repo root
# the chat is at http://localhost:18030
```

Frontend development runs the Vite dev server instead, which proxies `/api` to the Spring app:

```bash
cd frontend
npm install
npm run dev            # http://localhost:5173, /api proxied to SERVER_PORT (default 18030)
```

**Read this before starting it.** The surface is a local development surface: no authentication,
no TLS. Anyone who can reach the port can start a real GOAP run through the chat and pay for its
model calls.

## Endpoints

| Endpoint | Method | Purpose |
| --- | --- | --- |
| `/` | GET | the built Vue chat |
| `/api/copilotkit/info` | GET | the identification handshake the `@copilotkit/vue` provider makes before its first message — version, mode `sse`, the one agent the client registers, thread endpoints all off |
| `/api/copilotkit/agent/{agentId}/run` | POST | a `RunAgentInput` answered as an SSE stream of AG-UI events: `RUN_STARTED`, live `STATE_SNAPSHOT` progress lines, the reply — an `ACTIVITY_SNAPSHOT` carrying the pack's widget when the goal's pack declares a presentation, else the text-message triple — `RUN_FINISHED` / `RUN_ERROR` |
| `/api/layout` | GET | the layout document the shell renders — the runtime's layout property names the built-in chat or points at a document, and this serves that document |
| `/api/goals` | GET | the goals this deployment would accept — retired packs excluded, the tier gate applied; cached after the first successful read |
| `/api/suggestions` | GET | one welcome-screen suggestion per offered goal — the pack's own `sampleInput` when it declares one, else the goal name dressed for display with the goal's description as the message; either way a suggestion the chat sends ranks to the goal it dresses |
| `/api/greeting` | GET | one random sentence from the configured greeting list, plain text; empty when the list states none, and the chat keeps its own default |

The goal a run executes can be pinned through the run's `forwardedProps.goal`. The chat no
longer picks one: the welcome screen's suggestions send their message — the pack's own sample
input, a realistic request the engine's `Ranker` matches to the goal the pack dresses — and the
Ranker runs the top-ranked goal; a boot without the ranker bean keeps the multi-goal refusal.

## Configuration

| Variable | Where | Purpose |
| --- | --- | --- |
| `SERVER_PORT` | shell | the port this process serves; defaults to 18030 |
| `EMBABEL_SMITH_SOURCE` | shell | the spec source the surface runs; defaults to `folder:./agent-specs`, resolved against the working directory |
| `EMBABEL_SMITH_TRUST_TIER` | shell | the tier gate; defaults to `HIGH` |
| `EMBABEL_SMITH_STREAM_REPLIES` | shell | whether the chat types the reply as the model produces it; defaults to `true` — the run's model tokens stream to the surface as draft text while it runs, and the run's answer replaces the draft when it lands |
| `OPENAI_CUSTOM_*`, `EMBABEL_MODELS_DEFAULT_LLM` | shell | the model endpoint the engine calls — the platform's, stated as in the sibling runtimes |

The committed `application.yml` carries inert placeholder model values so the platform boots
without configuration; a real run needs a real endpoint, as the sibling runtimes do. The same
file's `embabel-smith.copilotkit.greetings` list states the sentences the welcome screen greets
with — one random pick per page load; an empty list leaves the chat's own default in place.
