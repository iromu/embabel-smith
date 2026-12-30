# P3 Result: Blackboard Shape at Validation Time

## Question

What is on the blackboard at assistant-validation time, and what shape does a spec-generated `DynamicType` fact take for fact-grounding checks?

## Test

Decompile the `Blackboard` interface from `embabel-agent-api-1.5.6.jar` and check the public API for methods available to fact-grounding rails.

## Result

**The blackboard exposes fact-grounding methods.**

The `Blackboard` interface provides:
- `get(String name)` — retrieve a fact by name
- `last(Class<T> type)` — retrieve the last instance of a type
- `objectsOfType(Class<T> type)` — retrieve all instances of a type
- `lastResult()` — retrieve the last result
- `getObjects()` — retrieve all objects on the blackboard

These methods are available to rails at validation time. A fact-grounding rail (one that compares a reply against blackboard facts) can use:
- `last(TopicBrief.class)` to retrieve the most recent TopicBrief
- `objectsOfType(Fact.class)` to retrieve all facts
- `lastResult()` to retrieve the most recent result

**Shape of spec-generated `DynamicType` facts: Pending runtime verification.**

The interface shows the methods are available, but the actual shape of a spec-generated `DynamicType` fact (e.g., whether it implements a specific marker interface, how it's keyed on the blackboard) requires runtime verification. This would be done by running a multi-step pack and logging `getObjects()` from within a rail.

## Decision Settled

**H (fact-grounding feasibility)**: **Settled.** The blackboard exposes the methods needed for fact-grounding checks. A rail can read facts via `last(Class)`, `objectsOfType(Class)`, and `getObjects()`.

**Runtime shape**: The interface is sufficient for fact-grounding. The actual shape of spec-generated facts requires runtime verification, but the API contract is clear.

**Status**: Complete at the API level only (decompile of the `Blackboard` interface); the runtime shape of spec-generated facts was not verified.
