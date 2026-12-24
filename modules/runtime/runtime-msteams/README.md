# runtime-msteams

The MS Teams surface over the runtime engine. The module depends on the runtime's
`runtime-common` module for the engine and runs it in-process behind a servlet host: one
Bot Framework messaging endpoint, `POST /api/messages`, answers a message activity with
the run the engine performs — its reply carried as text or as an Adaptive Card — and a
boot stays up until it is asked to stop.

The layer is thin on purpose. Microsoft's current SDKs — the Teams SDK and the Microsoft
365 Agents SDK — ship TypeScript, C# and Python lines only, and the Bot Framework Java
SDK this module would otherwise build on has been unmaintained since 2022 (`bot-builder`
4.14.3, October 2022). So the module speaks the Bot Framework HTTP contract directly:
activity routing, the signed-activity-token verification, the Adaptive Card JSON, and
the connector REST send. What it does not carry is everything an SDK would add — no
middleware pipeline, no state store, no dialog system.

```bash
make run-msteams
```

The target installs the module and its dependencies (`-DskipTests -am`, because
`spring-boot:run` cannot be given `-am`) and then boots it with `SERVER_PORT` — 18031 by
default — `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER`, nothing baked.

**Read this before starting it.** It is a local development surface: auth is off by
default, there is no TLS, and no localhost bind. Anyone who can reach the port can start
a real GOAP run and pay for its model calls.

## Endpoints

### The messaging endpoint — this module's own code

| Path | Method | What answers it |
| --- | --- | --- |
| `/api/messages` | POST | one Bot Framework activity in, the surface's reply activities out — the reply activities under `activities` in echo mode, an empty list in connector mode, where the reply travels through the Bot Framework connector instead |

What each activity becomes:

| Activity | Becomes |
| --- | --- |
| `message` | a run of `AgentSpecRunService` — the goal is the engine's to choose, the way every goal-less surface leaves it — answered with the run's report: the goal's output on success, the run's error on failure. A team message's `<at>` mention markup is stripped before the run reads it. A message with no text is acknowledged and runs nothing |
| `conversationUpdate` | the disclosure greeting when the update added the bot (its own id stands among the members added) **or** a new participant (a member other than the bot) — the two moments the EU AI Act's Article 50 transparency guidance names; nothing otherwise |
| `invoke` named `typing` | acknowledged silently |
| `invoke` carrying a message | a run — the card-action contract below |
| everything else | acknowledged; reactions, read receipts and installation updates do nothing |

**The card-action contract.** An Adaptive Card `Action.Submit` whose data carries a
`message` — under any of the three names `message`, `input` or `text` — starts a run with
that text, and the run's reply arrives as the next message. Any other invoke is
acknowledged: `signin`/token prompts are not served, there is no SSO in this surface.

## Why Adaptive Cards, not A2UI

Teams' chat renderer is **Adaptive Cards** (JSON, schema v1.5) — not HTML/DOM/Lit/Vue.
The other runtime surfaces emit browser DOM:

- **runtime-a2ui** serves layout documents rendered by Vue + `@a2ui/lit` web components
  (18 basic catalog components + Code + Chart custom elements). All Lit-based WebComponents
  in a browser.
- **runtime-copilotkit** draws A2UI v1.0 messages via `<a2ui-surface>` web element — same
  A2UI vocabulary as runtime-a2ui, rendered in React.

Neither can render in Teams today: both produce browser-rendered DOM output, and no bridge
exists from a2ui or copilotkit to Adaptive Card JSON anywhere in the codebase. So this
module emits Adaptive Cards directly.

**The chart gap.** Adaptive Card element vocabulary (TextBlock, Image, ColumnSet, FactSet,
Container, Input.Text, Input.Toggle, Input.ChoiceSet, Action.Submit, Action.OpenUrl) is
different from but partially overlapping with A2UI's component set. The chart widget is the
one hard loss: **copilotkit and a2ui both draw it natively** (chart.js bar/line/pie on a
`<canvas>` — the table fallback fires only in a headless environment with no 2D context,
which never happens in a real browser). But Adaptive Cards have **no canvas/chart element**,
so a chart translated to Teams must fall back to a FactSet/table. The fallback is a property
of the *Teams renderer*, not of the A2UI Chart widget.

## The response-mapping card

The module carries its own emitter, `AdaptiveCardEmitter`: a pack whose spec declares a
`response` mapping answers a message with the rich card that mapping draws, and every
other run answers with the text card. Each declared field becomes a bold label and a
widget, read off the goal's structured output:

| Declared widget | Becomes |
| --- | --- |
| `text` | a wrapped `TextBlock` — a structured value reads as its JSON |
| `code` | a `TextBlock` with `fontType: Monospace` |
| `graph` | a `FactSet` — the first textual column labels each row and the numeric ones carry its values, the chart's fallback; with nothing numeric the widget degrades to its text form |

A run that failed, a pack that declares no mapping, or output that is not an object all
leave the text card standing. A chart becomes a `FactSet` in Teams unless a custom
adaptive-card element is registered in the tenant.

## The two delivery modes

`embabel-smith.msteams.delivery` decides where the reply travels:

- **`echo`** (default) — the reply rides the HTTP response under `activities`, the shape
  the Agents Playground reads when the activity carries `deliveryMode: expectReplies` —
  which the local-loop script's `--delivery-mode expectReplies` puts on every activity.
  A run slower than the client's patience is the echo mode's one weakness.
- **`connector`** — the endpoint acknowledges at once and the reply is sent through the
  Bot Framework connector's send-to-conversation API off a virtual thread, with one
  typing pulse before the run. This is what a real Teams channel needs: a channel that
  waits on a slow run times out and retries the delivery, and a retry is a second run.
  It needs the bot's `app-id` and `app-secret` — the connector's service token comes
  from the `botframework.com` tenant with the `https://api.botframework.com/.default`
  scope — and the boot refuses to start without them.

## The local loop: Microsoft 365 Agents Playground

[Microsoft 365 Agents Playground](https://learn.microsoft.com/en-us/microsoftteams/platform/toolkit/debug-your-agents-playground)
is the local testing environment — the successor to the Bot Framework emulator and the
Teams App Test Tool. It emulates the Teams client and the Bot Framework service with mock
data: no Microsoft 365 developer tenant, no app registration, no custom-app-upload
permissions and no tunneling service are needed. It renders Adaptive Cards with the same
technology Teams uses, and its *Mock an Activity* menu fires the Teams events — member
joins, channel renames, custom `messageReaction` payloads — at your endpoint.

```bash
# the module, running
make run-msteams

# in another terminal, from the repo root
modules/runtime/runtime-msteams/scripts/dev-loop.sh
```

The script installs the Playground — its `package.json`, `package-lock.json`, `node_modules/`
and `devTools/` are gitignored dev state beside the pom — and points the tester at
`http://localhost:${SERVER_PORT:-18031}/api/messages`, the port `make run-msteams` boots on.
It starts the tester in `expectReplies` delivery mode — the mode under which the Playground
renders the reply the module echoes on the HTTP response; without it an echoed reply is
silently dropped.

Notes from the Playground documentation that shape this surface:

- The standalone Playground defaults to the `msteams` channel; the `emulator` channel
  (what Agents Toolkit launches) does not offer the Teams-specific mock activities. Set
  `DEFAULT_CHANNEL_ID=msteams` or pass `--channel-id msteams` for those.
- When the bot needs authentication, Playground is configured with `AUTH_CLIENT_ID`,
  `AUTH_CLIENT_SECRET` and `AUTH_TENANT_ID` (or `--client-id`/`--client-secret`/
  `--tenant-id`) and then signs the activities it sends — the same configuration the
  `auth-enabled` switch verifies against.
- A `.m365agentsplayground.yml` in the working directory customizes the mock Teams
  context (chats, teams, users); the built-in defaults need no file.

## The real Teams loop

1. Register the bot (Azure Bot resource or the Teams developer portal) and note its
   Microsoft App ID and client secret.
2. Point the bot's messaging endpoint at `https://<your-host>/api/messages`. For a bot
   running locally during development, host it with
   [dev tunnels](https://learn.microsoft.com/en-us/azure/developer/dev-tunnels/get-started):
   `devtunnel host -p 18031 --protocol http --allow-anonymous`, then set the endpoint to
   the tunnel URL. The tunnel URL changes when the tunnel restarts; update the endpoint
   with it.
3. Set `EMBABEL_SMITH_MSTEAMS_APP_ID` and `EMBABEL_SMITH_MSTEAMS_APP_SECRET`,
   `EMBABEL_SMITH_MSTEAMS_DELIVERY=connector` and `EMBABEL_SMITH_MSTEAMS_AUTH_ENABLED=true`.
   With auth on, every incoming activity must carry a token the Bot Framework signed —
   verified against the service's static OpenID metadata
   (`https://login.botframework.com/v1/.well-known/openidconfiguration`): RS256 against
   its JWKS document, the issuer the metadata states, the audience the bot's App ID, the
   validity period with the five-minute skew, and the token's `serviceUrl` claim against
   the activity's own. A refusal is a 403 and never reaches the engine.
4. Upload the app package (or chat with the bot by its App ID for basic testing) and
   validate the full functionality in the Teams client — the Playground is the inner
   loop, not the outer one.

## Configuration

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_SOURCE` | `embabel-smith.source` | the spec source every run executes against — `folder:<path>` or `git:<url>[#ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory |
| `EMBABEL_SMITH_TRUST_TIER` | `embabel-smith.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`. The tier is configured once for the endpoint because a Teams message carries no caller identity to select one from |
| `EMBABEL_SMITH_MSTEAMS_APP_ID` | `embabel-smith.msteams.app-id` | the bot's Microsoft App ID: the audience the signed activity token carries, and the client id the connector's service token is requested with. Empty for the local loop |
| `EMBABEL_SMITH_MSTEAMS_APP_SECRET` | `embabel-smith.msteams.app-secret` | the bot's App secret, for the connector's service token only. Never needed by the echo delivery |
| `EMBABEL_SMITH_MSTEAMS_AUTH_ENABLED` | `embabel-smith.msteams.auth-enabled` | verify the Bot Framework's signed activity tokens; off by default for the Playground loop. Needs the app-id |
| `EMBABEL_SMITH_MSTEAMS_OPENID_METADATA_URL` | `embabel-smith.msteams.openid-metadata-url` | the Bot Framework's static OpenID metadata document; its `jwks_uri` names the signing keys |
| `EMBABEL_SMITH_MSTEAMS_DELIVERY` | `embabel-smith.msteams.delivery` | `echo` or `connector`; defaults to `echo` |
| `EMBABEL_SMITH_MSTEAMS_CARDS_ENABLED` | `embabel-smith.msteams.cards-enabled` | render the reply as an Adaptive Card 1.5 attachment; off, the reply is the text itself. On by default |
| `EMBABEL_SMITH_MSTEAMS_GREETING` | `embabel-smith.msteams.greeting` | the disclosure greeting a `conversationUpdate` earns; the default is the Article 50 AI-disclosure text, and `[Bot Name]` in it resolves to the bot's display name at send time |
| `SERVER_PORT` | `server.port` | defaults to `18031`; 8080 belongs to other local services |
| `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED` | `embabel-smith.admin-client.enabled` | the run listing an admin observer pulls; on by default, as on the other served surfaces |
| `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS`, `ANTHROPIC_API_KEY`, `EMBABEL_MODELS_DEFAULT_LLM` | the platform's model providers | the endpoint, its key and the model list. `application.yml` feeds an unconfigured provider an inert but well-formed sentinel, so the host always boots — a real run needs a live endpoint |

## What the surface deliberately is not

- **No SSO, no token exchange.** An invoke that asks the user to sign in is acknowledged,
  not answered: there is no OAuth card, no `signin/verifyState` handler, no token
  passthrough to downstream services.
- **No tabs, no message extensions, no meetings, no adaptive-card refreshes.** The
  conversational surface is the whole of it: messages, conversation updates and the
  invokes above.
- **No proactive sends beyond the connector client.** The client can send to any
  conversation the incoming activity named; nothing here schedules or initiates a
  conversation of its own.
- **One typing pulse.** The indicator fades after a few seconds, so a long run goes
  quiet again; a second pulse would need a scheduler this thin layer does not carry.
- **No native image profile yet.** The module boots as a JVM application; the `-Pnative`
  build is the A2A surface's story for now.

The runtime-facing version of this surface is `docs/architecture/runtime.md` §MS Teams
surface.
