/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2uirender;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.hubspot.jinjava.Jinjava;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every absence assertion here carries a control that fires when the denied thing is
 * present.
 */
class A2uiEmitterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final String TIER_BLOCK = "Run blocked by trust tier: agent specification 'shell-runner' declares tool group(s) "
			+ "[shell] that require a higher trust tier (granted: standard). Re-run with the higher tier to allow "
			+ "these steps.";

	private static final String LIFECYCLE_BLOCK = "Run blocked by lifecycle state: goal 'explainDone' is exported "
			+ "only by the retired agent specification 'explain', which was not deployed. Retirement takes an agent specification out of the "
			+ "library; the documented revival is an explicit rebuild that republishes it.";

	// --- trace fixtures ---------------------------------------------------------

	private static TraceRecord success(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.SpecRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard", List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true,
				null, "excerpt");
	}

	private static TraceRecord midRunFailure(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.SpecRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard",
				List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote"),
						new TraceRecord.StepRecord("reviewBrief", "failed", 3L, "boom")),
				false, "reviewBrief failed: the model refused", null);
	}

	private static TraceRecord blocked(String runId, TraceRecord.SpecRef spec, String goal, String error) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs", null, null), spec, goal, "input", null, "standard",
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
					keys.addAll(((ObjectNode) child).propertyNames());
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

	@Test
	void aMissingFlowTemplateFailsCleanlyRatherThanWithANullPointer() {
		assertThatThrownBy(() -> A2uiEmitter.renderTemplate("no-such-flow", Map.of()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("no-such-flow");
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
			var record = blocked("run-tier-block", new TraceRecord.SpecRef("explainer", "hash-explainer"),
					"explainerComplete", TIER_BLOCK);
			assertMatchesGolden("default-tier-block", emitFallback(record, null));
		}

		@Test
		void aLifecycleBlockMatchesItsGoldenRendering() throws Exception {
			// The retired spec was never ingested, so the record carries no spec at all.
			var record = blocked("run-lifecycle-block", null, "explainDone", LIFECYCLE_BLOCK);
			assertMatchesGolden("default-lifecycle-block", emitFallback(record, null));
		}

		@Test
		void theDefaultRendersExactlyWhatTheDetailFlowRenders() throws Exception {
			var emitter = new A2uiEmitter();
			var record = success("run-default-is-detail");
			assertThat(MAPPER.writeValueAsString(emitter.emit(record, null, null)))
				.as("a spec that declares nothing renders the surface's default, detail")
				.isEqualTo(MAPPER.writeValueAsString(emitter.emit(record, new Presentation("detail", Map.of()), null)));
		}

		@Test
		void aNoGoalRunMatchesItsGoldenRendering() throws Exception {
			var record = blocked("run-no-goal", null, "missingGoal",
					"No goal named 'missingGoal' is exported by any " + "installed agent specification.");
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

		// The declaration's binding value names the spec-declared type (TopicBrief), not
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
	class ResponseDeclaration {

		// The auto-ontology answer shape the response mapping renders: the question, the
		// answer, the SQL behind it, the rows it returned, and the run's own accounting.
		private static JsonNode ontologyOutput() {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("ts", "2026-03-12 22:00:00").put("pnl", 1250.5);
			rows.addObject().put("ts", "2026-03-12 21:00:00").put("pnl", 1180.25);
			rows.addObject().put("ts", "2026-03-12 20:00:00").put("pnl", 990.0);
			var terms = MAPPER.createArrayNode().add("pnl").add("snapshot");
			var output = MAPPER.createObjectNode();
			output.put("question", "what was the last pnl");
			output.put("answer", "The most recent profit-and-loss snapshot is from 2026-03-12 22:00.");
			output.put("sql", "SELECT ts, pnl FROM main.pnl ORDER BY ts DESC LIMIT 3");
			output.set("rows", rows);
			output.put("row_count", 3);
			output.put("truncated", false);
			output.put("reasoning", "Queried main.pnl for the latest snapshots.");
			output.set("termsUsed", terms);
			return output;
		}

		// The auto-ontology spec's own response mapping, in declaration order.
		private static Map<String, ResponseWidget> ontologyResponse() {
			var response = new LinkedHashMap<String, ResponseWidget>();
			response.put("question", new ResponseWidget("text", null, null));
			response.put("answer", new ResponseWidget("text", null, null));
			response.put("sql", new ResponseWidget("code", null, true));
			response.put("rows", new ResponseWidget("graph", "auto", null));
			response.put("row_count", new ResponseWidget("text", null, null));
			response.put("truncated", new ResponseWidget("text", null, null));
			response.put("reasoning", new ResponseWidget("text", null, null));
			response.put("termsUsed", new ResponseWidget("text", null, null));
			return response;
		}

		private static Presentation detailWithResponse(Map<String, ResponseWidget> response) {
			return new Presentation("detail", Map.of(), response);
		}

		// The Chart component a graph widget emits for these rows, or null when the
		// widget
		// degraded to text because nothing numeric could be plotted.
		private static JsonNode chartComponentFor(JsonNode rows, String kind) throws Exception {
			var response = Map.of("rows", new ResponseWidget("graph", kind, null));
			var output = MAPPER.createObjectNode();
			output.set("rows", rows);
			var messages = new A2uiEmitter().emit(success("run-chart"), detailWithResponse(response), output);
			for (var component : messages.get(1).get("updateComponents").get("components")) {
				if ("Chart".equals(component.get("component").asText())) {
					return component;
				}
			}
			return null;
		}

		@Test
		void aResponseDeclarationRendersOneLabelAndWidgetPerFieldInOrder() throws Exception {
			var messages = new A2uiEmitter().emit(success("run-response"), detailWithResponse(ontologyResponse()),
					ontologyOutput());
			var components = messages.get(1).get("updateComponents").get("components");
			var ids = componentIds(components);
			assertThat(ids).containsSubsequence("questionLabel", "field_question", "answerLabel", "field_answer",
					"sqlLabel", "field_sql", "rowsLabel", "field_rows", "row_countLabel", "field_row_count",
					"truncatedLabel", "field_truncated", "reasoningLabel", "field_reasoning", "termsUsedLabel",
					"field_termsUsed");
			// The widgets replace the output section.
			assertThat(ids).doesNotContain("outputLabel", "output");
			assertBindingsResolve(components, messages.get(2).get("updateDataModel").get("value"));
		}

		@Test
		void theGraphWidgetCarriesItsInferredShapeAndBindsTheRows() throws Exception {
			var messages = new A2uiEmitter().emit(success("run-response-chart"), detailWithResponse(ontologyResponse()),
					ontologyOutput());
			var components = messages.get(1).get("updateComponents").get("components");
			JsonNode chart = null;
			for (var component : components) {
				if ("Chart".equals(component.get("component").asText())) {
					chart = component;
				}
			}
			assertThat(chart).isNotNull();
			assertThat(chart.get("chartType").asText()).isEqualTo("line");
			assertThat(chart.get("xKey").asText()).isEqualTo("ts");
			assertThat(chart.get("series").get(0).asText()).isEqualTo("pnl");
			assertThat(chart.get("data").get("@path").asText()).isEqualTo("/fields/rows");
		}

		@Test
		void aTemporalRowSetInfersALineChart() throws Exception {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("ts", "2026-03-12 22:00:00").put("pnl", 1250.5);
			rows.addObject().put("ts", "2026-03-12 21:00:00").put("pnl", 1180.25);
			var chart = chartComponentFor(rows, "auto");
			assertThat(chart).isNotNull();
			assertThat(chart.get("chartType").asText()).isEqualTo("line");
			assertThat(chart.get("xKey").asText()).isEqualTo("ts");
		}

		@Test
		void aSmallSingleSeriesRowSetInfersAPieChart() throws Exception {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("region", "north").put("pnl", 100);
			rows.addObject().put("region", "south").put("pnl", 200);
			var chart = chartComponentFor(rows, "auto");
			assertThat(chart.get("chartType").asText()).isEqualTo("pie");
			assertThat(chart.get("xKey").asText()).isEqualTo("region");
		}

		@Test
		void aMultiSeriesRowSetInfersABarChart() throws Exception {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("region", "north").put("pnl", 100).put("cost", 50);
			rows.addObject().put("region", "south").put("pnl", 200).put("cost", 75);
			var chart = chartComponentFor(rows, "auto");
			assertThat(chart.get("chartType").asText()).isEqualTo("bar");
			assertThat(chart.get("series").size()).isEqualTo(2);
		}

		@Test
		void aRowSetWithNothingNumericFallsBackToText() throws Exception {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("note", "all text").put("label", "x");
			assertThat(chartComponentFor(rows, "auto")).as("nothing numeric to plot, so no chart").isNull();
			// The control: the field still renders, as a text widget bound to
			// /fields/rows.
			var response = Map.of("rows", new ResponseWidget("graph", "auto", null));
			var output = MAPPER.createObjectNode();
			output.set("rows", rows);
			var messages = new A2uiEmitter().emit(success("run-chart-text"), detailWithResponse(response), output);
			assertThat(componentIds(messages.get(1).get("updateComponents").get("components"))).contains("field_rows");
		}

		@Test
		void aDeclaredKindOverridesTheInference() throws Exception {
			var rows = MAPPER.createArrayNode();
			rows.addObject().put("ts", "2026-03-12 22:00:00").put("pnl", 1250.5);
			assertThat(chartComponentFor(rows, "pie").get("chartType").asText()).isEqualTo("pie");
		}

		@Test
		void aCodeWidgetCarriesItsCollapsibleFlag() throws Exception {
			var response = Map.of("sql", new ResponseWidget("code", null, true));
			var output = MAPPER.createObjectNode().put("sql", "SELECT 1");
			var messages = new A2uiEmitter().emit(success("run-code"), detailWithResponse(response), output);
			JsonNode code = null;
			for (var component : messages.get(1).get("updateComponents").get("components")) {
				if ("Code".equals(component.get("component").asText())) {
					code = component;
				}
			}
			assertThat(code).isNotNull();
			assertThat(code.get("collapsible").asBoolean()).isTrue();
			assertThat(code.get("text").get("@path").asText()).isEqualTo("/fields/sql");
		}

		@Test
		void aFailedRunRendersTheReasonNotTheWidgets() throws Exception {
			var messages = new A2uiEmitter().emit(midRunFailure("run-response-failed"),
					detailWithResponse(ontologyResponse()), null);
			var ids = componentIds(messages.get(1).get("updateComponents").get("components"));
			assertThat(ids).contains("reasonLabel", "reason");
			assertThat(ids).doesNotContain("field_question");
		}

		@Test
		void aResponseDeclarationOnANonDetailFlowIsRefused() {
			var presentation = new Presentation("list", Map.of("title", "Title"),
					Map.of("title", new ResponseWidget("text", null, null)));
			assertThatThrownBy(() -> new A2uiEmitter().emit(success("r-list"), presentation, listOutput()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("detail flow");
		}

		@Test
		void theResponseRenderingMatchesItsGolden() throws Exception {
			assertMatchesGolden("response-detail", new A2uiEmitter().emit(success("run-response-golden"),
					detailWithResponse(ontologyResponse()), ontologyOutput()));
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
