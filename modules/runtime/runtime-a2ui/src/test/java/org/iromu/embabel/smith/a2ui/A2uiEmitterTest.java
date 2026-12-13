/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hubspot.jinjava.Jinjava;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every absence assertion here carries a control that fires when the denied thing is
 * present.
 */
class A2uiEmitterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final String TIER_BLOCK = "Run blocked by trust tier: pack 'shell-runner' declares tool group(s) "
			+ "[shell] that require a higher trust tier (granted: standard). Re-run with the higher tier to allow "
			+ "these steps.";

	private static final String LIFECYCLE_BLOCK = "Run blocked by lifecycle state: goal 'explainDone' is exported "
			+ "only by the retired pack 'explain', which was not deployed. Retirement takes a pack out of the "
			+ "library; the documented revival is an explicit rebuild that republishes it.";

	// --- trace fixtures ---------------------------------------------------------

	private static TraceRecord success(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard", List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true,
				null, "excerpt");
	}

	private static TraceRecord midRunFailure(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard",
				List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote"),
						new TraceRecord.StepRecord("reviewBrief", "failed", 3L, "boom")),
				false, "reviewBrief failed: the model refused", null);
	}

	private static TraceRecord blocked(String runId, TraceRecord.PackRef pack, String goal, String error) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs", null, null), pack, goal, "input", null, "standard",
				List.of(), false, error, null);
	}

	// --- structural helpers -----------------------------------------------------

	private static List<String> componentIds(JsonNode components) {
		var ids = new ArrayList<String>();
		components.forEach((component) -> ids.add(component.get("id").asText()));
		return ids;
	}

	private static Set<String> reachableFromRoot(JsonNode components) {
		var byId = new HashMap<String, JsonNode>();
		components.forEach((component) -> byId.put(component.get("id").asText(), component));
		var reachable = new HashSet<String>();
		var stack = new ArrayList<String>();
		stack.add("root");
		while (!stack.isEmpty()) {
			var id = stack.remove(stack.size() - 1);
			if (!reachable.add(id)) {
				continue;
			}
			var node = byId.get(id);
			if (node == null) {
				continue;
			}
			var children = node.get("children");
			if (children != null && children.isArray()) {
				children.forEach((child) -> stack.add(child.asText()));
			}
			else if (children != null && children.isObject() && children.has("componentId")) {
				stack.add(children.get("componentId").asText());
			}
			var child = node.get("child");
			if (child != null && child.isTextual()) {
				stack.add(child.asText());
			}
		}
		return reachable;
	}

	private static void collectBindingPaths(JsonNode node, List<String> paths) {
		if (node.isObject()) {
			var path = ((ObjectNode) node).get("@path");
			if (path != null && path.isTextual()) {
				paths.add(path.asText());
			}
			((ObjectNode) node).properties().forEach((entry) -> collectBindingPaths(entry.getValue(), paths));
		}
		else if (node.isArray()) {
			node.forEach((child) -> collectBindingPaths(child, paths));
		}
	}

	private static boolean resolves(JsonNode root, String path) {
		var current = root;
		for (var segment : path.split("/")) {
			if (segment.isEmpty()) {
				continue;
			}
			if (current.isArray() && !segment.isEmpty() && segment.chars().allMatch(Character::isDigit)) {
				// Array indexing: compare's absolute paths like /items/0/title step into
				// the model's arrays by integer segment.
				current = current.get(Integer.parseInt(segment));
			}
			else {
				current = current.get(segment);
			}
			if (current == null) {
				return false;
			}
		}
		return true;
	}

	private static void collectArrayElementKeys(JsonNode node, Set<String> keys) {
		if (node.isObject()) {
			((ObjectNode) node).properties().forEach((entry) -> collectArrayElementKeys(entry.getValue(), keys));
		}
		else if (node.isArray()) {
			node.forEach((child) -> {
				if (child.isObject()) {
					((ObjectNode) child).fieldNames().forEachRemaining(keys::add);
				}
			});
		}
	}

	private static void assertBindingsResolve(JsonNode components, JsonNode dataModel) {
		var paths = new ArrayList<String>();
		collectBindingPaths(components, paths);
		assertThat(paths).as("the rendering carries at least one data binding").isNotEmpty();
		var arrayKeys = new HashSet<String>();
		collectArrayElementKeys(dataModel, arrayKeys);
		for (var path : paths) {
			if (path.startsWith("/")) {
				assertThat(resolves(dataModel, path)).as("binding '%s' resolves against the model", path).isTrue();
			}
			else {
				assertThat(arrayKeys).as("binding '%s' is a key the model's arrays carry", path).contains(path);
			}
		}
	}

	private static ArrayNode listOutput() {
		var items = MAPPER.createArrayNode();
		items.addObject().put("title", "First").put("body", "First body");
		items.addObject().put("title", "Second").put("body", "Second body");
		return items;
	}

	// The emitter is deterministic (see the Determinism nested class), so the golden
	// comparison is byte-for-byte, pinning key order alongside the structure.
	private static void assertMatchesGolden(String name, ArrayNode messages) throws Exception {
		var resource = A2uiEmitterTest.class.getResourceAsStream("/golden/" + name + ".json");
		assertThat(resource).as("the golden rendering '%s' exists", name).isNotNull();
		try (var stream = resource) {
			var golden = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			assertThat(MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(messages) + "\n")
				.as("the %s flow's rendering is byte-identical to its golden", name)
				.isEqualTo(golden);
		}
	}

	// --- the flows every test exercises ------------------------------------------

	private static List<ArrayNode> everyFlow() {
		var emitter = new A2uiEmitter();
		return List.of(emitter.emit(success("r-default"), null, null),
				emitter.emit(success("r-detail"), new Presentation("detail", Map.of()), null),
				emitter.emit(success("r-list"), new Presentation("list", Map.of("title", "Title", "body", "Body")),
						listOutput()),
				emitter.emit(success("r-compare"),
						new Presentation("compare", Map.of("title", "Title", "body", "Body")), listOutput()),
				emitter.emit(success("r-form"), new Presentation("form", Map.of("topic", "TopicBrief")), null),
				emitter.emit(success("r-timeline"), new Presentation("timeline", Map.of()), null));
	}

	@Nested
	class ComponentAllowlist {

		@Test
		void everyEmittedComponentNameIsInTheApprovedCatalog() {
			var names = new HashSet<String>();
			for (var messages : everyFlow()) {
				for (var message : messages) {
					var update = message.get("updateComponents");
					if (update == null) {
						continue;
					}
					update.get("components").forEach((component) -> names.add(component.get("component").asText()));
				}
			}
			assertThat(names).isNotEmpty();
			assertThat(names).allMatch(A2uiEmitter.APPROVED_COMPONENTS::contains);
		}

		@Test
		void theCheckCatchesAComponentOutsideTheCatalog() {
			// The control: a hand-written array naming a component the catalog does not
			// carry must trip the same check the emitter runs on its own output, so the
			// allowlist assertion above is not vacuous.
			var messages = MAPPER.createArrayNode();
			var message = messages.addObject();
			message.put("version", "1.0");
			var update = message.putObject("updateComponents");
			update.put("surfaceId", "s");
			update.putArray("components").addObject().put("id", "x").put("component", "Hologram");
			assertThatThrownBy(() -> A2uiEmitter.assertComponentsApproved(messages))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Hologram");
		}

	}

	@Nested
	class DefaultPresentation {

		private ArrayNode emitFallback(TraceRecord record, JsonNode goalOutput) {
			return new A2uiEmitter().emit(record, null, goalOutput);
		}

		@Test
		void aSuccessfulRunMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("default-success",
					emitFallback(success("run-golden-success"), MAPPER.valueToTree("the brief")));
		}

		@Test
		void aMidRunFailureMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("default-mid-run-failure", emitFallback(midRunFailure("run-golden-failure"), null));
		}

		@Test
		void aTierBlockMatchesItsGoldenRendering() throws Exception {
			var record = blocked("run-tier-block", new TraceRecord.PackRef("explainer", "hash-explainer"),
					"explainerComplete", TIER_BLOCK);
			assertMatchesGolden("default-tier-block", emitFallback(record, null));
		}

		@Test
		void aLifecycleBlockMatchesItsGoldenRendering() throws Exception {
			// The retired pack was never ingested, so the record carries no pack at all.
			var record = blocked("run-lifecycle-block", null, "explainDone", LIFECYCLE_BLOCK);
			assertMatchesGolden("default-lifecycle-block", emitFallback(record, null));
		}

		@Test
		void theDefaultRendersExactlyWhatTheDetailFlowRenders() throws Exception {
			var emitter = new A2uiEmitter();
			var record = success("run-default-is-detail");
			assertThat(MAPPER.writeValueAsString(emitter.emit(record, null, null)))
				.as("a pack that declares nothing renders the surface's default, detail")
				.isEqualTo(MAPPER.writeValueAsString(emitter.emit(record, new Presentation("detail", Map.of()), null)));
		}

		@Test
		void aNoGoalRunMatchesItsGoldenRendering() throws Exception {
			var record = blocked("run-no-goal", null, "missingGoal",
					"No goal named 'missingGoal' is exported by any " + "installed pack.");
			assertMatchesGolden("default-no-goal", emitFallback(record, null));
		}

	}

	@Nested
	class FlowPatterns {

		@Test
		void eachFlowProducesARootConnectedGraphWithUniqueIds() {
			for (var messages : everyFlow()) {
				var components = messages.get(1).get("updateComponents").get("components");
				var ids = componentIds(components);
				assertThat(ids).doesNotHaveDuplicates();
				assertThat(reachableFromRoot(components)).as("every component is reachable from root")
					.containsExactlyInAnyOrderElementsOf(ids);
			}
		}

		@Test
		void everyDataBindingResolvesAgainstTheEmittedModel() {
			for (var messages : everyFlow()) {
				var components = messages.get(1).get("updateComponents").get("components");
				var dataModel = messages.get(2).get("updateDataModel").get("value");
				assertBindingsResolve(components, dataModel);
			}
		}

		@Test
		void theListFlowMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("list", new A2uiEmitter().emit(success("run-list"),
					new Presentation("list", Map.of("title", "Title", "body", "Body")), listOutput()));
		}

		@Test
		void theListFlowRefusesAGoalOutputThatIsNotAnArray() {
			assertThatThrownBy(() -> new A2uiEmitter().emit(success("run-list"),
					new Presentation("list", Map.of("title", "Title")), MAPPER.createObjectNode()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("array");
		}

		@Test
		void theCompareFlowMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("compare", new A2uiEmitter().emit(success("run-compare"),
					new Presentation("compare", Map.of("title", "Title", "body", "Body")), listOutput()));
		}

		@Test
		void theCompareFlowRefusesAGoalOutputThatIsNotAnArray() {
			assertThatThrownBy(() -> new A2uiEmitter().emit(success("r-compare"),
					new Presentation("compare", Map.of("title", "Title")), MAPPER.createObjectNode()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("array");
		}

		@Test
		void theTimelineFlowMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("timeline",
					new A2uiEmitter().emit(success("run-timeline"), new Presentation("timeline", Map.of()), null));
		}

		@Test
		void theTimelineFlowOnAFailedRunMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("timeline-failed", new A2uiEmitter().emit(midRunFailure("run-timeline-fail"),
					new Presentation("timeline", Map.of()), null));
		}

		// The declaration's binding value names the pack-declared type (TopicBrief), not
		// a
		// label; the golden pins the field's label derived from the binding name instead.
		@Test
		void theFormFlowMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("form", new A2uiEmitter().emit(success("run-form"),
					new Presentation("form", Map.of("topic", "TopicBrief")), null));
		}

		@Test
		void theFormFlowWithTwoFieldsMatchesItsGoldenRendering() throws Exception {
			assertMatchesGolden("form-two-fields", new A2uiEmitter().emit(success("run-form-two-fields"),
					new Presentation("form", Map.of("topic", "TopicBrief", "notes", "NotesBrief")), null));
		}

	}

	@Nested
	class ValidatorFlowSet {

		@Test
		void everyFlowTheValidatorAcceptsIsARenderingTheEmitterProduces() {
			// The validator accepts exactly the flows this emitter renders, so a flow
			// added
			// to the validator's set without an emitter case fails here, and an emitter
			// case removed for a flow the set still carries fails here too.
			assertThat(AgentSpecValidator.PRESENTATION_FLOWS).isNotEmpty();
			var emitter = new A2uiEmitter();
			for (var flow : AgentSpecValidator.PRESENTATION_FLOWS) {
				var presentation = switch (flow) {
					case "list", "compare" -> new Presentation(flow, Map.of("title", "Title", "body", "Body"));
					case "form" -> new Presentation(flow, Map.of("topic", "TopicBrief"));
					default -> new Presentation(flow, Map.of());
				};
				var goalOutput = ("list".equals(flow) || "compare".equals(flow)) ? listOutput() : null;
				assertThatCode(() -> {
					var messages = emitter.emit(success("r-" + flow), presentation, goalOutput);
					assertThat(messages).as("the '%s' flow renders", flow).isNotEmpty();
				}).doesNotThrowAnyException();
			}
		}

	}

	@Nested
	class Purity {

		// The emitter's own field types: the catalog id, the approved component set, the
		// default declaration, the mapper and the stateless Jinja engine are data — the
		// templates compose, they hold no run state. A field of any other type would
		// be a collaborator — a model client, a run service — and emit() would have
		// somewhere to call it from.
		private static final Set<Class<?>> DATA_ONLY_FIELD_TYPES = Set.of(String.class, Set.class, Presentation.class,
				ObjectMapper.class, Jinjava.class);

		private static boolean holdsACollaborator(Class<?> type) {
			return Arrays.stream(type.getDeclaredFields())
				.anyMatch((field) -> !DATA_ONLY_FIELD_TYPES.contains(field.getType()));
		}

		@Test
		void theEmitterHoldsNoCollaboratorForAModelCallToComeFrom() {
			// The emitter is a pure function: every declared field — static or instance
			// — is data, and it declares only the implicit no-arg constructor, so
			// emit() has no model, run service or other collaborator to call. A
			// rendering reads the recorded trace and composes messages; the number of
			// model calls attributed to the run is unchanged by it.
			var fields = Arrays.stream(A2uiEmitter.class.getDeclaredFields()).toList();
			assertThat(fields).as("the scan sees the emitter's fields at all").isNotEmpty();
			for (var field : fields) {
				assertThat(DATA_ONLY_FIELD_TYPES)
					.as("the emitter's field '%s' is data, not a collaborator", field.getName())
					.contains(field.getType());
			}
			assertThat(A2uiEmitter.class.getDeclaredConstructors()).singleElement()
				.satisfies((ctor) -> assertThat(ctor.getParameterCount()).isZero());
			// Positive controls: the same scan flags a presenter that holds a
			// collaborator as an instance field and one that holds it as a static
			// field, so the assertion above is not vacuous for either shape.
			assertThat(holdsACollaborator(StubPresenter.class)).isTrue();
			assertThat(holdsACollaborator(StubBroadcaster.class)).isTrue();
		}

		private static final class FakeModelClient {

		}

		private static final class StubPresenter {

			private final FakeModelClient model = new FakeModelClient();

		}

		private static final class StubBroadcaster {

			private static final FakeModelClient BROADCAST = new FakeModelClient();

		}

	}

	@Nested
	class Determinism {

		@Test
		void theSameRunRenderedTwiceProducesByteIdenticalMessages() throws Exception {
			var record = success("run-determinism");
			var presentations = Arrays.asList((Presentation) null, new Presentation("detail", Map.of()),
					new Presentation("list", Map.of("title", "Title", "body", "Body")),
					new Presentation("compare", Map.of("title", "Title", "body", "Body")),
					new Presentation("form", Map.of("topic", "TopicBrief")), new Presentation("timeline", Map.of()));
			for (var presentation : presentations) {
				var flow = (presentation != null) ? presentation.flow() : "";
				var goalOutput = ("list".equals(flow) || "compare".equals(flow)) ? listOutput() : null;
				var first = MAPPER.writeValueAsString(new A2uiEmitter().emit(record, presentation, goalOutput));
				var second = MAPPER.writeValueAsString(new A2uiEmitter().emit(record, presentation, goalOutput));
				assertThat(first)
					.as("the %s flow renders identically twice",
							(presentation == null) ? "default" : presentation.flow())
					.isEqualTo(second);
			}
		}

	}

}
