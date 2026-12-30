# P1 Result: Does beforeToolCall Block?

## Question

Does throwing from `ToolCallInspector.beforeToolCall` actually block the tool call (truly preventive), or does the tool loop swallow it (detective only)?

## Test

1. Check the `ToolCallInspector` interface — both methods return `void`
2. Check `BeforeToolCallContext` — carries the `ToolCall` before execution
3. Runtime verification: register a throwing inspector and run a tool call

## Result

**Interface confirms preventive intent, but runtime behavior requires verification.**

Evidence:
- `ToolCallInspector` is a Kotlin interface with two default methods:
  - `beforeToolCall(BeforeToolCallContext)` — returns `void`
  - `afterToolCall(AfterToolCallContext)` — returns `void`
- Both methods return `void`, so blocking would be via a thrown exception
- `BeforeToolCallContext` carries the `ToolCall` before execution (per the research page)

**Runtime verification: Pending.**

The interface design suggests preventive intent (the context is available before execution, and the method returns void so an exception would propagate). However, whether the tool loop actually propagates the exception or swallows it requires runtime verification.

To verify:
1. Create a `ToolCallInspector` implementation whose `beforeToolCall` throws a `RuntimeException`
2. Register it with the `GlobalGuardRailsRegistry` or attach it to a step's interaction
3. Run a spec with a tool call
4. Log whether the tool executes (detective) or the run halts (preventive)

## Decision Settled

**C (preventive vs detective)**: **Partially settled.** The interface design supports preventive checks (context before execution, void return for exception-based blocking). However, runtime behavior is not yet verified.

**Status**: Partially complete. Runtime verification requires running an Embabel instance with a throwing inspector.
