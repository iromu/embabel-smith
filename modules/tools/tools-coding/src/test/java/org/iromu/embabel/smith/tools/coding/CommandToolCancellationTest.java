/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cancelled command must be dead by the time the interrupted outcome is returned: a
 * survivor keeps performing side effects the caller was told never happened.
 *
 * @author Ivan Rodriguez
 */
class CommandToolCancellationTest {

	@Test
	@DisplayName("an interrupted command loses its whole tree, background child included")
	void interruptKillsTheWholeTree() throws Exception {
		Path root = ToolCalls.root("embabel-smith-tools-cancel-");
		Path marker = root.resolve("marker");
		Path childMarker = root.resolve("child-marker");
		// The background child is the survival probe: it fires three seconds in, well
		// past the cancellation, and only a survivor gets to write its marker.
		String command = "( sleep 3; touch '" + childMarker + "' ) & sleep 2; touch '" + marker + "'";
		Running running = start(command, root, Duration.ofSeconds(30), 200);
		Thread.sleep(200);
		running.caller().interrupt();
		running.caller().join(TimeUnit.SECONDS.toMillis(15));

		assertThat(running.caller().isAlive()).as("the cancellation returned").isFalse();
		CommandTool.Outcome outcome = running.outcome().get();
		assertThat(outcome.timedOut()).isTrue();
		assertThat(outcome.exitCode()).isEqualTo(CommandTool.NO_EXIT_CODE);
		assertThat(outcome.stdout()).isEqualTo(CommandTool.Captured.EMPTY);
		assertThat(outcome.stderr().text()).contains("interrupted");
		assertThat(running.flagRestored().get()).as("the interrupt flag is restored").isTrue();
		sleepUntil(running.startedNanos() + Duration.ofSeconds(4).toNanos());
		assertThat(Files.exists(marker) || Files.exists(childMarker))
			.as("the killed command and its child produced no side effect")
			.isFalse();
	}

	@Test
	@DisplayName("interrupting while the output is being drained still ends the command")
	void interruptDuringStreamDrainEndsTheCommand() throws Exception {
		Path root = ToolCalls.root("embabel-smith-tools-cancel-");
		Path marker = root.resolve("marker");
		// Steady output keeps both readers draining while the caller is cancelled; the
		// marker only ever appears if the command was left running.
		String command = "for i in $(seq 1 800); do echo \"drain line $i\"; sleep 0.002; done; touch '" + marker + "'";
		Running running = start(command, root, Duration.ofSeconds(30), 200);
		Thread.sleep(500);
		running.caller().interrupt();
		running.caller().join(TimeUnit.SECONDS.toMillis(15));

		assertThat(running.caller().isAlive()).isFalse();
		assertThat(running.outcome().get().timedOut()).isTrue();
		assertThat(running.flagRestored().get()).isTrue();
		sleepUntil(running.startedNanos() + Duration.ofSeconds(5).toNanos());
		assertThat(Files.exists(marker)).as("the drained command produced no side effect").isFalse();
	}

	private static Running start(String command, Path root, Duration timeout, int maxOutputChars) {
		AtomicReference<CommandTool.Outcome> outcome = new AtomicReference<>();
		AtomicBoolean flagRestored = new AtomicBoolean();
		long started = System.nanoTime();
		Thread caller = new Thread(() -> {
			outcome.set(CommandTool.run(command, root, timeout, maxOutputChars));
			flagRestored.set(Thread.currentThread().isInterrupted());
		}, "cancellation-probe");
		caller.start();
		return new Running(caller, outcome, flagRestored, started);
	}

	private static void sleepUntil(long deadlineNanos) throws InterruptedException {
		long remainingMillis = Duration.ofNanos(deadlineNanos - System.nanoTime()).toMillis();
		if (remainingMillis > 0) {
			Thread.sleep(remainingMillis);
		}
	}

	private record Running(Thread caller, AtomicReference<CommandTool.Outcome> outcome, AtomicBoolean flagRestored,
			long startedNanos) {
	}

}
