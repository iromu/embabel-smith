/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The reply-text sinks running processes publish their model's tokens to, keyed by
 * process id. A surface that renders a run live registers a sink for the run's process
 * while the run is in flight and removes it when the run answers; a model call inside a
 * process with no registered sink publishes to no one, and the run keeps the platform's
 * blocking call.
 *
 * @author Ivan Rodriguez
 */
public class TokenDeltaRegistry {

	private final ConcurrentHashMap<String, Consumer<String>> sinks = new ConcurrentHashMap<>();

	/**
	 * The sink that will hear every token of the process's model calls from now on,
	 * replacing any sink the process already had.
	 * @param processId the process whose tokens are published
	 * @param sink the surface's delta consumer
	 */
	public void register(String processId, Consumer<String> sink) {
		if ((processId != null) && (sink != null)) {
			this.sinks.put(processId, sink);
		}
	}

	/**
	 * The process's sink, so its run no longer publishes; a process that never registered
	 * is a no-op.
	 * @param processId the process whose sink is removed
	 */
	public void unregister(String processId) {
		if (processId != null) {
			this.sinks.remove(processId);
		}
	}

	/**
	 * Whether the process has a sink — the gate on a model call switching to the
	 * streaming path at all.
	 * @param processId the process to ask about
	 * @return true when the process's tokens have somewhere to go
	 */
	public boolean hasSink(String processId) {
		return (processId != null) && this.sinks.containsKey(processId);
	}

	/**
	 * One token chunk of the process's current model call, to the process's sink; a
	 * process with no sink hears nothing.
	 * @param processId the process the chunk belongs to
	 * @param delta the chunk, as the model produced it
	 */
	public void publish(String processId, String delta) {
		if ((processId != null) && (delta != null)) {
			var sink = this.sinks.get(processId);
			if (sink != null) {
				sink.accept(delta);
			}
		}
	}

}
