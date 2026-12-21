/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The read-only pin: the served route table is asserted as an exact set, so a kill,
 * cancel, or run-triggering route that appears later fails this test.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		classes = EmbabelSmithAdminApplication.class)
class ReadOnlyRouteTableIT {

	/**
	 * The whole served surface: the registry's list, register and remove, the inbound
	 * self-registration, the run board, the run flow, the agent dashboard, and the
	 * fleet's telemetry. The registry routes change the admin's own state — never a
	 * runtime's.
	 */
	private static final Set<String> SERVED_ROUTES = Set.of("GET /api/admin/runtimes", "POST /api/admin/runtimes",
			"DELETE /api/admin/runtimes/{identity}", "POST /api/admin/runs", "GET /api/admin/runtimes/{identity}/runs",
			"GET /api/admin/runtimes/{identity}/runs/{runId}/flow", "GET /api/admin/dashboard",
			"GET /api/admin/metrics");

	private static final List<String> STATE_CHANGING_WORDS = List.of("kill", "cancel", "stop", "trigger", "start",
			"execute");

	private static Path registryDir;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registryDir = createTempDir("embabel-smith-read-only-routes-");
		// The operator's real registry stays away from the boot; the probe stays quiet.
		registry.add("embabel-smith.admin.dir", registryDir::toString);
		registry.add("embabel-smith.admin.probe-interval", () -> "1h");
	}

	@Autowired
	private ApplicationContext context;

	@Test
	void theServedRouteTableIsExactlyTheReadOnlySurface() {
		Set<String> served = new TreeSet<>(servedRoutes());

		assertThat(served).as("every served route is a registry, listing, or observation route")
			.containsExactlyInAnyOrderElementsOf(SERVED_ROUTES);
	}

	@Test
	void noRoutePathCarriesAKillCancelOrRunTriggerWord() {
		List<String> paths = new ArrayList<>();
		this.context.getBean(RequestMappingHandlerMapping.class)
			.getHandlerMethods()
			.keySet()
			.forEach((info) -> paths.addAll(info.getPatternValues()));

		// The control: the sweep below only means something over routes that were served.
		assertThat(paths).contains("/api/admin/runtimes");

		for (String path : paths) {
			String lower = path.toLowerCase(Locale.ROOT);
			for (String word : STATE_CHANGING_WORDS) {
				assertThat(lower).as("route path %s", path).doesNotContain(word);
			}
		}
	}

	private Set<String> servedRoutes() {
		Set<String> routes = new TreeSet<>();
		for (RequestMappingInfo info : this.context.getBean(RequestMappingHandlerMapping.class)
			.getHandlerMethods()
			.keySet()) {
			var methods = info.getMethodsCondition().getMethods();
			for (String pattern : info.getPatternValues()) {
				// Boot's whitelabel error page belongs to every servlet host, not to the
				// admin surface; it is the one pattern that is not an operation of this
				// module.
				if (pattern.equals("/error")) {
					continue;
				}
				routes.add(((methods.isEmpty()) ? "ANY" : String.join(",", methods.stream().map(Enum::name).toList()))
						+ " " + pattern);
			}
		}
		return routes;
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot create the test directory " + prefix, ex);
		}
	}

}
