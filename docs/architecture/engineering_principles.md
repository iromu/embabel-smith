# Engineering Principles

## 1. Project Purpose

Embabel Smith is a platform for creating, validating, publishing and executing AI agents from declarative specifications.

The fundamental architectural principle is:

**An agent is a deployable data package, not a compiled Java application.**

The platform separates agent authoring from agent execution. Agent specifications must remain portable, independently versionable and executable without requiring generated application code.

All engineering decisions should reinforce this principle.

## 2. Architectural Philosophy

Organise the project around two complementary dimensions:

- **Platform responsibilities:** the capabilities provided by Embabel Smith.
- **Agent lifecycle:** the stages through which an agent progresses.

The platform should support the complete agent lifecycle:

1. Discover requirements and capabilities.
2. Build agent specifications.
3. Validate specifications and skills.
4. Publish agent packages.
5. Deploy agent packages.
6. Execute agents.
7. Inspect, evaluate and improve execution.

Keep these responsibilities distinct while providing coherent integration between them.

### Core architectural principles

- Prefer composition over inheritance.
- Prefer declarative specifications over imperative orchestration.
- Separate domain concepts from infrastructure implementations.
- Keep modules cohesive and explicitly bounded.
- Minimise coupling between independent platform capabilities.
- Make important architectural decisions explicit and documented.
- Prefer simple, extensible designs over premature abstractions.
- Avoid introducing dependencies without a clear architectural justification.

## 3. Platform Boundaries

The platform consists of the following principal responsibilities.

### Builder

Responsible for generating, refining and authoring agent specifications.

The builder must:

- Produce declarative agent specifications.
- Support composition of agents, goals, actions and skills.
- Keep authoring concerns separate from runtime execution.
- Avoid coupling generated specifications to implementation details.
- Support validation before publication.

### Specification Format

Responsible for the canonical representation of an agent.

The specification format must:

- Be independent of the builder and runtime implementations.
- Represent portable, versionable agent definitions.
- Have explicit validation and compatibility rules.
- Avoid embedding framework-specific runtime objects.
- Remain usable by independent tooling.

### Specification Sources

Responsible for loading, resolving, storing and publishing specifications.

Sources may include:

- Local filesystem.
- Git repositories.
- Remote registries.
- Other supported storage providers.

Storage and retrieval implementations must not leak into the specification model.

### Skill Evaluator

Responsible for inspecting and evaluating skills and other agent capabilities.

It should support:

- Structural validation.
- Capability inspection.
- Security and trust evaluation.
- Quality assessment.
- Compatibility checks.

Evaluation must happen before an agent package is trusted or published.

### Runtime

Responsible for deploying and executing agent specifications.

The runtime must:

- Load specifications without requiring compilation.
- Translate declarative specifications into executable runtime constructs.
- Keep execution independent of the builder.
- Enforce runtime policies and lifecycle constraints.
- Provide execution inspection and tracing.
- Support predictable deployment and failure handling.

**The runtime must never depend on the builder.**

The runtime must not require generated Java source code or application compilation to execute an agent.

### Studio

Responsible for providing the user-facing platform experience.

It should orchestrate platform capabilities rather than duplicate their business logic.

Keep presentation, API and application orchestration separate from domain and runtime responsibilities.

### Integrations

External protocols and infrastructure integrations must remain isolated behind explicit boundaries.

Examples include:

- A2A.
- External tools.
- Model providers.
- Storage providers.
- Other agent platforms.

Integrations should be optional wherever practical and must not introduce unnecessary dependencies into the core domain.

## 4. Module and Dependency Rules

Maven modules must represent meaningful architectural boundaries.

Avoid creating modules solely to organise classes or technical layers.

### Dependency direction

Dependencies should flow towards stable domain concepts and contracts.

Expected relationships:

- Specification format depends on domain contracts.
- Specification sources depend on specification contracts.
- Builder depends on specification and domain contracts.
- Evaluator depends on specification contracts.
- Runtime depends on specification and domain contracts.
- Studio integrates the platform capabilities.
- Protocol integrations depend on the contracts they implement.

### Mandatory restrictions

1. Runtime must never depend on builder.
2. Specification format must never depend on runtime implementations.
3. Domain modules must not depend on infrastructure implementations.
4. Production modules must never depend on POC modules.
5. Optional integrations must not become mandatory core dependencies.
6. Avoid circular module dependencies.
7. Do not introduce dependencies between modules merely to reuse unrelated utility classes.

Use Maven Enforcer and architecture tests to enforce these boundaries where practical.

## 5. Domain and Model Separation

Maintain explicit separation between three representations:

### Authoring Model

Represents concepts used when creating and refining agents.

It may contain builder-specific abstractions and authoring conveniences.

### Specification Model

Represents the canonical portable agent definition.

It must remain independent of builder and runtime implementation details.

### Runtime Model

Represents the executable constructs required by the execution engine.

It may contain framework-specific objects and implementation details.

Conversions between these representations must be explicit.

Do not expose runtime implementation classes through public specification contracts.

Do not allow authoring conveniences to become accidental requirements of the runtime.

## 6. Project Structure

Keep the repository organised around architectural responsibilities.

A recommended structure is:

    embabel-smith/
    ├── pom.xml
    ├── README.md
    ├── AGENTS.md
    │
    ├── modules/
    │   ├── spec/                   the agent-spec contract: format + sources
    │   ├── trace/
    │   ├── model-endpoints/
    │   ├── testsupport/
    │   ├── builder/
    │   ├── tools/
    │   ├── skills/                 the skill machinery: script engine + evaluator
    │   ├── runtime/                the engine and its served surfaces
    │   ├── admin/                  the admin client + server
    │   └── studio/
    │
    ├── agent-specs/                the pack catalog
    ├── examples/
    ├── poc/                        frozen POC evidence, behind the poc profile
    ├── docs/
    │   ├── architecture/
    │   ├── concepts/
    │   ├── guides/
    │   ├── reference/
    │   ├── evidence/
    │   ├── decisions/
    │   └── research/
    │
    ├── docker/
    ├── scripts/
    └── .github/

This structure is a guiding convention, not a mandate to restructure existing modules without justification.

Preserve established module names and conventions unless there is a concrete architectural benefit to changing them.

## 7. Java Package Organisation

Prefer feature-oriented packages over purely technical layering.

For example:

    runtime/
    ├── deployment/
    ├── execution/
    ├── planning/
    ├── governance/
    ├── tracing/
    └── configuration/

Avoid organising entire modules exclusively around generic packages such as:

- controller
- service
- repository
- util
- common

Technical layers are appropriate within a cohesive feature where they clarify responsibilities.

Keep classes close to the domain capability they implement.

### Shared modules

Treat common and shared modules carefully.

Before adding a class to a shared module, ask:

- Does this concept genuinely belong to a shared architectural contract?
- Is it used by multiple independent modules?
- Does it introduce an inappropriate dependency?
- Would a more cohesive module be a better owner?

Do not turn common modules into dumping grounds for unrelated abstractions, utilities, models or implementation details.

## 8. Production, Experiments and Examples

Keep production code, experiments and examples separate.

### Production

Production modules contain supported platform capabilities.

They must not depend on experimental implementations.

### POC

The `poc/` directory contains:

- Architectural experiments.
- Alternative implementations.
- Performance investigations.
- Technology evaluations.
- Prototypes.

POCs must not become implicit production dependencies.

When promoting a POC into production:

1. Validate the architectural approach.
2. Identify the actual reusable domain concepts.
3. Implement the production design within the appropriate module.
4. Add appropriate tests and documentation.
5. Remove accidental experimental dependencies.

### Examples

Examples demonstrate supported platform capabilities.

Keep complete executable scenarios separate from test fixtures.

Examples should demonstrate public APIs and supported usage patterns rather than internal implementation details.

### Agent specification fixtures

Fixtures should support:

- Specification parsing.
- Validation.
- Compatibility testing.
- Runtime deployment.
- Regression testing.

Use representative real-world specifications wherever practical.

## 9. Testing Strategy

Tests must validate both individual behaviour and architectural integrity.

### Unit tests

Test domain logic, transformations, validation and individual capabilities independently.

### Integration tests

Verify interactions between platform modules and external integrations.

### Architecture tests

Enforce dependency restrictions and architectural boundaries.

### Compatibility tests

Verify specification compatibility across supported versions.

### End-to-end tests

Exercise complete agent lifecycles, including:

- Specification creation.
- Validation.
- Publication.
- Loading.
- Deployment.
- Execution.
- Inspection.

### Essential architectural invariants

Tests should establish that:

- Runtime does not depend on builder.
- Specifications remain independent of runtime implementations.
- Agents can execute without compilation.
- Invalid specifications cannot be published.
- Production code does not depend on POC code.
- Published specifications remain compatible with supported runtime versions.

Do not rely exclusively on unit tests to establish architectural correctness.

## 10. Documentation and Architecture Decisions

Documentation should be organised around concepts and user tasks.

Use the following categories:

- `architecture/`: system architecture and module boundaries.
- `concepts/`: agents, skills, goals, actions and planning.
- `guides/`: practical workflows and examples.
- `reference/`: schemas, APIs and configuration.
- `decisions/`: Architecture Decision Records (ADRs).
- `evidence/`: backlog, blockers and what is still open.
- `research/`: design inquiry and how the project got here.

Document decisions that have long-term architectural consequences.

In particular, maintain explicit decisions covering:

1. Agents as declarative data packages.
2. Runtime independence from builder.
3. Specification portability and versioning.
4. GOAP-based planning responsibilities.
5. Skill composition and deployment.
6. Security and trust evaluation.
7. Specification publication and lifecycle.

When changing an established architectural decision, update its documentation.

Avoid duplicating documentation across multiple locations.

## 11. Development Guidelines

When implementing a feature:

1. Identify the architectural responsibility.
2. Identify the owning module.
3. Understand existing domain concepts and contracts.
4. Reuse existing abstractions where appropriate.
5. Avoid introducing unnecessary dependencies.
6. Implement behaviour within the correct boundary.
7. Add unit and integration tests.
8. Update architecture documentation when necessary.

Before introducing a new module, abstraction or dependency, establish why existing boundaries are insufficient.

Prefer incremental refactoring over large-scale restructuring.

Do not perform unrelated cleanup while implementing a focused feature.

Preserve existing public APIs unless the task explicitly requires changing them.

Follow the existing Java, Maven, Spring and project-specific conventions.

## 12. Non-Goals and Anti-Patterns

Avoid the following architectural patterns:

- Compiling generated agent specifications into applications.
- Coupling the runtime to builder implementation details.
- Embedding framework-specific objects in portable specifications.
- Introducing a monolithic shared module.
- Creating modules for every individual feature.
- Mixing POC and production code.
- Treating examples as production dependencies.
- Duplicating domain logic in Studio controllers.
- Allowing external integrations to dictate core domain abstractions.
- Introducing abstractions without multiple meaningful use cases.
- Reorganising the repository purely for cosmetic consistency.
- Introducing unnecessary orchestration languages when declarative composition and planning are sufficient.

## 13. Guiding Principle

The repository is organised around the lifecycle of an agent, while the application is organised around the responsibilities of the platform.

Every architectural decision should reinforce the separation between:

- Creating agents.
- Describing agents.
- Validating agents.
- Publishing agents.
- Executing agents.
- Governing agents.

**Embabel Smith should remain a platform for creating, distributing, governing and executing agents, not a code generator that happens to run agents.**

## Evidence

- §4's mandatory restrictions are enforced: `maven-enforcer-plugin` runs `ban-poc-dependencies`
  (`modules/pom.xml`) and `ban-runtime-builder-dependency` (`modules/runtime/pom.xml`), which bans
  every `org.iromu.embabel.smith.builder` artifact from the runtime tree.
- The module boundaries are pinned by the architecture tests — `RuntimeArchitectureTest`,
  `BuilderArchitectureTest`, `StudioArchitectureTest`, `SkillEvaluatorArchitectureTest` and
  `AdminServerArchitectureTest`.
- §10's decision list is instantiated by the ADRs in [`decisions/`](../decisions/) (0001–0006).
