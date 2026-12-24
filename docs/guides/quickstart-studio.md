# Build your first agent in the studio in 10 minutes

You will describe an agent in one sentence, watch the builder turn it into a validated, scored,
security-scanned spec, and see the `BUILT` result in the studio's browser UI.

The studio is the product's end-user surface: it authors, builds and runs agent specs through the same
builder and runtime the CLI uses. This page gets you to that first build with nothing but a JDK and a
model endpoint — no database, no Docker, no account.

## Before you start

- **JDK 25** — check with `java -version` (the root `pom.xml` pins `<java.version>25</java.version>`).
- **Maven** — the repo ships a wrapper; `./mvnw -v` works from a fresh clone with only the JDK.
- **A model endpoint** — four environment variables pointing at any OpenAI-compatible backend. Nothing
  is baked into any artifact, so the build has nowhere to call without them:

  ```bash
  export OPENAI_CUSTOM_BASE_URL=<your-endpoint-url> \
         OPENAI_CUSTOM_API_KEY=<your-key> \
         OPENAI_CUSTOM_MODELS=<comma-separated-model-names> \
         EMBABEL_MODELS_DEFAULT_LLM=<the-model-to-use>
  ```

That is the whole list. The studio boots and serves its UI with storage unbound; the Build pane needs
no database.

## 1. Install the studio and its dependencies

From the repository root, install the studio module and everything upstream of it into your local repo:

```bash
./mvnw install -DskipTests -DskipITs -pl modules/studio -am
```

You should see:

```
[INFO] BUILD SUCCESS
```

Not what you got? A Checkstyle failure here is almost always style rules running before compilation;
read the *first* error and fix that file, or re-run with `-Dcheckstyle.skip` to get past a known-clean
tree. The reactor stops at the first failing module.

## 2. Start the studio

With the four endpoint variables exported, boot the app:

```bash
./mvnw -pl modules/studio spring-boot:run
```

You should see Tomcat bind and the app report started:

```
Tomcat started on port 8080 (http) with context path '/'
Started EmbabelSmithStudioApplication in 5 seconds
```

Confirm the endpoint resolved before spending a build discovering it:

```bash
curl -s http://localhost:8080/api/status
```

You should see your default model named and no error:

```json
{"configured":true,"model":"<your-default-model>","error":null}
```

Not what you got? Two common cases:

- **`"configured":false`** — the four variables are unset or misspelled. Export them and restart the
  app; the studio reads them at boot.
- **Port 8080 already taken** — run with `SERVER_PORT=18080 ./mvnw -pl modules/studio spring-boot:run`
  and open `http://localhost:18080`.

## 3. Describe an agent and build it

Open the studio at `http://localhost:8080`. The start screen greets you with three doors; pick the first:

<img src="../assets/quickstart-studio-start.png" width="100%" alt="The studio start screen: a Get started card over the graph backdrop, offering three doors — Build an agent or skill, Open stored packs, Continue on the canvas." />

Click **Build an agent or skill** (or go straight to `/author`). The Build pane opens empty:

<img src="../assets/quickstart-studio-author-empty.png" width="100%" alt="The Build pane in its empty state: a Describe & publish section with a description box, Target and Model selects, and a green Build button, above a Result card reading Nothing built yet." />

In the **Describe the spec** box, type a sentence describing the agent you want — for example:

```text
An agent spec that explains a topic in plain language and posts it as a background message
```

Leave **Target** at `agent-spec`, leave **Model** empty to use the default, and click **Build**.

The build makes several model calls — generate, validate, evaluate and refine — so expect it to take a
few minutes. Watch the whole run narrated, with the stage chain and the live model stream:

<video src="../assets/quickstart-studio-build.mp4" controls width="100%" alt="A narrated walkthrough of one studio build: boot checks, the three welcome doors, the description typed into the Build pane, the ten-stage progress chain with the model stream drawing the agent graph live, the eval and score gates, the security scan, the lifecycle stamp, and the BUILT result card landing.">Your browser does not support embedded video — the same flow is captured step by step below.</video>

During the generate stage the Model Stream card streams the model's raw output first:

<img src="../assets/quickstart-studio-raw-stream.gif" width="100%" alt="The Model Stream card in Raw view during the generate stage: the model's raw output streams into the panel line by line while the PROGRESS card above advances through the stage chain and the run log streams beneath." />

Switch to **Graph** and the same stream draws the agent graph live, node by node, as the model's
pieces close:

<img src="../assets/quickstart-studio-model-stream-nodes.gif" width="100%" alt="The Model Stream card in Graph view during the generate stage: step nodes appear one by one — Briefing, Meeting, Participants, IndustryAnalysis — each wired to the goal node as the model produces them." />

## 4. See it work

When the build finishes, the **Result** card fills in:

<img src="../assets/quickstart-studio-result.png" width="100%" alt="The Build pane after a successful build: the Result card shows a green BUILT badge, pack plain_language_explainer, score 1.000, security SAFE at T1_COMMUNITY, and lifecycle INCUBATING." />

You should see:

```text
BUILT   pack: <a-name-derived-from-your-description>   score: 1.000
security: SAFE   (0 critical, 0 warning) at T1_COMMUNITY
lifecycle: INCUBATING   baseline: 1.000
```

`BUILT` means your sentence became a real agent spec: generated, structurally validated, run against its
own eval tasks and scored, statically security-scanned, and stamped with a lifecycle state — all before
anything was written to disk. The pack name is derived from your description, so two different sentences
produce two different packs.

Not what you got?

- **`BLOCKED` badge** — the build stopped at a gate (input, eval score below threshold, or a CRITICAL
  security finding). The issue text under the badge names which gate and why; refine your description and
  build again.
- **`model not configured` banner** — the endpoint variables did not reach this process. Restart the app
  with them exported (step 2).

## What just happened

You turned one sentence into an agent spec without writing any YAML: the builder generated the steps, the
runtime's planner would chain them by their types at run time, and every gate — validation, eval, security,
lifecycle — ran before the spec was considered built. An agent here is data, not a compiled binary.

## Next steps

- [Runtime quickstart](quickstart-runtime.md) — boot a runtime over an agent-spec source and execute
  an exported goal, every surface, with and without Docker.
- [Operate the studio](operate-the-studio.md) — storage, the full route table, and the dev Postgres.
- [The agent spec format](../reference/spec-format.md) — what the spec you just built actually contains.
