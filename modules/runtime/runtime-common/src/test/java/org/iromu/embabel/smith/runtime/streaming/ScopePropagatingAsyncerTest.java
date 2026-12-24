/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.embabel.agent.spi.support.ExecutorAsyncer;
import kotlin.jvm.functions.Function1;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScopePropagatingAsyncerTest {

	private ExecutorService executor;

	private TokenDeltaRegistry registry;

	private ScopePropagatingAsyncer asyncer;

	@BeforeEach
	void setUp() {
		this.executor = Executors.newFixedThreadPool(2);
		this.registry = new TokenDeltaRegistry();
		this.asyncer = new ScopePropagatingAsyncer(new ExecutorAsyncer(this.executor), this.registry);
	}

	@AfterEach
	void tearDown() {
		this.executor.shutdownNow();
	}

	@Test
	void theOpenScopeTravelsWithTheOperationToTheWorkerThread() throws Exception {
		var heard = new CopyOnWriteArrayList<String>();
		Consumer<String> sink = heard::add;
		try (var scope = this.registry.openThreadScope(sink)) {
			CompletableFuture<Consumer<String>> seen = this.asyncer.async(() -> this.registry.threadScope());
			assertThat(seen.get()).isSameAs(sink);
		}
	}

	@Test
	void withNoOpenScopeTheOperationRunsUnscoped() throws Exception {
		CompletableFuture<Consumer<String>> seen = this.asyncer.async(() -> this.registry.threadScope());
		assertThat(seen.get()).isNull();
	}

	@Test
	void everySubmissionCarriesTheScopeAFreshly() throws Exception {
		var heard = new CopyOnWriteArrayList<String>();
		Consumer<String> sink = heard::add;
		try (var scope = this.registry.openThreadScope(sink)) {
			// The pool thread is reused between the two operations: the first one's close
			// must not leave the second without a scope.
			assertThat(this.asyncer.async(() -> this.registry.threadScope()).get()).isSameAs(sink);
			assertThat(this.asyncer.async(() -> this.registry.threadScope()).get()).isSameAs(sink);
		}
	}

	@Test
	void parallelMapCarriesTheScopeToEveryTransform() throws Exception {
		var heard = new CopyOnWriteArrayList<String>();
		Consumer<String> sink = heard::add;
		Function1<String, Boolean> transform = (item) -> this.registry.threadScope() == sink;
		try (var scope = this.registry.openThreadScope(sink)) {
			List<Boolean> seen = this.asyncer.parallelMap(List.of("a", "b"), 2, transform);
			assertThat(seen).containsExactly(true, true);
		}
	}

}
