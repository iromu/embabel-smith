/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.List;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.PreFlightRequestHandler;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The runtime's jar registers platform endpoints on every servlet host; the claim is
 * scoped to this module's package.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1",
				// The admin client the launcher enables, inline for the test JVM: its
				// listing endpoint is part of this boot's served surface.
				"embabel-smith.admin-client.enabled=true" })
class ServesNothingBeyondTheSurfaceIT {

	/** Serves 404 on a random port so model calls fail fast without SDK retry backoff. */
	private static volatile HttpServer fakeEndpoint;

	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	@AfterAll
	static void stopFakeEndpoint() throws IOException {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	/** Points the model endpoint at the fake server, overriding any ambient endpoint. */
	@DynamicPropertySource
	static void fakeEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + fakeEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	@Autowired
	private ApplicationContext context;

	@Test
	void theOnlyEndpointsOfItsOwnAreTheSurfaceTheAguiRouteAndTheAdminListing() {
		RequestMappingHandlerMapping mappings = this.context.getBean(RequestMappingHandlerMapping.class);
		List<HandlerMethod> ownHandlers = mappings.getHandlerMethods().values().stream().filter(handler -> {
			String packageName = handler.getBeanType().getPackageName();
			return packageName.startsWith("org.iromu.embabel.smith.a2ui")
					|| packageName.startsWith("org.iromu.embabel.smith.admin.client");
		}).toList();

		// The surface is the module's whole web footprint: it renders a run, turns a
		// dispatched action into the next run, offers the goals a run would accept, names
		// the layout the shell renders, and reports readiness without raising. The AG-UI
		// route is the discovery handshake and the run stream the page's CopilotKit
		// client speaks. The admin client the host enables adds its run listing — part of
		// the served surface, not a leak past it. Any endpoint beyond these nine would
		// show up here and fail the count.
		List<String> ownEndpoints = ownHandlers.stream()
			.map(handler -> handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName())
			.toList();
		assertThat(ownEndpoints).as("endpoints the module's own code registers")
			.containsExactlyInAnyOrder("A2uiController#run", "A2uiController#action", "A2uiController#goals",
					"A2uiController#status", "A2uiController#layout", "AguiController#info", "AguiController#agui",
					"AdminRunsController#runs", "AdminRunsController#steps");
	}

	@Test
	void noCrossOriginSourceIsConfigured() {
		// Positive control: Framework 7.1 removed the HandlerMappingIntrospector and
		// moved the pre-flight machinery into this handler, so its presence says the
		// CORS machinery the absence below is measured against is real.
		assertThat(this.context.getBeanNamesForType(PreFlightRequestHandler.class))
			.contains("mvcPreFlightRequestHandler");
		// The claim: the module and its dependencies register no cross-origin source of
		// their own, so the surface and its run request share the module's one address by
		// construction. SurfaceIsServedSameOriginIT proves the same claim
		// behaviourally. In Framework 7.1 Spring MVC's own machinery contributes none
		// either, so the whole set is empty.
		assertThat(this.context.getBeanNamesForType(CorsConfigurationSource.class)).isEmpty();
	}

}
