/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.List;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.terminal.Frame;
import dev.tamboui.toolkit.element.RenderContext;
import dev.tamboui.widgets.input.TextInputState;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TuiRenderTest {

	private static final List<TuiGoalListing.RunnableGoal> GOALS = List
		.of(new TuiGoalListing.RunnableGoal("firstGoal", true), new TuiGoalListing.RunnableGoal("secondGoal", false));

	@Test
	void theGoalScreenRendersTheOfferedGoals() {
		var session = sessionOver(stubRunService());

		assertThat(renderToText(session)).contains("firstGoal").contains("secondGoal");
	}

	@Test
	void theInputScreenRendersTheGoalAndItsPrompt() {
		var session = sessionOver(stubRunService());
		session.openGoal();

		assertThat(renderToText(session)).contains("Goal: firstGoal").contains("Type the input this goal needs:");
	}

	@Test
	void theInputScreenRendersTheFormErrorWhenInputIsMissing() {
		var session = sessionOver(stubRunService());
		session.openGoal();
		session.submitInput("   ");

		assertThat(renderToText(session)).contains("needs input");
	}

	@Test
	void theRunScreenRendersTheOutcome() {
		var session = sessionOver(stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
		session.openGoal();
		session.submitInput("the input");
		runToCompletion(session);

		assertThat(renderToText(session)).contains("firstGoal — succeeded").contains("the answer");
	}

	@Test
	void theRunScreenRendersAFailureWithItsError() {
		var session = sessionOver(
				stubRunService(new AgentSpecRunService.RunResult(false, null, "the engine blew up", null)));
		session.openGoal();
		session.submitInput("the input");
		runToCompletion(session);

		assertThat(renderToText(session)).contains("firstGoal — failed").contains("the engine blew up");
	}

	@Test
	void theHistoryScreenRendersTheSessionRuns() {
		var session = sessionOver(stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
		session.openGoal();
		session.submitInput("the input");
		runToCompletion(session);
		session.backToGoals();
		session.openHistory();

		assertThat(renderToText(session)).contains("firstGoal — succeeded");
	}

	@Test
	void theGoalScreenWelcomesWithTheBanner() {
		var session = sessionOver(stubRunService());

		assertThat(renderToText(session)).contains("Embabel Smith")
			.contains("the agent-spec engine, from the terminal");
	}

	@Test
	void aConfiguredThemeReplacesTheBannerTextAndCarriesItsPalette() {
		var session = sessionOver(stubRunService());
		var theme = new TuiTheme("#ff0000", null, null, null, null, null, null, null, null, "The Forge", "sparks fly");

		assertThat(renderToText(session, theme)).contains("The Forge").contains("sparks fly");
		assertThat(anyCellHasForeground(renderToBuffer(session, theme), Color.hex("#ff0000")))
			.as("the configured primary colours rendered text")
			.isTrue();
	}

	@Test
	void thePageColourIsPaintedOverTheFrameBelowTheScreens() {
		var session = sessionOver(stubRunService());
		var buffer = renderToBuffer(session, TuiTheme.deepSpace());

		assertThat(buffer.get(0, 23).style().bg())
			.hasValueSatisfying(color -> assertThat(color.toRgb()).isEqualTo(Color.hex("#0a0e21").toRgb()));
	}

	private static String renderToText(TuiSession session) {
		return renderToText(session, TuiTheme.deepSpace());
	}

	private static String renderToText(TuiSession session, TuiTheme theme) {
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

	private static Buffer renderToBuffer(TuiSession session, TuiTheme theme) {
		var buffer = Buffer.empty(new Rect(0, 0, 80, 24));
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

	// Bounded so a real stall fails the exit assertion instead of hanging the test.
	private static void runToCompletion(TuiSession session) {
		for (var i = 0; (i < 10_000) && session.isRunning(); i++) {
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

}
