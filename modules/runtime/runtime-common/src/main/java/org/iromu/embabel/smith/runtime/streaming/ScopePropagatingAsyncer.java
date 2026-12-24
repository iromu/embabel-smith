/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.embabel.agent.api.common.Asyncer;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;

// The platform runs every LLM call inside executeWithTimeout, which submits the operation to
// this Asyncer and blocks the calling thread on the future — so createMessageSender, and the
// thread-scoped sink it reads, run on a pool thread, not on the thread that opened the scope.
// A process-less caller like the studio's build would therefore never hear its own tokens.
// This wrapper carries the caller's open scope to the worker thread for the duration of the
// operation, so the streaming sender is set up where the scope is visible; with no scope open
// on the submitting thread it is a pass-through, and a process's own keyed sink is untouched.
final class ScopePropagatingAsyncer implements Asyncer {

	private final Asyncer delegate;

	private final TokenDeltaRegistry registry;

	ScopePropagatingAsyncer(Asyncer delegate, TokenDeltaRegistry registry) {
		this.delegate = delegate;
		this.registry = registry;
	}

	@Override
	public <T> CompletableFuture<T> async(Function0<? extends T> block) {
		Consumer<String> scope = this.registry.threadScope();
		if (scope == null) {
			return this.delegate.async(block);
		}
		return this.delegate.async(() -> withScope(block, scope));
	}

	@Override
	public <T, R> List<R> parallelMap(Collection<? extends T> items, int maxConcurrency,
			Function1<? super T, ? extends R> transform) {
		Consumer<String> scope = this.registry.threadScope();
		if (scope == null) {
			return this.delegate.parallelMap(items, maxConcurrency, transform);
		}
		return this.delegate.parallelMap(items, maxConcurrency,
				(item) -> withScope(() -> transform.invoke(item), scope));
	}

	// The scope is opened only when this thread carries none: a block that runs on the
	// submitting thread itself, or a nested submission, would otherwise have its scope
	// stripped by the close below.
	private <T> T withScope(Function0<? extends T> block, Consumer<String> scope) {
		if (this.registry.threadScope() != null) {
			return block.invoke();
		}
		AutoCloseable opened = this.registry.openThreadScope(scope);
		try {
			return block.invoke();
		}
		finally {
			try {
				opened.close();
			}
			catch (Exception ignored) {
				// The scope is thread-local; there is nothing left to close.
			}
		}
	}

}
