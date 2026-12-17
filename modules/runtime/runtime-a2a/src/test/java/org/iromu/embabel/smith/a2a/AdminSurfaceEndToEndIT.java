/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.sun.net.httpserver.HttpServer;
import org.iromu.embabel.smith.admin.server.EmbabelSmithAdminApplication;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The admin surface end to end against a real enabled runtime: register it, probe it,
 * watch an in-flight run's flow advance with its counters, and see a tier refusal read as
 * a refusal — on the board and in the flow, over the runtime's pushed listing.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "embabel-smith.a2a.enabled=true",
				"embabel-smith.admin-client.enabled=true",
				"embabel-smith.admin-client.runtime-id=" + AdminSurfaceEndToEndIT.RUNTIME_ID,
				"embabel-smith.admin-client.push-interval=1s", "OPENAI_CUSTOM_API_KEY=sk-a2a-test",
				"OPENAI_CUSTOM_MODELS=a2a-test-model", "embabel.models.default-llm=a2a-test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the delayed endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1",
				// The LLM invocation layer retries a failed call on its own counter
				// (default 10); one delayed attempt already keeps the run observably in
				// flight, so the counter comes down to one and the run ends soon after.
				"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class AdminSurfaceEndToEndIT {

	private static final Path TRACE_DIR = createTempDir("embabel-smith-admin-e2e-trace-");

	private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-admin-e2e-lib-"),
			A2aTestPacks.EXPLAIN, A2aTestPacks.SHELL);

	private static final Path ADMIN_DIR = createTempDir("embabel-smith-admin-e2e-registry-");

	static final String RUNTIME_ID = "e2e-runtime";

	private static final ObjectMapper JSON = new ObjectMapper();

	/**
	 * The admin server, booted in-process on a free port: the runtime under test is the
	 * real one, and the admin surface is the real one beside it.
	 */
	private static ConfigurableApplicationContext adminServer;

	private static int adminPort;

	/**
	 * Delays every model call, so a run is observably in flight while its flow is
	 * followed.
	 */
	private static volatile HttpServer slowEndpoint;

	@LocalServerPort
	private int port;

	@Autowired
	private AgentSpecRunService runService;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		// The shared classpath lets the runtime's application.yml reach the admin boot,
		// and its graceful-shutdown knobs would hold the JVM at exit for the drain phase;
		// the admin server closes immediately.
		adminServer = new SpringApplicationBuilder(EmbabelSmithAdminApplication.class).run("--server.port=0",
				"--embabel-smith.admin.dir=" + ADMIN_DIR, "--embabel-smith.admin.probe-interval=1s",
				"--spring.main.banner-mode=off", "--server.shutdown=immediate");
		adminPort = ((ServletWebServerApplicationContext) adminServer).getWebServer().getPort();
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
		registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
		registry.add("embabel-smith.admin-client.server-url", () -> "http://127.0.0.1:" + adminPort);
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + slowEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException ex) {
				throw new IllegalStateException(ex);
			}
		});
	}

	@AfterAll
	static void stopTheAdminServerAndTheSlowEndpoint() throws IOException {
		if (adminServer != null) {
			adminServer.close();
		}
		if (slowEndpoint != null) {
			slowEndpoint.stop(0);
		}
	}

	@Test
	void theAdminSurfaceRegistersProbesAndFollowsTheRuns() throws Exception {
		// The operator registers the runtime by URL; the runtime's own push merges into
		// the same entry by identity, so one entry carries both channels.
		var registered = post("/api/admin/runtimes",
				"{\"url\":\"http://127.0.0.1:" + this.port + "\",\"runtimeId\":\"" + RUNTIME_ID + "\"}");
		assertThat(registered.statusCode()).as("registration answered %s", registered.body()).isEqualTo(200);

		var entry = awaitEntry((candidate) -> RUNTIME_ID.equals(candidate.path("identity").asText())
				&& candidate.path("registeredVia").toString().contains("SELF")
				&& candidate.path("registeredVia").toString().contains("MANUAL")
				&& candidate.path("reachable").asBoolean(false));
		assertThat(entry.path("probedAt").asText("")).as("the probe ran at %s", entry.path("probedAt")).isNotEmpty();

		// A refusal never becomes a process, so its verdict travels by the listing: the
		// board reads it refused with the tier named, and the flow seeds it as refused —
		// never as a failed step.
		var refusal = this.runService.run("folder:" + LIBRARY, "cliDone", "ls", null, TrustTier.STANDARD);
		assertThat(refusal.success()).isFalse();
		var refused = awaitBoardEntry("cliDone", "REFUSED");
		assertThat(refused.path("refusalReason").asText()).contains("Run blocked by trust tier").contains("standard");
		awaitPushedRun(refused.path("runId").asText());
		var refusalFlow = getJson(flowPath(refused.path("runId").asText()));
		assertThat(refusalFlow.path("status").asText()).as("flow: %s", refusalFlow).isEqualTo("refused");
		assertThat(refusalFlow.path("signals")).anySatisfy((signal) -> {
			assertThat(signal.path("kind").asText()).isEqualTo("TIER_REFUSAL");
			assertThat(signal.path("tier").asText()).isEqualTo("standard");
		});

		// An in-flight run: the board lists it running, its flow follows the platform's
		// process over the buffered stream, and once the run ends the elapsed time has
		// advanced. The runId is the platform's process id, as the listing carries it.
		var runThread = new Thread(
				() -> this.runService.run("folder:" + LIBRARY, "explainDone", "explain it", null, TrustTier.HIGH));
		runThread.setDaemon(true);
		runThread.start();
		var running = awaitBoardEntry("explainDone", "RUNNING");
		String processId = running.path("runId").asText();
		var inFlight = awaitFlow(processId, (flow) -> flow.path("planStepCount").asInt() >= 1);
		assertThat(inFlight.path("steps")).as("flow: %s", inFlight).isNotEmpty();
		assertThat(inFlight.path("completedSteps").asInt()).as("no step completes against a failing endpoint").isZero();
		runThread.join(30_000);
		assertThat(runThread.isAlive()).as("the run did not finish within the join timeout").isFalse();
		// The aborted run's verdict arrives by the listing — the stream carries no
		// terminal event for it — so settling on a terminal verdict proves that
		// convergence fired; a mid-flight "running" is not the end.
		var settled = awaitFlow(processId,
				(flow) -> !List.of("observing", "running").contains(flow.path("status").asText("")));
		assertThat(settled.path("status").asText()).as("flow: %s", settled).isEqualTo("failed");
		assertThat(settled.path("elapsedMillis").asLong()).as("flow: %s", settled).isPositive();

		// The next probe carries the goals the runs deployed.
		var probed = awaitEntry((candidate) -> RUNTIME_ID.equals(candidate.path("identity").asText())
				&& candidate.path("inventory").path("goals").toString().contains("explainDone"));
		assertThat(A2aClient.textList(probed.path("inventory").path("goals"))).contains("cliDone");
	}

	private JsonNode awaitEntry(Predicate<JsonNode> done) {
		return await("the registry entry", this::runtimes, done);
	}

	private List<JsonNode> runtimes() {
		return array(get("/api/admin/runtimes"));
	}

	private JsonNode awaitBoardEntry(String goal, String status) {
		return await("a board entry for " + goal, () -> {
			var response = get(boardPath());
			assertThat(response.statusCode()).as("board GET answered %s", response.body()).isEqualTo(200);
			List<JsonNode> values = new ArrayList<>();
			JSON.readTree(response.body()).path("runs").forEach(values::add);
			return values;
		}, (entry) -> goal.equals(entry.path("goal").asText()) && status.equals(entry.path("status").asText()));
	}

	private void awaitPushedRun(String runId) {
		await("the pushed listing to carry " + runId, this::runtimes, (entry) -> {
			for (JsonNode pushed : entry.path("pushedRuns")) {
				if (runId.equals(pushed.path("runId").asText())) {
					return true;
				}
			}
			return false;
		});
	}

	private JsonNode awaitFlow(String runId, Predicate<JsonNode> done) {
		return await("the flow of " + runId, () -> List.of(getJson(flowPath(runId))), done);
	}

	private static <T> T await(String what, Supplier<List<T>> supplier, Predicate<T> done) {
		long deadline = System.currentTimeMillis() + 15_000;
		List<T> seen = List.of();
		RuntimeException lastFailure = null;
		while (System.currentTimeMillis() < deadline) {
			try {
				seen = supplier.get();
				for (T candidate : seen) {
					if (done.test(candidate)) {
						return candidate;
					}
				}
			}
			catch (RuntimeException ex) {
				// A transient poll failure — a timeout, a runtime mid-restart — must not
				// end the wait; only the deadline ends it.
				lastFailure = ex;
			}
			sleep(100);
		}
		throw new AssertionError("Never saw " + what + " within the deadline; last: "
				+ ((lastFailure != null) ? lastFailure.getMessage() : seen));
	}

	private String boardPath() {
		return "/api/admin/runtimes/" + RUNTIME_ID + "/runs";
	}

	private String flowPath(String runId) {
		return boardPath() + "/" + runId + "/flow";
	}

	private List<JsonNode> array(HttpResponse<String> response) {
		assertThat(response.statusCode()).as("GET answered %s", response.body()).isEqualTo(200);
		List<JsonNode> values = new ArrayList<>();
		JSON.readTree(response.body()).forEach(values::add);
		return values;
	}

	private HttpResponse<String> get(String path) {
		try {
			return HttpClient.newHttpClient()
				.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + adminPort + path))
					.header("Accept", "application/json")
					// A request without a timeout hangs the whole test when the server
					// stops answering, instead of failing the await that is polling it.
					.timeout(Duration.ofSeconds(5))
					.GET()
					.build(), HttpResponse.BodyHandlers.ofString());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private JsonNode getJson(String path) {
		var response = get(path);
		assertThat(response.statusCode()).as("GET %s answered %s", path, response.body()).isEqualTo(200);
		return JSON.readTree(response.body());
	}

	private HttpResponse<String> post(String path, String body) {
		try {
			return HttpClient.newHttpClient()
				.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + adminPort + path))
					.header("Content-Type", "application/json")
					.header("Accept", "application/json")
					.timeout(Duration.ofSeconds(5))
					.POST(HttpRequest.BodyPublishers.ofString(body))
					.build(), HttpResponse.BodyHandlers.ofString());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static synchronized HttpServer slowEndpoint() throws IOException {
		if (slowEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				try {
					Thread.sleep(3000);
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			slowEndpoint = server;
		}
		return slowEndpoint;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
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
