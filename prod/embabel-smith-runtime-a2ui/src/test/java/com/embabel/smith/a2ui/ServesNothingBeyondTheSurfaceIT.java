/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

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
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The module's web footprint is the surface and nothing else. This boots the module's own
 * application and reads its request-mapping registry, the way the runtime's
 * {@code PlatformEndpointsIT} and the studio's {@code NoA2aEndpointIT} read theirs.
 *
 * <p>
 * <b>What "of its own" means here.</b> The module depends on
 * {@code embabel-smith-runtime}, which declares {@code embabel-agent-starter-webmvc};
 * that jar's controllers ({@code com.embabel.agent.web.rest},
 * {@code com.embabel.agent.web.sse}) register the platform's introspection, process and
 * SSE endpoints on every servlet host that depends on the runtime — the runtime's own pom
 * states this inherited consequence. Those endpoints are the dependency's, not the
 * module's. So the honest claim is not "the context holds one mapping" but "the module's
 * own package registers exactly the surface's endpoints": the run endpoint, the action
 * endpoint that turns a dispatched action into a new run, the goals endpoint that offers
 * what a run would accept, and the status endpoint that reports readiness without
 * raising. A controller added to {@code com.embabel.smith.a2ui} beyond
 * {@link A2uiController} would show up in the filtered set and fail the count.
 *
 * <p>
 * The cross-origin half is a registry read rather than a request. The only
 * {@link CorsConfigurationSource} in the context is Spring MVC's own
 * {@code mvcHandlerMappingIntrospector} — the machinery CORS is evaluated through in
 * every servlet host, and a grant of nothing absent {@code @CrossOrigin} or
 * {@code addCorsMappings}. The module and the platform jars it stands on register no
 * other source, so the surface and its run request share the module's one address by
 * construction. {@code SurfaceIsServedSameOriginIT} proves the same claim behaviourally,
 * with a preflight that is granted nothing.
 *
 * <p>
 * The boot is offline, exactly as {@code SurfaceIsServedSameOriginIT} boots it: the model
 * endpoint is a local server answering 404, so no live model is needed and the context
 * comes up with the surface's real wiring.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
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
	void theOnlyEndpointsOfItsOwnAreRunActionGoalsAndStatus() {
		RequestMappingHandlerMapping mappings = this.context.getBean(RequestMappingHandlerMapping.class);
		List<HandlerMethod> ownHandlers = mappings.getHandlerMethods()
			.values()
			.stream()
			.filter(handler -> handler.getBeanType().getPackageName().startsWith("com.embabel.smith.a2ui"))
			.toList();

		// The surface is the module's whole web footprint: it renders a run, turns a
		// dispatched action into the next run, offers the goals a run would accept, and
		// reports readiness without raising. Any endpoint of the module's own beyond
		// these four would show up here and fail the count.
		List<String> ownEndpoints = ownHandlers.stream()
			.map(handler -> handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName())
			.toList();
		assertThat(ownEndpoints).as("endpoints the module's own code registers")
			.containsExactlyInAnyOrder("A2uiController#run", "A2uiController#action", "A2uiController#goals",
					"A2uiController#status");
	}

	@Test
	void noCrossOriginSourceIsConfigured() {
		List<String> corsSources = List.of(this.context.getBeanNamesForType(CorsConfigurationSource.class));
		// Positive control: Spring MVC registers its own HandlerMappingIntrospector as a
		// CorsConfigurationSource in every servlet host. It is the machinery CORS is
		// evaluated through, not a grant — it answers nothing absent @CrossOrigin or
		// addCorsMappings. Its presence proves the context really has Spring's CORS
		// wiring,
		// so the absence below is a real absence rather than a context that never came
		// up.
		assertThat(corsSources).contains("mvcHandlerMappingIntrospector");
		// The claim: the module and its dependencies register no cross-origin source of
		// their own, so the surface and its run request share the module's one address by
		// construction. SurfaceIsServedSameOriginIT proves the same claim
		// behaviourally.
		List<String> beyondSpring = corsSources.stream()
			.filter((name) -> !name.equals("mvcHandlerMappingIntrospector"))
			.toList();
		assertThat(beyondSpring).as("cross-origin sources beyond Spring MVC's own").isEmpty();
	}

}
