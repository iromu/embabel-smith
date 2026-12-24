/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenDeltaRegistryTest {

	@Test
	void aRegisteredProcessHearsItsTokens() {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		registry.register("proc-1", heard::add);

		assertThat(registry.hasSink("proc-1")).isTrue();
		registry.publish("proc-1", "hello");
		registry.publish("proc-1", " world");
		assertThat(heard).containsExactly("hello", " world");
	}

	@Test
	void anUnregisteredProcessPublishesToNoOne() {
		var registry = new TokenDeltaRegistry();
		assertThat(registry.hasSink("proc-x")).isFalse();
		// Both are no-ops, not failures: a run whose surface never listened behaves as if
		// the registry did not exist.
		registry.publish("proc-x", "hello");
		registry.unregister("proc-x");
	}

	@Test
	void unregisterStopsTheTokens() {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		registry.register("proc-1", heard::add);
		registry.unregister("proc-1");

		assertThat(registry.hasSink("proc-1")).isFalse();
		registry.publish("proc-1", "hello");
		assertThat(heard).isEmpty();
	}

	@Test
	void aNewSinkReplacesTheOldOne() {
		var registry = new TokenDeltaRegistry();
		var first = new CopyOnWriteArrayList<String>();
		var second = new CopyOnWriteArrayList<String>();
		registry.register("proc-1", first::add);
		registry.register("proc-1", second::add);

		registry.publish("proc-1", "hello");
		assertThat(first).isEmpty();
		assertThat(second).containsExactly("hello");
	}

	@Test
	void anOpenThreadScopeNamesItsSinkOnThatThread() throws Exception {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		try (var scope = registry.openThreadScope(heard::add)) {
			assertThat(registry.threadScope()).isNotNull();
			registry.threadScope().accept("hello");
		}
		assertThat(heard).containsExactly("hello");
		assertThat(registry.threadScope()).isNull();
	}

	@Test
	void aThreadScopeDoesNotLeakToAnotherThread() throws Exception {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		try (var scope = registry.openThreadScope(heard::add)) {
			var thread = Thread.ofVirtual().start(() -> assertThat(registry.threadScope()).isNull());
			thread.join();
		}
		assertThat(registry.threadScope()).isNull();
	}

	@Test
	void aSecondScopeOnTheSameThreadReplacesTheFirst() throws Exception {
		var registry = new TokenDeltaRegistry();
		var first = new CopyOnWriteArrayList<String>();
		var second = new CopyOnWriteArrayList<String>();
		try (var outer = registry.openThreadScope(first::add); var inner = registry.openThreadScope(second::add)) {
			registry.threadScope().accept("hello");
		}
		assertThat(first).isEmpty();
		assertThat(second).containsExactly("hello");
	}

}
