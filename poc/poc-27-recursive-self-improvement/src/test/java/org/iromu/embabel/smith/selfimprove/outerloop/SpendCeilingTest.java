/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.selfimprove.innerloop.PolicyGenerator.MutationOperator;
import org.iromu.embabel.smith.selfimprove.referee.FrozenTaskSet;
import org.iromu.embabel.smith.selfimprove.referee.Referee;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpendCeilingTest {

	private static final List<MutationOperator> OPERATORS = PolicyImprover.SCORED_MUTATIONS;

	@TempDir
	Path dir;

	@Test
	void theCostIsOneDeployPlusOneInvocationPerFrozenTaskAndMovesWithTheTaskCount() {
		// The point of calling it arithmetic is that it moves: two task files must not
		// declare what five declare, or the ceiling is a constant in the costume of a
		// calculation and a widened benchmark would silently outrun it.
		FrozenTaskSet two = frozenSetOf(2);
		FrozenTaskSet five = frozenSetOf(5);

		assertThat(Budget.costPerCandidate(two.ids().size())).isEqualTo(1 + 2);
		assertThat(Budget.costPerCandidate(five.ids().size())).isEqualTo(1 + 5);
		assertThat(OuterLoopProcess.budget(two).maxModelCalls()).as("a smaller frozen set declares a smaller ceiling")
			.isLessThan(OuterLoopProcess.budget(five).maxModelCalls());

		int generations = OuterLoopProcess.budget(five).maxGenerations();
		assertThat(OuterLoopProcess.budget(five).maxModelCalls())
			.isEqualTo((1 + OPERATORS.size()) * (1 + 5) * generations);
	}

	@Test
	void theCheckedInSetDeclaresSeventyCallsAndFitsTheCeilingItIsGiven() {
		// The number the launcher prints, pinned: 5 variants (the seed plus its 4 scored
		// mutations) x (1 deploy + 6 task invocations) x 2 generations. It also has to
		// fit the wall-clock ceiling it is printed beside, or the constant would be
		// refusing the pass this POC documents rather than the oversized one its record
		// argues against.
		FrozenTaskSet frozen = OuterLoopFixtures.frozenTasks();

		assertThat(OuterLoopProcess.budget(frozen).maxModelCalls()).isEqualTo(70);
		assertThat(OuterLoopProcess.wallClockRefusalReason(OuterLoopProcess.budget(frozen))).isNull();
	}

	@Test
	void anOverCeilingBudgetIsRefusedWithTheArithmeticItRefusedOn() {
		// 90 declared calls at 60 s each is exactly the ceiling, so the boundary is the
		// ceiling and not a number comfortably inside it.
		assertThat(OuterLoopProcess.wallClockRefusalReason(Budget.declare(90, 2))).isNull();
		assertThat(OuterLoopProcess.wallClockRefusalReason(Budget.declare(91, 2))).contains("91 declared calls")
			.contains("5400")
			.contains("before the first call");
	}

	@Test
	void anOverCeilingRunRefusesOnTimeBeforeAnyCallIsSpent() {
		// Nine frozen tasks declare 5 x (1 + 9) x 2 = 100 calls, which at the measured
		// per-call worst case is 6000 s against a 5400 s ceiling. The fake invoker throws
		// if the launcher reaches it at all, and the counter says it never did.
		AtomicInteger calls = new AtomicInteger();

		assertThatThrownBy(() -> OuterLoopProcess.runPass(resourcesWith(9), counting(calls), this.dir.resolve("work")))
			.isInstanceOf(OuterLoopRefused.class)
			.hasMessageContaining("wall-clock ceiling")
			.hasMessageContaining("100 declared calls")
			.hasMessageContaining("6000")
			.hasMessageContaining("5400");
		assertThat(calls.get()).as("the refusal is ahead of any call").isZero();
	}

	/**
	 * A factory that fails the test if the launcher reaches it, counting the attempt.
	 * @param calls the counter to bump
	 * @return the factory.
	 */
	private static InvokerFactory counting(AtomicInteger calls) {
		return (pack) -> (input) -> {
			calls.incrementAndGet();
			throw new IllegalStateException("a run refused on the wall clock must not make a call");
		};
	}

	private FrozenTaskSet frozenSetOf(int count) {
		Path resources = resourcesWith(count);
		return FrozenTaskSet.load(resources.resolve(Referee.TASKS));
	}

	private Path resourcesWith(int count) {
		Path resources = this.dir.resolve("resources-" + count);
		Path tasks = resources.resolve(Referee.TASKS);
		try {
			Files.createDirectories(tasks);
			List<Path> checkedIn;
			try (Stream<Path> paths = Files.list(OuterLoopFixtures.resources().resolve(Referee.TASKS))) {
				checkedIn = paths.filter((path) -> path.getFileName().toString().endsWith(".json")).sorted().toList();
			}
			for (int i = 0; i < count; i++) {
				Files.copy(checkedIn.get(i % checkedIn.size()), tasks.resolve("task-" + i + ".json"));
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot stage " + count + " frozen task files under " + tasks, ex);
		}
		return resources;
	}

}
