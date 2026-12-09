# prepper

An Embabel retelling of CrewAI's "Prep for a Meeting" agent — the
reimplementation [`embabel/prepper`](https://github.com/embabel/prepper) makes of it. Given a
meeting — its context, its objective and its participants — the agent researches every participant
and their company, analyses the industry the meeting sits in, develops the strategy for the
meeting, and compiles it all into a briefing. `PrepperAgent` is a single `@Agent`
(`PrepperAgent.java:28`) declaring four `@Action`s, and the four roles are `RoleGoalBackstory`
actors on a configuration record (`PrepperConfig.java:29-32`) handed to each model call. Upstream
reaches the web through Docker Desktop's MCP gateway — Brave web search, Wikipedia, LinkedIn — and
this pack replaces those three MCP tools with three skills carrying JavaScript scripts.

Sources: `embabel/prepper` at `a2f9dd8` (2026-11-06) —
`src/main/java/com/embabel/prepper/agent/PrepperAgent.java`, `Domain.java`, `ContactService.java`,
`PrepperConfig.java`, `ResearchedParticipantRepository.java`, and the `prep` command in
`src/main/java/com/embabel/prepper/shell/PrepperShell.java`.

## Agent `prepper`

**Entry point and goal.** Upstream a run starts from the `prep` shell command, which collects
context, objective and participants from the console (`PrepperShell.java:33-56`) and invokes the
agent with a `Domain.Meeting` (`:70-74`); the exported goal is the `@AchievesGoal` on
`produceBriefing` (`PrepperAgent.java:107-108`), "Produce a briefing for the meeting", exported
remotely from `Domain.Meeting`. The pack's run is given a `UserInput` and returns `Briefing`, the
exported goal's `outputTypeName`. `defineMeeting` derives the `Meeting` from the request — the
legitimate conversion the `embabel-examples` README names for a domain entry type ("a real
conversion rather than a fabrication"), and the one step the source has no prompt for; the console
collection it replaces is recorded under **changes what the run does** below.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `defineMeeting` | `UserInput` → `Meeting` | No upstream prompt — the entry is the console collection. The pack prompts for the three fields from the request: the context, the objective, and the participants each named as the request names them. |
| `researchParticipants` | `Meeting` → `Participants` | Upstream the researcher's prompt (`PrepperAgent.java:51-60`) run once per participant through `parallelMap` (`:45-47`): "Conduct comprehensive research on this individual and company … Do your best to populate email address." The pack keeps the wording, plural to every participant in one call, and names the three skills that stand where the MCP tools were. |
| `analyzeIndustry` | `Meeting`, `Participants` → `IndustryAnalysis` | Upstream `:72-84` verbatim: the industry's trends, challenges and opportunities, with participants and purpose interpolated. |
| `formulateMeetingStrategy` | `Meeting`, `Participants`, `IndustryAnalysis` → `MeetingStrategy` | Upstream `:95-103`: "Develop strategic talking points, questions, and discussion angles for the meeting based on the research and industry analysis conducted". |
| `produceBriefing` | `Meeting`, `Participants`, `IndustryAnalysis`, `MeetingStrategy` → `Briefing` | Upstream `:117-122`: "Compile all the information given into a briefing for the meeting. Consolidate research, analysis, and strategic insights." |

The five steps chain: `defineMeeting` produces the `Meeting` every other step reads, and
`produceBriefing`'s `Briefing` is the goal's output type.

**Types.** The source's records, one `DynamicTypeDef` each. `Meeting(context, objective,
participants)` (`Domain.java:33-44`) — `participants` is a `List<String>` flattened to a `string`,
keeping the record's own description of how participants are identified (`:36`). `Contact(name,
email, writeup)` (`:58`, the persisted shape of `NewContact`, `:46-50`) is the element shape of
`Participants` upstream, and the pack does not declare it: the format's types are flat
own-properties, so `Participants` cannot name `Contact` as its element, and no step reads or writes
a `Contact` — a declaration would be a type no step connects. `Participants` (`:136-147`) carries
the researched participants as one `string`, one line per participant, the shape `contribution()`
(`:142-146`) rendered.
`IndustryAnalysis(analysis)` (`:149-152`) and `MeetingStrategy(strategy)` (`:154-159`, description
from the record's `@JsonPropertyDescription`). `Briefing` (`:161-167`) nests the other four records
alongside the briefing text; the pack's `Briefing` carries the briefing document only — the four
components stay on the blackboard as the types their steps produce, and the shell entry point
returned only `briefing.briefing()` (`PrepperShell.java:75`).

**The three skills, in place of the MCP gateway.** Upstream the web was Docker Desktop's MCP
gateway with three servers enabled: Brave web search (`mcp/brave-search`, the Brave Search API
behind `BRAVE_API_KEY`), Wikipedia (`mcp/wikipedia-mcp`, no credential) and LinkedIn
(`linkedin-mcp-server`, the operator's `li_at` session cookie). The pack carries the same three
capabilities as skills under `skills/`, each a `SKILL.md` beside one JavaScript script, and
`researchParticipants` declares all three by name:

- `web-search` — `scripts/search.js` calls the Brave Search API and prints titled, linked results.
  Needs `BRAVE_API_KEY`.
- `wikipedia` — `scripts/lookup.js` searches Wikipedia and prints the hits plus the top hit's
  summary. Public API, no credential.
- `linkedin` — `scripts/profile.js` reads a profile page — the JSON-LD block LinkedIn embeds,
  falling back to title and description — with the operator's `li_at` cookie from
  `LINKEDIN_COOKIE` when one is set. LinkedIn publishes no public read API; the upstream server
  drove a browser instead, and the script is the page-reading remnant of that.

The scripts are plain ECMAScript against the portable surface
([`docs/architecture/skill-scripts.md`](../../../docs/architecture/skill-scripts.md)): they run
under the process script engine's `node` and refuse with a named reason under the in-JVM GraalJS
engine, which denies network. Two boundaries follow from where they run. The runtime's process
engine withholds the host environment outside its allowlist (`PATH`, `HOME`, and a dozen others),
so neither key reaches a run unless the deployment supplies it — the scripts say so on stderr
rather than guessing, and the research step's prompt records a refusal as a fact rather than
stopping. And the scripts are the one part of a published skill a reader can run by hand:
`BRAVE_API_KEY=… node search.js "query"` is the manual form.

**Not expressible in the spec format — loses a capability.**

- `@Export(remote = true, startingInputTypes = {Domain.Meeting.class})`
  (`PrepperAgent.java:108`) — `GoalSpec.emit` hardcodes `Export(local = true)` from `UserInput`, so
  the pack's goal is local-only and its starting type is the request, not the domain argument.
- The four `RoleGoalBackstory` personas — `researcher`, `industryAnalyzer`, `meetingStrategist`,
  `briefingWriter` (`PrepperConfig.java:29-32`) — passed to the model calls as prompt elements. A
  step has no persona key, so the pack's steps are undifferentiated apart from their prompts.
- `ContactService` and `ResearchedParticipantRepository` (`ContactService.java:36-51`) —
  resolve-or-create against a JPA repository, a deterministic service with no prompt. The pack's
  research step produces the writeups directly; no contact store survives the conversion.
- `config.maxConcurrency()` (`PrepperConfig.java:33`) — Spring configuration with no key.

**Not expressible in the spec format — changes what the run does.**

- `embabel.parallelMap(meeting.participants(), config.maxConcurrency(), …)`
  (`PrepperAgent.java:45-47`) — fan-out: one research call per participant, `maxConcurrency` at a
  time. The pack's `researchParticipants` is one model call asked to cover every participant.
- The `prep` console collection (`PrepperShell.java:38-56`) — a human-in-the-loop entry with no HITL
  step type, so `defineMeeting` derives the `Meeting` from the model instead: the run no longer
  stops and asks for context, objective and participants, and a vague request is completed by the
  model rather than by an answer.
- Upstream `formulateMeetingStrategy` declares `industryAnalysis` but its template interpolates only
  participants and purpose (`PrepperAgent.java:95-103`, stray `),` at `:101` included); the pack
  names `{{industryAnalysis.analysis}}` in the prompt, because the prompt claims to build on the
  analysis.
- Upstream `produceBriefing` interpolates only purpose and participants
  (`PrepperAgent.java:117-122`); the pack names all four declared inputs, which is what "all the
  information given" asks for.
- Upstream `Domain.Briefing` nested the four components alongside the text
  (`Domain.java:161-167`); the pack's goal output carries the briefing document only.

**Goals not carried.** None — `produceBriefing` is the only `@AchievesGoal`, and it is the exported
goal.
