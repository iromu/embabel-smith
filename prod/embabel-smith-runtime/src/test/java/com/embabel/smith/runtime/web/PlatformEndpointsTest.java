/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.TestPacks;
import com.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The endpoints the Embabel platform gives a servlet host for free, served by this
 * module's own boot: the platform-introspection paths, the process status/kill/SSE trio
 * behind their three {@code embabel.agent.platform.rest.process-*-enabled} switches, and
 * a control path that must stay 404 so no pass below can come from a catch-all. Nothing
 * in {@code src/main} writes a controller: the paths come from a dependency declaration,
 * which a request tests and a compile never does. See docs/architecture/runtime.md
 * §Served surface.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=" + PlatformEndpointsTest.CANARY_KEY, "OPENAI_CUSTOM_MODELS=platform-test-model",
				"embabel.models.default-llm=platform-test-model",
				"embabel.agent.platform.action-qos.default.max-attempts=1", })
class PlatformEndpointsTest {

	/**
	 * Stands in for a credential so the sweep below looks for a value the boot really
	 * holds; a boot with no key configured would make that absence true of any HTTP
	 * response.
	 */
	static final String CANARY_KEY = "sk-platform-endpoints-canary";

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final Path TRACE_DIR = createTempDir("smith-platform-endpoints-");

	private static final String PLATFORM_INFO = "/api/v1/platform-info";

	private static final String PROCESS_STATUS = "/api/v1/process/{processId}";

	private static final String PROCESS_KILL = "/api/v1/process/{id}";

	private static final String PROCESS_EVENTS = "/events/process/{processId}";

	private static final List<String> INTROSPECTION_SUB_PATHS = List.of("/agents", "/goals", "/actions", "/conditions",
			"/models", "/tool-groups");

	@LocalServerPort
	private int port;

	@Autowired
	private ApplicationContext context;

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private AgentSpecRunService runService;

	@Autowired
	private Environment environment;

	@DynamicPropertySource
	static void traceDir(DynamicPropertyRegistry registry) {
		// The run below appends a record; it belongs in the test's own directory rather
		// than in the operator's ~/.smith/traces.
		registry.add("smith.trace-dir", TRACE_DIR::toString);
	}

	@Nested
	@DisplayName("introspection, with no endpoint and no key")
	class Introspection {

		@Test
		void platformInfoAnswersWithThePlatformRatherThanWithAFailure() {
			HttpResponse<String> response = get(PLATFORM_INFO);

			assertThat(response.statusCode()).isEqualTo(200);
			JsonNode info = json(response.body());
			assertThat(info.path("name").asText()).isEqualTo(PlatformEndpointsTest.this.platform.getName());
			// The counts are what a readiness poll reads, so they have to be numbers
			// rather than a body that happens to parse.
			assertThat(info.path("agentCount").isNumber()).isTrue();
			assertThat(info.path("goalCount").isNumber()).isTrue();
			assertThat(info.path("actionCount").isNumber()).isTrue();
			assertThat(info.path("conditionCount").isNumber()).isTrue();
		}

		@Test
		void everyIntrospectionSubPathAnswers() {
			for (String subPath : INTROSPECTION_SUB_PATHS) {
				HttpResponse<String> response = get(PLATFORM_INFO + subPath);

				assertThat(response.statusCode()).as("GET %s", subPath).isEqualTo(200);
				assertThat(json(response.body()).isArray()).as("GET %s answers a collection", subPath).isTrue();
			}
		}

		@Test
		void theAnswerNamesNeitherTheCredentialNorTheEndpointItWasGiven() {
			// The positive control the absence needs, and there are two of them. This
			// boot really is holding the canary, so the sweep checks a live value rather
			// than a
			// string nothing could have echoed. And the paths really were answered:
			// without
			// that, the sweep passes over a page of 404 bodies, which is the vacuous
			// shape
			// an absence assertion takes when the surface it guards stops existing.
			assertThat(PlatformEndpointsTest.this.environment.getProperty("OPENAI_CUSTOM_API_KEY"))
				.isEqualTo(CANARY_KEY);

			List<String> paths = new ArrayList<>();
			paths.add(PLATFORM_INFO);
			INTROSPECTION_SUB_PATHS.forEach((subPath) -> paths.add(PLATFORM_INFO + subPath));
			List<HttpResponse<String>> responses = paths.stream().map(PlatformEndpointsTest.this::get).toList();

			assertThat(responses).as("the paths the sweep below reads")
				.allMatch((response) -> response.statusCode() == 200);

			assertThat(responses.stream().map(HttpResponse::body).toList())
				.as("an introspection answer repeats the credential or the endpoint")
				.noneMatch((body) -> body.contains(CANARY_KEY) || body.contains("sk-smith-no-endpoint")
						|| body.toLowerCase().contains("api-key") || body.contains("127.0.0.1:9"));
		}

		@Test
		void aPathNeitherTheProductNorThePlatformRegistersIsAFourOFour() {
			// Two controls, because one is not enough: a path nothing serves at all, and
			// a path under a prefix something does serve, which a catch-all handler
			// would also have answered.
			assertThat(get("/nope").statusCode()).isEqualTo(404);
			assertThat(get(PLATFORM_INFO + "/no-such-view").statusCode()).isEqualTo(404);
			// And the same boot does answer the real path, so the two 404s above are not
			// the whole server failing to serve.
			assertThat(get(PLATFORM_INFO).statusCode()).isEqualTo(200);
		}

	}

	@Nested
	@DisplayName("process endpoints, with the defaults in force")
	class ProcessEndpoints {

		@Test
		void allThreeProcessEndpointsAreRegistered() {
			assertThat(isRegistered(PlatformEndpointsTest.this.context, RequestMethod.GET, PROCESS_STATUS))
				.as("GET /api/v1/process/{id}")
				.isTrue();
			assertThat(isRegistered(PlatformEndpointsTest.this.context, RequestMethod.DELETE, PROCESS_KILL))
				.as("DELETE /api/v1/process/{id}")
				.isTrue();
			assertThat(isRegistered(PlatformEndpointsTest.this.context, RequestMethod.GET, PROCESS_EVENTS))
				.as("GET /events/process/{id}")
				.isTrue();
		}

		@Test
		void noProcessPathIsServedByAnythingElse() {
			// The negative half of the three registrations above, and the reason those
			// assertions are made on the registry rather than on a status: a request to a
			// process path that no controller answers has to be the server's own 404.
			assertThat(get("/api/v1/process").statusCode()).isEqualTo(404);
			assertThat(get("/events/process").statusCode()).isEqualTo(404);
		}

	}

	/**
	 * The introspection answer as a claim about the configured source rather than a
	 * static list: the platform's goals are what a deployment put there, so a source
	 * nobody has run yet contributes nothing and one that has contributes its own goal
	 * names.
	 */
	@Nested
	@DisplayName("introspection reflects what the configured source deployed")
	class ReflectsTheDeployedSource {

		@Test
		void aRunAgainstTheConfiguredSourceMakesItsGoalsVisibleToPlatformInfo() throws IOException {
			Path library = TestPacks.library(createTempDir("smith-platform-source-"), "extract", "explain");

			assertThat(goalNames()).as("nothing has deployed yet")
				.noneMatch((goal) -> goal.equals("briefDone") || goal.equals("explainDone"));

			// A goal the source does not export: the ingest deploys every pack it read,
			// then goal selection fails, so the deploy happens and no model is called.
			AgentSpecRunService.RunResult result = PlatformEndpointsTest.this.runService.run("folder:" + library,
					"noSuchGoal", "input", null, TrustTier.STANDARD);

			assertThat(result.success()).isFalse();
			assertThat(result.error()).contains("noSuchGoal");

			assertThat(goalNames()).as("the goals the configured source deployed").contains("briefDone", "explainDone");
			assertThat(json(get(PLATFORM_INFO).body()).path("goalCount").asInt()).as("and the summary counts them")
				.isGreaterThan(0);
			assertThat(json(get(PLATFORM_INFO + "/actions").body()).size()).as("the deployed actions are listed too")
				.isGreaterThan(0);
		}

		private List<String> goalNames() {
			List<String> names = new ArrayList<>();
			json(get(PLATFORM_INFO + "/goals").body()).forEach((goal) -> names.add(goal.path("name").asText()));
			return names;
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
					"OPENAI_CUSTOM_API_KEY=" + CANARY_KEY, "OPENAI_CUSTOM_MODELS=platform-test-model",
					"embabel.models.default-llm=platform-test-model",
					"embabel.agent.platform.rest.process-status-enabled=false", })
	@DisplayName("with process status switched off")
	class ProcessStatusSwitchedOff {

		@Autowired
		private ApplicationContext switched;

		@Test
		void onlyTheStatusEndpointIsGone() {
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_STATUS)).as("the switched-off one")
				.isFalse();
			assertThat(isRegistered(this.switched, RequestMethod.DELETE, PROCESS_KILL)).as("kill is its own switch")
				.isTrue();
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_EVENTS)).as("events is its own switch")
				.isTrue();
			assertThat(isRegistered(this.switched, RequestMethod.GET, PLATFORM_INFO))
				.as("introspection is not switched at all")
				.isTrue();
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
					"OPENAI_CUSTOM_API_KEY=" + CANARY_KEY, "OPENAI_CUSTOM_MODELS=platform-test-model",
					"embabel.models.default-llm=platform-test-model",
					"embabel.agent.platform.rest.process-kill-enabled=false", })
	@DisplayName("with process kill switched off")
	class ProcessKillSwitchedOff {

		@Autowired
		private ApplicationContext switched;

		@Test
		void onlyTheKillEndpointIsGone() {
			assertThat(isRegistered(this.switched, RequestMethod.DELETE, PROCESS_KILL)).as("the switched-off one")
				.isFalse();
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_STATUS)).as("status is its own switch")
				.isTrue();
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_EVENTS)).as("events is its own switch")
				.isTrue();
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
					"OPENAI_CUSTOM_API_KEY=" + CANARY_KEY, "OPENAI_CUSTOM_MODELS=platform-test-model",
					"embabel.models.default-llm=platform-test-model",
					"embabel.agent.platform.rest.process-events-enabled=false", })
	@DisplayName("with the process event stream switched off")
	class ProcessEventsSwitchedOff {

		@Autowired
		private ApplicationContext switched;

		@Test
		void onlyTheEventStreamIsGone() {
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_EVENTS)).as("the switched-off one")
				.isFalse();
			assertThat(isRegistered(this.switched, RequestMethod.GET, PROCESS_STATUS)).as("status is its own switch")
				.isTrue();
			assertThat(isRegistered(this.switched, RequestMethod.DELETE, PROCESS_KILL)).as("kill is its own switch")
				.isTrue();
		}

	}

	/**
	 * Whether a request mapping is registered on the given context — the only unambiguous
	 * answer, because the status and kill controllers 404 an unknown id with the body an
	 * unmapped path gets, and the event stream's controller returns an {@code SseEmitter}
	 * it never completes, so nothing should read its body.
	 * @param context the context whose handler registry to read
	 * @param method the HTTP method the mapping must answer
	 * @param pattern the path pattern, with its placeholders as the controllers spell
	 * them
	 * @return true when a handler answers that method on that pattern
	 */
	private static boolean isRegistered(ApplicationContext context, RequestMethod method, String pattern) {
		RequestMappingHandlerMapping mappings = context.getBean(RequestMappingHandlerMapping.class);
		for (var entry : mappings.getHandlerMethods().entrySet()) {
			if (patternsOf(entry.getKey()).contains(pattern) && answersMethod(entry.getKey(), method)) {
				return true;
			}
		}
		return false;
	}

	private static boolean answersMethod(RequestMappingInfo info, RequestMethod method) {
		Set<RequestMethod> declared = info.getMethodsCondition().getMethods();
		// A mapping that declares no method answers every method, so it answers this one.
		return declared.isEmpty() || declared.contains(method);
	}

	private static List<String> patternsOf(RequestMappingInfo info) {
		List<String> patterns = new ArrayList<>();
		patterns.addAll(info.getPatternValues());
		return patterns;
	}

	private HttpResponse<String> get(String path) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + path))
				.header("Accept", "application/json")
				.GET()
				.build();
			return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static JsonNode json(String body) {
		try {
			return JSON.readTree(body);
		}
		catch (RuntimeException ex) {
			throw new AssertionError("Not JSON: " + body, ex);
		}
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
