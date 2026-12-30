/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * A timeout or a cancellation is a boundary for the whole tree: a child that detached
 * with a setsid of its own must not get to perform side effects afterwards.
 */
class ToolRunnerCancellationTest {

	@TempDir
	Path tmp;

	@Test
	@EnabledOnOs(OS.LINUX)
	void timeoutEndsADetachedSetsidChild() throws Exception {
		Path marker = tmp.resolve("marker");
		// The direct shell exceeds the one-second limit; the setsid child would fire at
		// two seconds and prove a survivor by writing the marker.
		ToolRunner.ToolResult result = ToolRunner
			.run(List.of("bash", "-c", "setsid bash -c 'sleep 2; touch " + marker + "' & sleep 30"), tmp, 1);

		assertEquals(-1, result.exitCode());
		assertTrue(result.stderr().contains("timed out after 1s"), result.stderr());
		assertFalse(sideEffectArrives(marker, Duration.ofSeconds(3)), "no survivor may write " + marker);
	}

	@Test
	@EnabledOnOs(OS.LINUX)
	void interruptionEndsADetachedSetsidChild() throws Exception {
		Path marker = tmp.resolve("marker");
		AtomicReference<ToolRunner.ToolResult> result = new AtomicReference<>();
		AtomicBoolean flagRestored = new AtomicBoolean();
		Thread caller = new Thread(() -> {
			result.set(ToolRunner
				.run(List.of("bash", "-c", "setsid bash -c 'sleep 2; touch " + marker + "' & sleep 60"), tmp, 60));
			flagRestored.set(Thread.currentThread().isInterrupted());
		});
		caller.start();
		// Let the command and its detached child start before cancelling.
		Thread.sleep(400);
		caller.interrupt();
		caller.join(TimeUnit.SECONDS.toMillis(15));

		assertFalse(caller.isAlive());
		assertEquals(124, result.get().exitCode());
		assertEquals("interrupted", result.get().stderr());
		assertTrue(flagRestored.get(), "the interrupt flag is restored");
		assertFalse(sideEffectArrives(marker, Duration.ofSeconds(3)), "no survivor may write " + marker);
	}

	@Test
	@EnabledOnOs(OS.LINUX)
	void streamReadFailureEndsThePipeHolder() throws Exception {
		// Without an owned session there is no group to kill, and a pipe holder that
		// outlives the direct shell is unreachable by enumeration alone.
		Assumptions.assumeTrue(ToolRunner.isAvailable("setsid"), "the group kill needs an owned session");
		// The scenario needs a runtime in which a backgrounded child keeps the process's
		// stdout pipe alive after its parent exits; where the pipe closes with the
		// parent,
		// the stream read has nothing to fail on and the run ends normally instead.
		Assumptions.assumeTrue(stdoutPipeOutlivesParentExit(), "this runtime closes the pipe with its parent");
		Path marker = tmp.resolve("marker");
		// The direct shell exits at once; the backgrounded child inherits the stdout
		// pipe and would fire the marker at twelve seconds, while the ten-second stream
		// await gives out first and must leave nothing holding the pipes.
		ToolRunner.ToolResult result = ToolRunner
			.run(List.of("bash", "-c", "( sleep 12; touch " + marker + " ) & exit 0"), tmp, 5);

		assertEquals(124, result.exitCode());
		assertTrue(result.stderr().startsWith("stream read failed"), result.stderr());
		assertFalse(sideEffectArrives(marker, Duration.ofSeconds(4)), "no survivor may write " + marker);
	}

	/**
	 * Waits out the survivor's firing time and reports whether the side effect arrived.
	 */
	private boolean sideEffectArrives(Path marker, Duration wait) throws InterruptedException {
		Thread.sleep(wait);
		return Files.exists(marker);
	}

	// Reports whether a backgrounded child's echo arrives on the process's stdout after
	// the parent exited: the pipe-holder scenario only exists where the pipe outlives the
	// parent, which is the one thing this test cannot assert about the product itself.
	private boolean stdoutPipeOutlivesParentExit() throws Exception {
		Process probe = new ProcessBuilder("bash", "-c", "( sleep 1; echo held ) & exit 0").start();
		probe.waitFor(5, TimeUnit.SECONDS);
		try (var out = probe.getInputStream()) {
			return new String(out.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).contains("held");
		}
	}

}
