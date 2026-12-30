/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.signals;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunBoardCache;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.observe.SignalKind;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class FleetSignalServiceTest {

	private RegistryService registry;

	private FleetSignalService signals;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService();
		this.signals = new FleetSignalService(
				new RunBoardCache(this.registry, new RunDiscoveryService(RestClient.builder())));
	}

	@Test
	void theListingsFailuresAndRefusalsSurfaceNewestFirstWithTheirKind() throws IOException {
		try (StubRuntimeServer runtime = new StubRuntimeServer()) {
			runtime.serveJson("/api/admin/runs",
					"""
							[{"runId":"run-old","goal":"briefDone","status":"FAILED",
							 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null},
							 {"runId":"run-new","goal":"sumDone","status":"REFUSED",
							 "startedAt":"2026-12-14T00:02:00Z",
							 "refusalReason":"Run blocked by trust tier: agent specification 'arithmetic' requires a higher tier (granted: standard)."},
							 {"runId":"run-fine","goal":"briefDone","status":"COMPLETED",
							 "startedAt":"2026-12-14T00:01:00Z","refusalReason":null}]""");
			this.registry.registerManual(runtime.baseUrl(), "rt-1");

			List<SignalView> signals = this.signals.signals();

			assertThat(signals).hasSize(2);
			assertThat(signals.get(0)).satisfies((signal) -> {
				assertThat(signal.runId()).isEqualTo("run-new");
				assertThat(signal.kind()).isEqualTo(SignalKind.TIER_REFUSAL);
				assertThat(signal.tier()).isEqualTo("standard");
				assertThat(signal.goal()).isEqualTo("sumDone");
			});
			assertThat(signals.get(1).runId()).isEqualTo("run-old");
			assertThat(signals.get(1).kind()).isEqualTo(SignalKind.RUN_ERROR);
		}
	}

	@Test
	void aPushOnlyRuntimeFeedsTheSameListing() {
		this.registry.registerSelf(new AdminPushPayload("rt-2", null,
				List.of(new RunEntry("run-9", "briefDone", RunStatus.REFUSED, Instant.parse("2026-12-14T00:00:00Z"),
						"Run blocked by trust tier: the spec declares a tool group that registered nothing"))));

		List<SignalView> signals = this.signals.signals();

		assertThat(signals).singleElement().satisfies((signal) -> {
			assertThat(signal.runtime()).isEqualTo("rt-2");
			assertThat(signal.kind()).isEqualTo(SignalKind.UNREGISTERED_TOOL_GROUP);
		});
	}

	@Test
	void aFleetWithoutFailuresSignalsNothing() {
		this.registry.registerSelf(new AdminPushPayload("rt-2", null, List
			.of(new RunEntry("run-1", "briefDone", RunStatus.COMPLETED, Instant.parse("2026-12-14T00:00:00Z"), null))));

		assertThat(this.signals.signals()).isEmpty();
	}

}
