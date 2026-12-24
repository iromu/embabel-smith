/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.io.IOException;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;
import org.iromu.embabel.smith.admin.server.registry.RuntimeInventory;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class RuntimeProbeServiceTest {

	private static final String PLATFORM_INFO = "/api/v1/platform-info";

	private RegistryService registry;

	private ReachabilityHistory history;

	private RuntimeProbeService probe;

	@BeforeEach
	void setUp() {
		registry = new RegistryService();
		history = new ReachabilityHistory();
		probe = new RuntimeProbeService(registry, history, RestClient.builder());
	}

	@Nested
	class Reachable {

		@Test
		void aReachableRuntimeShowsItsInventory() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				serveStandardSurface(runtime);
				registry.registerManual(runtime.baseUrl(), null);

				probe.probeEntry(registry.list().getFirst());

				assertThat(registry.list()).singleElement().satisfies((entry) -> {
					assertThat(entry.reachable()).isTrue();
					assertThat(entry.inventory()).isNotNull().satisfies((inventory) -> {
						assertThat(inventory.name()).isEqualTo("Smith Runtime");
						assertThat(inventory.goals()).containsExactly("briefDone", "explainDone");
						assertThat(inventory.actions()).containsExactly("brief");
						assertThat(inventory.models()).containsExactly("test-model");
						assertThat(inventory.toolGroups()).containsExactly("search", "web");
						assertThat(inventory.skills()).containsExactly("explain");
					});
				});
			}
		}

		@Test
		void aRuntimeWithoutACardIsStillProbed() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson(PLATFORM_INFO, """
						{"name":"Smith Runtime","agentCount":1,"goalCount":0,"actionCount":0,
						 "conditionCount":0,"models":[],"toolGroups":[]}""");
				registry.registerManual(runtime.baseUrl(), null);

				probe.probeEntry(registry.list().getFirst());

				assertThat(registry.list().getFirst().reachable()).isTrue();
				assertThat(registry.list().getFirst().inventory().skills()).isEmpty();
			}
		}

		@Test
		void aProbeRecordsTheRuntimesTransition() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				serveStandardSurface(runtime);
				registry.registerManual(runtime.baseUrl(), null);
				String identity = registry.list().getFirst().identity();

				probe.probeEntry(registry.list().getFirst());

				assertThat(history.historyFor(identity)).singleElement().satisfies((transition) -> {
					assertThat(transition.reachable()).isTrue();
					assertThat(transition.at()).isNotNull();
				});
			}
		}

		private void serveStandardSurface(StubRuntimeServer runtime) {
			runtime.serveJson(PLATFORM_INFO, """
					{"name":"Smith Runtime","agentCount":1,"goalCount":2,"actionCount":1,
					 "conditionCount":0,"models":[{"name":"test-model"}],
					 "toolGroups":[{"role":"search"},{"role":"web"}]}""");
			runtime.serveJson(PLATFORM_INFO + "/goals", """
					[{"name":"briefDone"},{"name":"explainDone"}]""");
			runtime.serveJson(PLATFORM_INFO + "/actions", """
					[{"name":"brief"}]""");
			runtime.serveJson(PLATFORM_INFO + "/models", """
					[{"name":"test-model"}]""");
			runtime.serveJson(PLATFORM_INFO + "/tool-groups", """
					[{"role":"search"},{"role":"web"}]""");
			runtime.serveJson("/a2a/.well-known/agent.json", """
					{"name":"Smith Runtime","skills":[{"name":"explain"}]}""");
		}

	}

	@Nested
	class Unreachable {

		@Test
		void anUnreachableRuntimeIsMarkedAndKeepsItsLastInventory() {
			RuntimeInventory lastGood = new RuntimeInventory("Smith Runtime", List.of("briefDone"), List.of("brief"),
					List.of("test-model"), List.of("search"), List.of("explain"));
			registry.registerManual("http://127.0.0.1:1", null);
			registry.recordProbe("http://127.0.0.1:1", true, lastGood);

			probe.probeEntry(registry.list().getFirst());

			assertThat(registry.list()).singleElement().satisfies((entry) -> {
				assertThat(entry.reachable()).isFalse();
				assertThat(entry.probedAt()).isNotNull();
				assertThat(entry.inventory()).isEqualTo(lastGood);
			});
			assertThat(history.historyFor("http://127.0.0.1:1")).singleElement()
				.satisfies((transition) -> assertThat(transition.reachable()).isFalse());
		}

		@Test
		void aPushOnlyEntryIsNeverProbed() {
			registry.registerSelf(new AdminPushPayload("rt-1", null, List.of()));

			probe.probeEntry(registry.list().getFirst());

			assertThat(registry.list().getFirst().reachable()).isNull();
			assertThat(history.historyFor("rt-1")).isEmpty();
		}

	}

}
