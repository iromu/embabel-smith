/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TuiSessionTest {

	private static final List<TuiGoalListing.RunnableGoal> GOALS = List
		.of(new TuiGoalListing.RunnableGoal("firstGoal", true), new TuiGoalListing.RunnableGoal("secondGoal", false));

	@Nested
	class Submit {

		@Test
		void withoutAGoalNothingStarts() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			assertThat(session.submit("the input")).isFalse();
			assertThat(session.formError()).contains("Pick a goal");
			assertThat(session.transcript()).isEmpty();
			assertThat(session.isRunning()).isFalse();
		}

		@Test
		void aGoalThatNeedsInputIsNotRunWithoutIt() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.acceptSlashGoal(GOALS.get(0));

			assertThat(session.submit("   ")).isFalse();
			assertThat(session.formError()).isNotNull();
			assertThat(session.isRunning()).isFalse();
		}

		@Test
		void aGoalThatNeedsInputRunsOnceTheFormIsFilled() {
			var captured = new AtomicReference<RunCall>();
			var session = sessionOver(
					stubRunService(captured, new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.acceptSlashGoal(GOALS.get(0));

			assertThat(session.submit("the input")).isTrue();
			assertThat(session.isRunning()).isTrue();
			assertThat(session.transcript()).hasSize(2);
			runToCompletion(session);

			assertThat(session.transcript().getLast().result().output()).isEqualTo("the answer");
			assertThat(captured.get())
				.isEqualTo(new RunCall("folder:stub-source", "firstGoal", "the input", null, TrustTier.HIGH));
		}

		@Test
		void aGoalThatTakesNoInputRunsAsIs() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.acceptSlashGoal(GOALS.get(1));

			assertThat(session.submit("")).isTrue();
		}

		@Test
		void aRunInFlightRefusesTheNextOne() throws Exception {
			var gate = new CountDownLatch(1);
			var service = new AgentSpecRunService(null) {
				@Override
				public RunResult run(String sourceUri, String goal, String input, String plannerOverride,
						TrustTier tier) {
					try {
						gate.await(10, TimeUnit.SECONDS);
					}
					catch (InterruptedException ex) {
						Thread.currentThread().interrupt();
					}
					return new RunResult(true, "the answer", null, null);
				}
			};

			try (var executor = new TuiRunExecutor(service)) {
				var session = new TuiSession("folder:stub-source", TrustTier.HIGH, GOALS, executor);
				session.acceptSlashGoal(GOALS.get(0));
				assertThat(session.submit("the input")).isTrue();
				assertThat(session.isRunning()).isTrue();

				assertThat(session.submit("another")).isFalse();
				assertThat(session.formError()).contains("in flight");

				// The engine reports no per-step progress, so polling mid-run leaves the
				// turn pending.
				session.pollRun();
				assertThat(session.transcript().getLast().pending()).isTrue();

				gate.countDown();
				runToCompletion(session);
				assertThat(session.transcript().getLast().result().output()).isEqualTo("the answer");
			}
		}

	}

	@Nested
	class Transcript {

		@Test
		void aCompletedRunFillsThePendingTurnAndPinsToIt() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("the input");
			runToCompletion(session);

			assertThat(session.transcript()).hasSize(2);
			assertThat(session.transcript().getLast().pending()).isFalse();
			assertThat(session.transcript().getLast().result().output()).isEqualTo("the answer");
			assertThat(session.transcriptScroll()).isEqualTo(session.transcriptBlockCount() - 1);
		}

		@Test
		void aRunThatCompletesExceptionallyIsShownAsAFailure() {
			var session = sessionOver(throwingRunService("the engine blew up"));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("the input");
			runToCompletion(session);

			var result = session.transcript().getLast().result();
			assertThat(result.success()).isFalse();
			assertThat(result.error()).contains("the engine blew up");
		}

		// The transcript is the session's history: turns accumulate, oldest first, and
		// the
		// process ends them.
		@Test
		void theTurnsAccumulateAcrossRuns() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("first");
			runToCompletion(session);
			session.submit("second");
			runToCompletion(session);

			assertThat(session.transcript()).hasSize(4);
		}

	}

	@Nested
	class Scroll {

		// The pin shows the newest turn's blocks from the top, so the test walks to the
		// bottom first and steps back over the blocks — the scroll contract, not the
		// pin's offset.
		@Test
		void scrollingMovesOverTheBlocksAndClampsAtBothEnds() throws IOException {
			var session = sessionOver(stubRunService(responseResult()));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("the input");
			runToCompletion(session);

			session.scrollTranscript(100);
			assertThat(session.transcriptScroll()).isEqualTo(session.transcriptBlockCount() - 1);
			session.scrollTranscript(-1);
			assertThat(session.transcriptScroll()).isEqualTo(session.transcriptBlockCount() - 2);
			session.scrollTranscript(-100);
			assertThat(session.transcriptScroll()).isZero();
		}

	}

	@Nested
	class SlashMenu {

		@Test
		void theMenuMatchesGoalNamesUnderTheFragment() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			assertThat(session.slashMatches("")).hasSize(2);
			assertThat(session.slashMatches("first")).containsExactly(GOALS.get(0));
			assertThat(session.slashMatches("FIRST")).containsExactly(GOALS.get(0));
			assertThat(session.slashMatches("zzz")).isEmpty();
		}

		@Test
		void theSelectionMovesAndClampsAtBothEnds() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			session.moveSlash(1, 2);
			assertThat(session.slashSelection()).isEqualTo(1);
			session.moveSlash(1, 2);
			assertThat(session.slashSelection()).isEqualTo(1);
			session.moveSlash(-1, 2);
			assertThat(session.slashSelection()).isZero();
			session.moveSlash(-1, 2);
			assertThat(session.slashSelection()).isZero();
		}

		@Test
		void acceptingASlashGoalSetsItAndClearsTheRefusal() {
			var session = sessionOver(
					stubRunService(new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.submit("the input");
			assertThat(session.formError()).isNotNull();

			session.acceptSlashGoal(GOALS.get(1));
			assertThat(session.activeGoal()).isEqualTo(GOALS.get(1));
			assertThat(session.formError()).isNull();
		}

	}

	@Nested
	class CollapsibleFields {

		@Test
		void theFocusCyclesTheFieldsAndTogglesTheFocusedOne() throws IOException {
			var session = sessionOver(stubRunService(twoCollapsibleResult()));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("the input");
			runToCompletion(session);

			assertThat(session.collapsibleFields()).hasSize(2);
			assertThat(session.focusedCollapsible()).isEqualTo("sql");
			session.moveFieldFocus(1);
			assertThat(session.focusedCollapsible()).isEqualTo("reasoning");
			session.moveFieldFocus(1);
			assertThat(session.focusedCollapsible()).isEqualTo("reasoning");
			session.moveFieldFocus(-1);
			assertThat(session.focusedCollapsible()).isEqualTo("sql");

			session.toggleFocusedField();
			assertThat(session.transcript().getLast().expanded()).containsExactly("sql");
			session.toggleFocusedField();
			assertThat(session.transcript().getLast().expanded()).isEmpty();
		}

		@Test
		void aNewRunStartsEveryFieldClosed() throws IOException {
			var session = sessionOver(stubRunService(twoCollapsibleResult()));
			session.acceptSlashGoal(GOALS.get(0));
			session.submit("the input");
			runToCompletion(session);
			session.toggleFocusedField();
			assertThat(session.transcript().getLast().expanded()).isNotEmpty();

			session.submit("again");
			runToCompletion(session);

			assertThat(session.transcript().getLast().expanded()).isEmpty();
			assertThat(session.fieldFocus()).isZero();
		}

	}

	private record RunCall(String sourceUri, String goal, String input, String planner, TrustTier tier) {
	}

	private static TuiSession sessionOver(AgentSpecRunService service) {
		return new TuiSession("folder:stub-source", TrustTier.HIGH, GOALS, new TuiRunExecutor(service));
	}

	// Bounded so a real stall fails the exit assertion instead of hanging the test. The
	// bound is a wall-clock deadline, not a spin count: the run finishes on the
	// executor's
	// thread, and a loaded machine (a -T reactor) can starve that thread past any spin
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
	private static AgentSpecRunService stubRunService(AgentSpecRunService.RunResult result) {
		return stubRunService(new AtomicReference<>(), result);
	}

	private static AgentSpecRunService stubRunService(AtomicReference<RunCall> captured,
			AgentSpecRunService.RunResult result) {
		return new AgentSpecRunService(null) {
			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				captured.set(new RunCall(sourceUri, goal, input, plannerOverride, tier));
				return result;
			}
		};
	}

	// The thrown exception reaches the future as a CompletionException the session turns
	// into a failed result.
	private static AgentSpecRunService throwingRunService(String message) {
		return new AgentSpecRunService(null) {
			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				throw new IllegalStateException(message);
			}
		};
	}

	private static AgentSpecRunService.RunResult responseResult() throws IOException {
		return resultFrom("""
				{ "sql": "SELECT model, units FROM sales" }
				""", responseOf("sql"));
	}

	private static AgentSpecRunService.RunResult twoCollapsibleResult() throws IOException {
		return resultFrom("""
				{ "sql": "SELECT model, units FROM sales", "reasoning": "two rows match" }
				""", responseOf("sql", "reasoning"));
	}

	private static Map<String, ResponseWidget> responseOf(String... collapsibleFields) {
		var response = new LinkedHashMap<String, ResponseWidget>();
		for (var field : collapsibleFields) {
			response.put(field, new ResponseWidget("code", null, true));
		}
		return response;
	}

	private static AgentSpecRunService.RunResult resultFrom(String json, Map<String, ResponseWidget> response)
			throws IOException {
		var output = new ObjectMapper().readTree(json);
		return new AgentSpecRunService.RunResult(true, output.toString(), output, null, null, List.of(),
				new Presentation("detail", Map.of(), response));
	}

}
