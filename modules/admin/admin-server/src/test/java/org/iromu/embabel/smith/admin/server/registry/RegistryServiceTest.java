/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegistryServiceTest {

	@TempDir
	Path dir;

	private RegistryService service() {
		return new RegistryService(new RegistryStore(this.dir));
	}

	@Nested
	class Persistence {

		@Test
		void aManuallyRegisteredRuntimeSurvivesARestart() {
			service().registerManual("http://runtime.test:18090/", null);

			List<RuntimeEntry> after = service().list();

			assertThat(after).singleElement().satisfies((entry) -> {
				assertThat(entry.identity()).isEqualTo("http://runtime.test:18090");
				assertThat(entry.url()).isEqualTo("http://runtime.test:18090");
				assertThat(entry.registeredVia()).containsExactly(RegistrationSource.MANUAL);
			});
		}

		@Test
		void aPushedRunListSurvivesARestart() {
			service().registerSelf(new AdminPushPayload("rt-1", null, List.of(new RunEntry("run-1", "briefDone",
					RunStatus.RUNNING, Instant.parse("2026-12-14T00:00:00Z"), null))));

			List<RuntimeEntry> after = service().list();

			assertThat(after).singleElement().satisfies((entry) -> {
				assertThat(entry.pushedRuns()).singleElement().satisfies((run) -> {
					assertThat(run.runId()).isEqualTo("run-1");
					assertThat(run.startedAt()).isEqualTo(Instant.parse("2026-12-14T00:00:00Z"));
				});
				assertThat(entry.pushedAt()).isNotNull();
			});
		}

		@Test
		void theStoreFileIsOwnerOnly() throws Exception {
			service().registerManual("http://runtime.test:18090", null);

			Set<PosixFilePermission> perms = Files
				.getPosixFilePermissions(RegistryServiceTest.this.dir.resolve("registry.json"));

			assertThat(perms).containsExactlyInAnyOrder(PosixFilePermission.OWNER_READ,
					PosixFilePermission.OWNER_WRITE);
		}

	}

	@Nested
	class MergingByIdentity {

		@Test
		void aSecondSelfRegistrationYieldsOneEntryMarkedSelf() {
			RegistryService service = service();
			AdminPushPayload payload = new AdminPushPayload("rt-1", null,
					List.of(new RunEntry("run-1", "briefDone", RunStatus.RUNNING, Instant.now(), null)));

			service.registerSelf(payload);
			service.registerSelf(payload);

			assertThat(service.list()).singleElement().satisfies((entry) -> {
				assertThat(entry.identity()).isEqualTo("rt-1");
				assertThat(entry.registeredVia()).containsExactly(RegistrationSource.SELF);
			});
		}

		@Test
		void aSelfRegistrationMergesIntoAManualEntrySharingTheRuntimeId() {
			RegistryService service = service();
			service.registerManual("http://runtime.test:18090", "rt-1");

			RuntimeEntry merged = service.registerSelf(new AdminPushPayload("rt-1", null, List.of()));

			assertThat(service.list()).hasSize(1);
			assertThat(merged.url()).isEqualTo("http://runtime.test:18090");
			assertThat(merged.registeredVia()).containsExactlyInAnyOrder(RegistrationSource.MANUAL,
					RegistrationSource.SELF);
		}

		@Test
		void aSelfRegistrationWithoutAnIdentityIsRejected() {
			RegistryService service = service();

			assertThatThrownBy(() -> service.registerSelf(new AdminPushPayload("", null, List.of())))
				.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> service.registerSelf(new AdminPushPayload(null, null, List.of())))
				.isInstanceOf(IllegalArgumentException.class);

			assertThat(service.list()).isEmpty();
		}

		@Test
		void aPushCarryingItsOwnAddressFillsTheEntriesUrl() {
			RegistryService service = service();

			RuntimeEntry entry = service
				.registerSelf(new AdminPushPayload("rt-1", "http://localhost:18090", List.of()));

			assertThat(entry.url()).isEqualTo("http://localhost:18090");
		}

		@Test
		void aManuallyRegisteredUrlIsNotOverwrittenByAPush() {
			RegistryService service = service();
			service.registerManual("http://runtime.test:18090", "rt-1");

			RuntimeEntry merged = service
				.registerSelf(new AdminPushPayload("rt-1", "http://localhost:18090", List.of()));

			assertThat(merged.url()).isEqualTo("http://runtime.test:18090");
		}

	}

}
