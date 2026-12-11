/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TuiSessionTest {

	private static final List<TuiGoalListing.RunnableGoal> GOALS = List
		.of(new TuiGoalListing.RunnableGoal("firstGoal", true), new TuiGoalListing.RunnableGoal("secondGoal", false));

	@Nested
	class GoalList {

		@Test
		void theSessionOpensOnTheGoalList() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			assertThat(session.screen()).isEqualTo(TuiSession.Screen.GOALS);
			assertThat(session.goals()).isEqualTo(GOALS);
		}

		@Test
		void selectionMovesDownAndClampsAtBothEnds() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			session.goalDown();
			assertThat(session.goalIndex()).isEqualTo(1);
			session.goalDown();
			assertThat(session.goalIndex()).isEqualTo(1);
			session.goalUp();
			session.goalUp();
			assertThat(session.goalIndex()).isZero();
		}

		@Test
		void theSelectedGoalOpensTheInputForm() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			session.goalDown();
			session.openGoal();

			assertThat(session.screen()).isEqualTo(TuiSession.Screen.INPUT);
			assertThat(session.activeGoal()).isEqualTo(GOALS.get(1));
		}

	}

	@Nested
	class InputForm {

		@Test
		void aGoalThatNeedsInputIsNotRunWithoutIt() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.openGoal();

			assertThat(session.submitInput("   ")).isFalse();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.INPUT);
			assertThat(session.formError()).isNotNull();
			assertThat(session.isRunning()).isFalse();
		}

		@Test
		void aGoalThatNeedsInputRunsOnceTheFormIsFilled() {
			var captured = new AtomicReference<RunCall>();
			var session = sessionOver(
					stubRunService(captured, new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.openGoal();

			assertThat(session.submitInput("the input")).isTrue();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.RUN);
			runToCompletion(session);

			assertThat(session.viewed().result().output()).isEqualTo("the answer");
			assertThat(captured.get())
				.isEqualTo(new RunCall("folder:stub-source", "firstGoal", "the input", null, TrustTier.HIGH));
		}

		@Test
		void aGoalThatTakesNoInputRunsAsIs() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));
			session.goalDown();
			session.openGoal();

			assertThat(session.submitInput("")).isTrue();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.RUN);
		}

	}

	@Nested
	class RunPresentation {

		@Test
		void aRunInFlightHoldsTheScreenAndShowsLivenessUntilItCompletes() throws Exception {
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
				session.openGoal();
				session.submitInput("the input");

				assertThat(session.isRunning()).isTrue();
				assertThat(session.screen()).isEqualTo(TuiSession.Screen.RUN);
				assertThat(session.viewed()).isNull();

				session.backToGoals();
				assertThat(session.screen()).isEqualTo(TuiSession.Screen.RUN);

				// The engine reports no per-step progress, so polling mid-run shows
				// nothing.
				session.pollRun();
				assertThat(session.viewed()).isNull();

				gate.countDown();
				runToCompletion(session);
				assertThat(session.viewed().result().output()).isEqualTo("the answer");
				assertThat(session.history()).hasSize(1);
			}
		}

		@Test
		void aRunThatCompletesExceptionallyIsShownAsAFailure() {
			var session = sessionOver(throwingRunService("the engine blew up"));
			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);

			var result = session.viewed().result();
			assertThat(result.success()).isFalse();
			assertThat(result.error()).contains("the engine blew up");
		}

	}

	@Nested
	class History {

		@Test
		void theSessionKeepsItsRunsAndMovesBackThroughThem() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			session.openGoal();
			session.submitInput("the input");
			runToCompletion(session);
			session.backToGoals();
			session.goalDown();
			session.openGoal();
			session.submitInput("");
			runToCompletion(session);
			session.backToGoals();

			assertThat(session.history()).hasSize(2);

			session.openHistory();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.HISTORY);
			assertThat(session.historyIndex()).isEqualTo(1);

			session.historyUp();
			assertThat(session.historyIndex()).isZero();

			session.viewHistorySelection();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.RUN);
			assertThat(session.viewed()).isEqualTo(session.history().get(0));

			session.backToGoals();
			assertThat(session.screen()).isEqualTo(TuiSession.Screen.GOALS);
		}

		@Test
		void thereIsNoHistoryToOpenBeforeARun() {
			var session = sessionOver(stubRunService(new AtomicReference<>(),
					new AgentSpecRunService.RunResult(true, "the answer", null, null)));

			session.openHistory();

			assertThat(session.screen()).isEqualTo(TuiSession.Screen.GOALS);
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

}
