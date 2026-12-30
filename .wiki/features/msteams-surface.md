---
title: "The MS Teams surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-msteams/pom.xml"
  - "modules/runtime/runtime-msteams/README.md"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/MsTeamsSurfaceApplication.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/MessagesController.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/ActivityRouter.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/AdaptiveCardEmitter.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/AdaptiveCards.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/ActivityJwtValidator.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/BotConnectorClient.java"
  - "modules/runtime/runtime-msteams/src/main/java/org/iromu/embabel/smith/msteams/MsTeamsSurfaceProperties.java"
  - "modules/runtime/runtime-msteams/src/main/resources/application.yml"
  - "modules/runtime/runtime-msteams/scripts/dev-loop.sh"
  - "docs/architecture/runtime.md"
updated_at: "2026-12-25"
---

# The MS Teams surface

`modules/runtime/runtime-msteams` answers a Microsoft Teams message with a run of the engine. It is
the product's chat surface inside Teams itself: one Bot Framework messaging endpoint,
`POST /api/messages`, takes an activity and returns the run's reply as text or as an Adaptive Card.
The module depends on `runtime-common` (the engine) and runs it in-process behind a servlet host —
the same shape as [[a2ui-surface]] and [[copilotkit-surface]] — but it speaks the Bot Framework HTTP
contract **directly**, because every current Microsoft SDK ships TypeScript, C# or Python only and
the Bot Framework Java SDK has been unmaintained since 2022. What that skips is everything an SDK
would add: no middleware pipeline, no state store, no dialog system.

## How you run it

`make run-msteams` installs the module and boots it on port **18031** (`SERVER_PORT` overrides; 8080
belongs to other local services) with `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER`, nothing
baked. Read the warning before starting it: auth is off by default, there is no TLS, and anyone who
can reach the port can start a real GOAP run and pay for its model calls. The inner loop is the
Microsoft 365 Agents Playground — `scripts/dev-loop.sh` installs the tester beside the pom (its npm
state is gitignored dev state) and points it at the endpoint in `expectReplies` delivery mode, the
mode under which the Playground renders an echoed reply; without it an echoed reply is silently
dropped. The outer loop registers a real bot, tunnels the port, and switches to connector delivery
with signed-activity verification on.

## Activities become runs, greetings, or nothing

`ActivityRouter` decides what each activity earns: a `message` runs the engine's chosen goal (a
team message's `<at>` mention markup is stripped first; a textless message is acknowledged and runs
nothing); a `conversationUpdate` that added the bot or a new participant earns the **disclosure
greeting** — the EU AI Act Article 50 transparency text, `[Bot Name]` resolved at send time; a
`typing` invoke is acknowledged silently; an invoke carrying a `message` (under any of the names
`message`, `input` or `text`) starts a run with that text — the card-action contract; everything else
is acknowledged. There is no SSO: a `signin` invoke is acknowledged, not answered.

## Why Adaptive Cards, not A2UI

Teams' renderer is Adaptive Cards (JSON, schema v1.5), not browser DOM. The sibling surfaces emit
A2UI documents rendered by Lit web components ([[a2ui-surface]]) or React ([[copilotkit-surface]]),
and no bridge from either vocabulary to Adaptive Card JSON exists anywhere in the codebase — so this
module carries its own emitter, `AdaptiveCardEmitter`. A specification whose spec declares a `response`
mapping ([[agent-spec-format]]) gets the rich card: each declared field becomes a bold label plus a
widget read off the goal's structured output — `text` wraps a `TextBlock`, `code` a monospace
`TextBlock`, `graph` a `FactSet` table. That last row is the **chart gap**: Adaptive Cards have no
canvas element, so a chart degrades to a table in Teams — a property of the Teams renderer, not of
the A2UI Chart widget. Every other run answers with the plain text card.

## Two delivery modes

`embabel-smith.msteams.delivery` decides where the reply travels. **echo** (default) rides the HTTP
response under `activities` — the Playground's shape — and its one weakness is a run slower than the
client's patience. **connector** acknowledges at once and sends the reply through the Bot Framework
connector's send-to-conversation API off a virtual thread, with one typing pulse before the run: a
real channel that waits on a slow run times out and retries, and a retry is a second run. Connector
mode needs the bot's app-id and app-secret and refuses to boot without them. With
`auth-enabled`, every incoming activity must carry a Bot Framework-signed token — RS256 against the
service's JWKS, issuer and audience checked, five-minute skew, the token's `serviceUrl` matched
against the activity's own; a refusal is a 403 that never reaches the engine
(`ActivityJwtValidator`).

## What the surface deliberately is not

No SSO or token exchange, no tabs, message extensions, meetings or card refreshes, no proactive
sends beyond replying to the conversation an activity named, one typing pulse only (a long run goes
quiet again), and no native image yet — the module boots as a JVM application while the `-Pnative`
build remains the A2A surface's story ([[native-binary]]). The enabled admin client adds the run
listing an admin observer pulls, as on the other served surfaces ([[admin-surface]]).

See [[embabel-smith-runtime]], [[a2ui-surface]], [[copilotkit-surface]], [[cli-surface]] and
[[agent-spec-format]].
