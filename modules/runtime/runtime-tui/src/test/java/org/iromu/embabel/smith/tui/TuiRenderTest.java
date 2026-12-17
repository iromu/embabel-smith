/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.terminal.Frame;
import dev.tamboui.toolkit.element.RenderContext;
import dev.tamboui.widgets.input.TextInputState;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.theme.EmbabelSmithTheme;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TuiRenderTest {

	// The goldens were captured at this fixed canvas; a size change re-captures them.
	private static final int WIDTH = 80;

	private static final int HEIGHT = 24;

	private static final List<TuiGoalListing.RunnableGoal> GOALS = List
		.of(new TuiGoalListing.RunnableGoal("firstGoal", true), new TuiGoalListing.RunnableGoal("secondGoal", false));

	@Nested
	class GoalScreen {

		// The fixture covers both former assertions — offered goals and welcome banner —
		// because they rendered the identical screen.
		@Test
		void theOfferedGoalsAndTheWelcomeBannerMatchTheGolden() throws IOException {
			var session = sessionOver(stubRunService());

			assertScreenMatchesGolden("goal-screen", session, EmbabelSmithTheme.deepSpace());
		}

	}

	@Nested
	class InputScreen {

		@Test
		void theGoalAndItsPromptMatchTheGolden() throws IOException {
			var session = sessionOver(stubRunService());
			session.openGoal();

			assertScreenMatchesGolden("input-screen", session, EmbabelSmithTheme.deepSpace());
		}

		@Test
		void theFormErrorMatchesTheGolden() throws IOException {
			var session = sessionOver(stubRunService());
			session.openGoal();
			session.submitInput("   ");

			assertScreenMatchesGolden("input-error", session, EmbabelSmithTheme.deepSpace());
		}

	}

	@Nested
	class RunScreen {

		@Test
		void theOutcomeMatchesTheGolden() throws IOException {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			assertScreenMatchesGolden("run-success", session, EmbabelSmithTheme.deepSpace());
		}

		@Test
		void theFailureMatchesTheGolden() throws IOException {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(false, null, "the engine blew up", null)));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			assertScreenMatchesGolden("run-failure", session, EmbabelSmithTheme.deepSpace());
		}

	}

	@Nested
	class ResponseScreen {

		// The fixture is the auto-ontology pack's own shape. Its rows carry one numeric
		// series over two rows, which the inference reads as the browser surface's pie —
		// the terminal draws no pie, so the same declaration degrades to bars here.
		@Test
		void theDeclaredWidgetsRenderWithTheSqlCollapsedByDefault() throws IOException {
			var session = sessionOver(stubRunService(responseResult()));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			assertScreenMatchesGolden("run-response", session, EmbabelSmithTheme.deepSpace());
		}

		@Test
		void togglingTheCollapsibleFieldRevealsTheCode() throws IOException {
			var session = sessionOver(stubRunService(responseResult()));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			session.toggleCollapsible(ResponseRenderer.collapsibleFields(session.viewed().result()));

			assertThat(renderToText(session, EmbabelSmithTheme.deepSpace())).contains("SELECT model, units FROM sales");
		}

		@Test
		void aGraphWithoutNumbersDegradesToItsTextForm() throws IOException {
			var session = sessionOver(stubRunService(nonNumericRowsResult()));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			assertThat(renderToText(session, EmbabelSmithTheme.deepSpace())).contains("{\"term\":\"sales\"}");
		}

	}

	@Nested
	class HistoryScreen {

		@Test
		void theSessionRunsMatchTheGolden() throws IOException {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);
			session.backToGoals();
			session.openHistory();

			assertScreenMatchesGolden("history", session, EmbabelSmithTheme.deepSpace());
		}

	}

	@Nested
	class Theme {

		@Test
		void aConfiguredThemeReplacesTheBannerTextAndCarriesItsPalette() throws IOException {
			var session = sessionOver(stubRunService());
			var theme = new EmbabelSmithTheme("#ff0000", null, null, null, null, null, null, null, null, "The Forge",
					"sparks fly");

			assertScreenMatchesGolden("goal-screen-forge", session, theme);
			// The palette is a style, not text: the fixture cannot carry it.
			assertThat(anyCellHasForeground(renderToBuffer(session, theme), Color.hex("#ff0000")))
				.as("the configured primary colours rendered text")
				.isTrue();
		}

		@Test
		void thePageColourIsPaintedOverTheFrameBelowTheScreens() {
			var session = sessionOver(stubRunService());
			var buffer = renderToBuffer(session, EmbabelSmithTheme.deepSpace());

			assertThat(buffer.get(0, HEIGHT - 1).style().bg())
				.hasValueSatisfying(color -> assertThat(color.toRgb()).isEqualTo(Color.hex("#0a0e21").toRgb()));
		}

	}

	// The goldens hold the rendered lines with the right-hand padding stripped and
	// trailing blank lines dropped — the repo's pre-commit hooks cannot carry either in
	// a fixture — while the fixed canvas above still pins the frame's size.
	private static void assertScreenMatchesGolden(String name, TuiSession session, EmbabelSmithTheme theme)
			throws IOException {
		assertThat(normalizedLines(session, theme)).isEqualTo(goldenLines(name));
	}

	private static List<String> goldenLines(String name) throws IOException {
		var resource = TuiRenderTest.class.getResourceAsStream("/golden/" + name + ".txt");
		assertThat(resource).as("the golden fixture %s.txt", name).isNotNull();
		try (var reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
			return reader.lines().toList();
		}
	}

	private static List<String> normalizedLines(TuiSession session, EmbabelSmithTheme theme) {
		var lines = new ArrayList<>(renderToText(session, theme).lines().map(String::stripTrailing).toList());
		while (!lines.isEmpty() && lines.getLast().isEmpty()) {
			lines.removeLast();
		}
		return lines;
	}

	private static String renderToText(TuiSession session, EmbabelSmithTheme theme) {
		var buffer = renderToBuffer(session, theme);
		var text = new StringBuilder();
		for (var y = 0; y < buffer.height(); y++) {
			for (var x = 0; x < buffer.width(); x++) {
				text.append(buffer.get(x, y).symbol());
			}
			text.append('\n');
		}
		return text.toString();
	}

	private static Buffer renderToBuffer(TuiSession session, EmbabelSmithTheme theme) {
		var buffer = Buffer.empty(new Rect(0, 0, WIDTH, HEIGHT));
		var frame = Frame.forTesting(buffer);
		TuiSurface.render(session, new TextInputState(), theme).render(frame, frame.area(), RenderContext.empty());
		return buffer;
	}

	private static boolean anyCellHasForeground(Buffer buffer, Color color) {
		for (var y = 0; y < buffer.height(); y++) {
			for (var x = 0; x < buffer.width(); x++) {
				var foreground = buffer.get(x, y).style().fg();
				if (foreground.isPresent() && foreground.get().toRgb().equals(color.toRgb())) {
					return true;
				}
			}
		}
		return false;
	}

	private static TuiSession sessionOver(AgentSpecRunService service) {
		return new TuiSession("folder:stub-source", TrustTier.HIGH, GOALS, new TuiRunExecutor(service));
	}

	// Bounded so a real stall fails the exit assertion instead of hanging the test. The
	// bound is a wall-clock deadline, not a spin count: the run finishes on the
	// executor's thread, and a loaded machine (a -T reactor) can starve that thread past
	// any spin
	// budget.
	private static void runToCompletion(TuiSession session) {
		var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (session.isRunning() && System.nanoTime() < deadline) {
			session.pollRun();
			Thread.onSpinWait();
		}
		assertThat(session.isRunning()).isFalse();
	}

	// The null platform is never touched: the stub overrides the one method the executor
	// calls.
	private static AgentSpecRunService stubRunService() {
		return stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null));
	}

	private static AgentSpecRunService stubRunService(AgentSpecRunService.RunResult result) {
		return new AgentSpecRunService(null) {
			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				return result;
			}
		};
	}

	private static AgentSpecRunService.RunResult responseResult() throws IOException {
		return resultFrom("""
				{
				  "question": "which models sold?",
				  "answer": "the luna family led",
				  "sql": "SELECT model, units FROM sales",
				  "rows": [ { "model": "luna", "units": 12 }, { "model": "sol", "units": 7 } ],
				  "row_count": 2,
				  "truncated": false,
				  "reasoning": "two rows match the term",
				  "termsUsed": [ "sales" ]
				}
				""", autoOntologyResponse());
	}

	private static AgentSpecRunService.RunResult nonNumericRowsResult() throws IOException {
		return resultFrom("""
				{
				  "rows": [ { "term": "sales" }, { "term": "models" } ]
				}
				""", Map.of("rows", new ResponseWidget("graph", "auto", null)));
	}

	private static Map<String, ResponseWidget> autoOntologyResponse() {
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

	private static AgentSpecRunService.RunResult resultFrom(String json, Map<String, ResponseWidget> response)
			throws IOException {
		var output = new ObjectMapper().readTree(json);
		return new AgentSpecRunService.RunResult(true, output.toString(), output, null, null, List.of(),
				new Presentation("detail", Map.of(), response));
	}

}
