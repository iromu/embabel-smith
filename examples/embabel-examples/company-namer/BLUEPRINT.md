# Company Namer

Suggest company names for a business brief and report whether each suggested `.com` domain is
already in use. The naming is a structured LLM call; the availability check is not a model call at
all — it resolves the domain through Java's DNS resolver, so it costs nothing and needs no
availability API or API key. A domain with DNS records is reported as in use; one without records is
reported as *potentially* available and still needs a registrar. The upstream README files it under
"Combining generative and deterministic actions" and runs it with
`x "Suggest company names for a sustainable accounting platform"`.

Sources: `examples-java/src/main/java/com/embabel/example/companynamer/CompanyNamer.java`
(`@Agent` at lines 42-45, named `JavaCompanyNamer`, description "Suggest company names and check
whether their domain names have DNS records"), `DomainAvailability.java` and
`DomainAvailabilityService.java`. Java only — no Kotlin twin.

## Agent: `company-namer`

### Entry point and goal

A run is given the business brief (`UserInput`) and returns the name suggestions. The source's goal
is the `@AchievesGoal` on `checkDomains` (lines 72-77), description "Suggest company names with
matching domain-name checks", exported remotely as `nameCompanyJava`. The pack exports that one
goal, with the source's description, and its output type is `CompanyNameIdeas` rather than the
source's `CompanyNamingReport`: the action that produced `CompanyNamingReport` is the DNS step the
pack cannot carry, and a goal type no step can produce is a goal no plan can reach. So the pack's
run ends one action earlier than the source's, and the suggestions it returns carry no availability
verdict.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `suggestNames` | `UserInput` → `CompanyNameIdeas` | Eight memorable company names for the brief, each with a concise rationale and one matching fully qualified `.com` domain of letters, digits and hyphens, all distinct, and explicitly no claim that a domain is available |

The source calls it with `ai.withDefaultLlm()` (line 56); the pack names no model, so the default
resolver's model serves the step.

### Types

- `CompanyNameIdeas` — `ideas`. Upstream's `ideas` is a `List<CompanyNameIdea>`
  (`name`, `domain`, `rationale`, line 27), so the property is flattened to a `string` and the
  per-idea shape is stated in its description instead of in a schema.
- Not declared, because no step or goal uses them: `CompanyNameIdea` (line 27),
  `CheckedCompanyName` (line 33), `CompanyNamingReport` (line 36) and `DomainAvailability`
  (`DomainAvailability.java` lines 18-27, with its `Status` enum of `IN_USE`,
  `POTENTIALLY_AVAILABLE` and `UNKNOWN`). They belong to the action the pack cannot carry.

### Not expressible in the spec format

- **The deterministic DNS action** — `checkDomains` (lines 78-87), which maps each idea through
  `domainAvailabilityService.check(idea.domain())` (lines 80-84) and wraps the results in a
  `CompanyNamingReport` (line 86). It sends no prompt, and every spec step is prompt-backed
  (invariant 3), so it has no form. The pack does not fold it into another step: the naming step is
  the pack's last action, and the run returns the ideas. This is the case the format cannot
  represent at all — a capability that is a lookup, not a prompt.
- **Telling the naming step to check domains would not be the same capability, and the source prompt
  says the opposite.** Lines 66-67 read "Domain availability will be checked separately, / so do not
  claim that a domain is available", so a prose instruction to consider availability would contradict
  the transcribed prompt and substitute a model's guess about a domain for a resolver answer. What the
  source actually does is normalize the domain (IDN to ASCII, lowercase, trailing dot stripped) and
  reject it if it fails the domain pattern (`DomainAvailabilityService.java` lines 78-88, 31-32),
  then call `InetAddress.getAllByName` through a `DnsResolver` seam (lines 34, 38, 92-93), and report
  three states with an explanation each: `IN_USE` when records exist, `POTENTIALLY_AVAILABLE` when
  `UnknownHostException` says none were found — still to be confirmed with a registrar — and
  `UNKNOWN` when the lookup itself failed or the name was invalid (lines 45-76). A generated pack can
  neither perform a DNS query nor distinguish a conclusive answer from an inconclusive one.
- **The injected service** — the field and constructor taking `DomainAvailabilityService` (lines 48-52)
  and the service's own `@Service` (line 28). A pack carries data and prompts, so there is nothing to
  inject and no seam to substitute for tests (the package-private `DnsResolver` constructor, line 41).
- **The result cache** — `cache.computeIfAbsent(normalizedDomain, this::resolve)` (lines 35, 55), which
  keeps repeat lookups of the same domain free. No pack-level or step-level caching key exists.
- **`@Export(remote = true, name = "nameCompanyJava", startingInputTypes = {UserInput.class})`** (line
  74-77). `GoalSpec.emit` hardcodes `Export(local = true)`, so the goal's publication over MCP or A2A
  and the published tool name `nameCompanyJava` are lost — the pack's goal is local-only.
  `startingInputTypes` has no counterpart either; what a run may start from follows from the steps'
  declared inputs.
- **The stream computation** — `companyNameIdeas.ideas().stream().map(…).toList()` (lines 80-85), a
  per-item code transformation over a list-valued input. A step transforms its inputs by prompting,
  and it names inputs by type, so it cannot iterate a property of an input.
- **The agent's registration names** — `name = "JavaCompanyNamer"` and `beanName = "javaCompanyNamer"`
  (lines 42-45). The manifest carries `name` (the pack's own) and `version`; a pack is identified by its
  directory, not by a Spring bean name.

### Goals not carried

None. The class declares one `@AchievesGoal` (lines 72-77) and it is the exported goal — with its
output type moved to the type the pack can actually reach, as above, and with its remote publication
lost.
