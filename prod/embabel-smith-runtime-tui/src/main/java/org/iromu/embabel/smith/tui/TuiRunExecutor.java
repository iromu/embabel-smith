/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;

// Runs off the render thread: a GOAP run makes model calls and can take tens of seconds.
final class TuiRunExecutor implements AutoCloseable {

	private final AgentSpecRunService runService;

	private final ExecutorService executor;

	TuiRunExecutor(AgentSpecRunService runService) {
		this.runService = runService;
		this.executor = Executors.newSingleThreadExecutor((runnable) -> {
			var thread = new Thread(runnable, "embabel-smith-tui-run");
			thread.setDaemon(true);
			return thread;
		});
	}

	// The null planner: the surface offers no override; the pack's manifest decides.
	CompletableFuture<AgentSpecRunService.RunResult> submit(String sourceUri, String goal, String input,
			TrustTier tier) {
		return CompletableFuture.supplyAsync(() -> this.runService.run(sourceUri, goal, input, null, tier),
				this.executor);
	}

	@Override
	public void close() {
		this.executor.shutdown();
	}

}
