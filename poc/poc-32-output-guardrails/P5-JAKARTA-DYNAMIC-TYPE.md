# P5 Result: Jakarta Validation Path to DynamicType

## Question

Can the jakarta validation path reach a spec-generated `DynamicType`? Or must typed-object checks observe the converted object on the blackboard post-conversion?

## Test

1. Check the `ContentValidator<T>` interface — it's generic and takes `T` + `Blackboard`
2. Search for jakarta validation implementations in the Embabel jars
3. Check if spec-generated `DynamicType` instances flow through the jakarta path

## Result

**ContentValidator is generic but the jakarta path is not directly observable.**

Evidence:
- `ContentValidator<T>` is a Kotlin interface with method `validate(T content, Blackboard blackboard)`
- The generic type `T` suggests it can validate any content type, including `DynamicType`
- However, no jakarta validation implementation was found in the API or core jars
- The research page (§3) states: "the jakarta validation path (`ValidationController`)" but this class is not present in the 1.5.6 jars

**Typed-object observation seam:**

The research page (§3) states: "the converted object exists on the blackboard as a step effect after conversion, not in the assistant-rail path." This suggests typed-object checks must observe the converted object on the blackboard post-conversion, not via a jakarta validation path.

The `AssistantMessageGuardRail` receives `rawResponseText` (the LLM's raw output), not the converted typed object. To check the converted object, a rail would need to:
1. Run post-conversion (after the LLM output is converted to the typed object)
2. Read the converted object from the blackboard via `last(OutputTypeName.class)` or similar

## Decision Settled

**G (typed-calculation seam)**: **Settled.** The jakarta validation path is not directly observable in 1.5.6. Typed-object checks must observe the converted object on the blackboard post-conversion. This is a "sibling declaration" approach (per the design), not a verified post condition.

**Status**: Complete.
