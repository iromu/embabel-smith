# Run your first agent through the CopilotKit chat

Type a request into the chat and watch a completed goal run answer it — the reply typing itself as
the model produces it, the finished answer landing as one assistant message.

The CopilotKit surface is the runtime engine behind a chat: one Vue page plus the endpoint surface
the `@copilotkit/vue` client speaks — the `/api/copilotkit/info` handshake and the agent's AG-UI run
route — served from a single process, so the page needs no cross-origin grant and no second
service. A chat turn becomes a run of the gated `AgentSpecRunService` every surface drives.
Mechanism: [`../architecture/runtime.md`](../architecture/runtime.md) (ingest, plan, the served
surfaces) and the module's own
[README](../../modules/runtime/runtime-copilotkit/README.md) (its endpoints and configuration).

A success has two stages, and this page reaches both:

1. **Served** — the source ingests and the chat offers the pack's goals. No model call, no endpoint
   needed.
2. **Run** — a request you type completes and answers as a chat reply. The first model call lands here.

Budget: about 10 minutes warm. The first install pass is the slow one — the frontend plugin
downloads Node and bundles the Vue chat into the process's static resources — and one run takes one
to three minutes.

## Before you start

- **JDK 25** — check with `java -version` (the root `pom.xml` pins `<java.version>25</java.version>`).
- **Maven** — the repo ships a wrapper; `./mvnw -v` works from a fresh clone with only the JDK.
- **A model endpoint** — four environment variables pointing at any OpenAI-compatible backend.
  Nothing is baked into any artifact:

  ```bash
  export OPENAI_CUSTOM_BASE_URL=<your-endpoint-url> \
         OPENAI_CUSTOM_API_KEY=<your-key> \
         OPENAI_CUSTOM_MODELS=<comma-separated-model-names> \
         EMBABEL_MODELS_DEFAULT_LLM=<the-model-to-use>
  ```

The served checks below need none of these; the run does. Without an endpoint the surface still
boots and serves — `application.yml` fills each variable with an inert placeholder — so an
unconfigured endpoint surfaces as a failed run, not a startup error.

One warning this surface shares with every sibling: it is a local development surface — no
authentication, no TLS. Anyone who can reach the port can start a real run and pay for its model
calls.

## 1. Stage a single pack as the source

`folder:` resolves the **children** of the directory it names, so point it at a directory that
*contains* packs, never at one pack. The first loop stages the checkout's `explainer` pack alone —
one pack means no tier decision at all:

```bash
rm -rf /tmp/smith-src && mkdir -p /tmp/smith-src && cp -r agent-specs/explainer /tmp/smith-src/
```

No output on success. A builder's output works the same way: `folder:$PWD/built-specs` from the
[quickstart](quickstart.md)'s build loop is a valid source.

## 2. Install the surface and its dependencies

```bash
./mvnw install -DskipTests -DskipITs -pl modules/runtime/runtime-copilotkit -am
```

You should see:

```
[INFO] BUILD SUCCESS
```

Not what you got? Two traps before a real failure: a Vite chunk-size note prints with an `[ERROR]`
prefix **on a green build** — judge the build by its exit code, not by that line. And the first
pass is the slow one; the frontend plugin downloads Node before bundling.

## 3. Boot the surface over the staged source

With the four endpoint variables exported:

```bash
EMBABEL_SMITH_SOURCE=folder:/tmp/smith-src ./mvnw -pl modules/runtime/runtime-copilotkit spring-boot:run
```

The install line is what makes the module's dependencies resolvable to a single-module
`spring-boot:run` (which cannot be given `-am`), and the explicit source matters: the default
resolves against the forked JVM's working directory, which under `spring-boot:run` is the module's
own.

You should see:

```
Tomcat started on port 18030 (http) with context path '/'
Started CopilotKitSurfaceApplication in 4 seconds
```

`SERVER_PORT=` moves the port; 18030 is the default and is documented free. This surface's trust
tier defaults to `HIGH`, unlike the A2A surface's `standard` — the gate is source-wide, so a staged
single pack makes the tier moot either way. The terminal waits in the foreground; every check below
runs from a second one.

## 4. Check the source serves

```bash
curl -s http://127.0.0.1:18030/api/goals
```

```json
["explainerComplete"]
```

One goal per pack the source exports that the deployment would accept — retired packs excluded, the
tier gate applied. Both answers come with no model endpoint configured; a served source costs
nothing to check. The chat's own doors answer too:

```bash
curl -s http://127.0.0.1:18030/api/suggestions    # one welcome-screen suggestion per offered goal
curl -s http://127.0.0.1:18030/api/greeting       # one random sentence from the configured list
```

## 5. Send a request from the chat

Open `http://localhost:18030`. The welcome screen greets with one configured sentence and offers
one suggestion pill per goal — the pack's own `sampleInput` when it declares one, else the goal
name dressed for display:

<img src="../assets/quickstart-copilotkit-welcome.png" width="100%" alt="The CopilotKit chat's welcome screen: a greeting heading over the message composer, the AI-disclosure line beneath it, and one suggestion pill below offering the staged pack's sample request." />

Click a pill or type a request of your own:

```text
Explain how a coffee machine works
```

<img src="../assets/quickstart-copilotkit-typed.png" width="100%" alt="The chat composer with a typed request — Explain how a coffee machine works — and the send button active at its right end." />

The run answers in movements: the chat shows the run's progress while the plan unfolds, the reply
types itself as the model produces it (the stream-replies switch, on by default), and the completed
answer replaces the draft when it lands. Expect one to three minutes for a two-step pack:

<img src="../assets/quickstart-copilotkit-answered.png" width="100%" alt="The chat after the run: the user's request bubble at the top, the completed explainer answer beneath it as an assistant message with a copy button, and the composer ready for the next request." />

The explainer declares no presentation, so its answer is text. A pack that declares one —
`topic-brief` does — answers with its widget beside the chat bubbles instead;
[`../concepts/presentation-declaration.md`](../concepts/presentation-declaration.md) is the
declaration's contract.

The catalog's `auto-ontology` pack is the richest declaration of them all — it maps each field of
its answer onto a widget, so the SQL arrives as a collapsible code block and the returned rows as a
chart rather than prose. Run it against a configured Auto Ontology deployment (the pack's own MCP
server wired once — see *If … then …* below), ask a question the data can answer, and expand the
code block:

```text
What were the 10 largest trades by amount, and which exchange and pair were they on?
```

<img src="../assets/quickstart-copilotkit-ontology-widgets.png" width="100%" alt="The completed auto-ontology answer: the question and the answer text at the top, the generated SQL inside an expanded collapsible code block, and the ten returned rows drawn as a pie chart under Rows, with row count, truncation flag, the agent's reasoning steps and the glossary terms beneath." />

Every run leaves a record, pass or abort, in the module's trace file
`target/copilotkit-traces/runs.jsonl` — the same working-directory resolution as the source
default, so under `spring-boot:run` it lands under the module, not the repository root.

## If … then …

- **The reply is `Goal '…' run aborted: Invalid LLM return … No content to map due to end-of-input`**
  — the endpoint returned an empty completion mid-run; the run aborts with the error as its reply
  and the stream still ends `RUN_FINISHED`, so the chat renders the abort text as the answer.
  Retry the message; if it persists, point `EMBABEL_MODELS_DEFAULT_LLM` at another model the
  endpoint lists. Measured against Qwen-instruct through LiteLLM: three of five attempts aborted
  this way while two completed.
- **The log shows `Multiple tools with the same name` and the run aborts or answers in prose**:
  the same MCP server is wired twice, once in the host's configuration and once in the pack's own
  `mcp.json`, so two clients connect and every tool name matches twice, and the pack's tool group
  fails to load. The catalog's `auto-ontology` pack surfaces this when the host already carries its
  server. Keep exactly one side: `enabled: false` on the pack's `mcp.json` entry, or remove the
  host's wiring.
- **A run of a data pack like `auto-ontology` aborts or answers in prose after minutes** — its
  `ask_question` tool runs a full text-to-SQL agent that can take a minute or more, and it is wrapped
  by two shorter defaults: the MCP client's per-request timeout (20 seconds) and the platform's LLM
  interaction timeout (60 seconds, `embabel.agent.platform.llm-operations.prompts.default-timeout`).
  The call is cut off mid-flight, the interaction retries from scratch, and the loop never lands.
  Raise both above the tool's worst case — e.g. `SPRING_APPLICATION_JSON='{"spring":{"ai":{"mcp":
  {"client":{"request-timeout":"3m"}}}},"embabel":{"agent":{"platform":{"llm-operations":{"prompts"
  :{"default-timeout":"300s"}}}}}}'` — and confirm the boot log prints `timeout=300s`.
- **The page loads but offers no goals** — `EMBABEL_SMITH_SOURCE` did not reach the boot, which
  resolved its default `folder:./agent-specs` against the module's own directory. Re-boot with the
  variable set (§3).
- **`spec source '…' contains no agent specs`** — `folder:` named a pack rather than a directory of
  packs (§1).
- **A run is slow and ends failed with a connection error** — no endpoint is configured. There is
  no configuration check to fail; the platform's retries are what makes it slow.
- **A port is already taken** — `SERVER_PORT=` moves the surface; 18030 is its default.

## Where to look next

| Task | Page |
| --- | --- |
| Turn a sentence into the pack you just ran | [`build-a-pack.md`](build-a-pack.md) |
| Every other served surface, and the Docker tracks | [`quickstart-runtime.md`](quickstart-runtime.md) |
| How ingest, planning and the trace work | [`../architecture/runtime.md`](../architecture/runtime.md) |
| The surface's endpoint and configuration detail | [`../../modules/runtime/runtime-copilotkit/README.md`](../../modules/runtime/runtime-copilotkit/README.md) |
