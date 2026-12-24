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
 * blocking call. A second, thread-scoped path serves callers whose calls have no process
 * of their own; see {@link #openThreadScope}.
 *
 * @author Ivan Rodriguez
 */
public class TokenDeltaRegistry {

	private final ConcurrentHashMap<String, Consumer<String>> sinks = new ConcurrentHashMap<>();

	private final ThreadLocal<Consumer<String>> threadScopes = new ThreadLocal<>();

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

	/**
	 * Opens a sink on the calling thread: the model calls this thread makes that have no
	 * process sink publish to it. Closing the scope removes it; a caller that opens a
	 * second scope replaces the first on the same thread.
	 * @param sink the caller's delta consumer
	 * @return a handle that closes the scope
	 */
	public AutoCloseable openThreadScope(Consumer<String> sink) {
		this.threadScopes.set(sink);
		return () -> this.threadScopes.remove();
	}

	/**
	 * The sink the calling thread's scope names, or null when the thread has no open
	 * scope. Read where a call is set up, not where it runs: the sink it names keeps
	 * hearing from the stream's own thread after the setup returns.
	 * @return the thread's scope sink
	 */
	public Consumer<String> threadScope() {
		return this.threadScopes.get();
	}

}
